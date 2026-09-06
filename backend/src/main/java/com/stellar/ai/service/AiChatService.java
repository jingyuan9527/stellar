package com.stellar.ai.service;

import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.stellar.common.BusinessException;
import com.stellar.ai.dto.ChatRequest;
import com.stellar.ai.langchain4j.AiToolMapper;
import com.stellar.ai.langchain4j.LlmModelFactory;
import com.stellar.infra.WebUtils;
import com.stellar.ai.vo.AiChatResult;
import com.stellar.ai.vo.AiResolvedConfig;
import com.stellar.ai.vo.ToolResult;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ToolChoice;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import com.stellar.infra.ExternalCallLogger;
import com.stellar.infra.SafeUrlValidator;
import jakarta.annotation.Resource;

/**
 * AI 聊天服务：流式（SseEmitter）+ 非流式，按 modelId 解析供应商配置发起请求。
 * <p>配置解析优先级：用户自带 key（endpoint+apiKey+model）> modelId > TEXT 默认模型。
 * 传输层走 langchain4j（{@link LlmModelFactory} 动态构建/缓存模型实例），外部仍收 OpenAI 形状消息；
 * 边界转换在 {@link AiToolMapper}。每次调用记录 token 消费（主体：登录按账号，游客按 IP）。
 * <p>关注点拆分：本类只做编排（配置解析/SSE 生命周期/流式循环/工具二段流）；
 * token 计费与历史落库在 {@link AiUsageRecorder}，SSE 写通道在 {@link SseEmitterChannel}。
 * <p>三条流式管线（单prompt/多轮/工具后二段）共用 {@link #runStream} 模板，
 * 变体动作（计费/落历史/完成回调/失败收尾）经 {@link StreamFlow} 钩子注入。
 * <p>行为差异（相对旧手写 HTTP 层）：客户端断开后不再主动中断上游流，仅停止转发并
 * 跳过计费/落库（langchain4j 流式回调无取消句柄）；其余语义对齐。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatService {

    private final AiModelService aiModelService;
    private final ObjectMapper objectMapper;
    private final AiUsageRecorder aiUsageRecorder;
    private final AiChatToolService aiChatToolService;
    private final ExternalCallLogger externalCallLogger;
    private final LlmModelFactory modelFactory;

    @Resource(name = "aiToolExecutor")
    private Executor aiToolExecutor;

    /** 聊天 SSE 超时（毫秒）：必须与上游 HTTP 请求超时（5min）对齐，否则慢模型未返回时 emitter 先被 Spring complete，
     * 后续 send() 抛 "already completed" 被 isClientDisconnect 误判为客户端断开而静默 return，导致漏计费、漏落历史。 */
    private static final long CHAT_SSE_TIMEOUT = Duration.ofMinutes(5).toMillis();

    /** 工具路径 SSE 超时（毫秒）：工具判定(2min)+工具执行(30s)+二段流(5min)≈7.5min，需覆盖全程，否则 emitter 先超时断开、二段流结果丢失。 */
    private static final long TOOL_SSE_TIMEOUT = Duration.ofMinutes(8).toMillis();

    /** 当前请求主体：登录按账号，游客按 IP（同步阶段解析，避免异步线程无 web 上下文）。 */
    private record Subject(String type, String id) {}

    /** 流式结果：累积完整文本 + 用量 + 是否来自 LLM usage（无总 token 视为估算兜底）。 */
    record ChatStreamReply(String content, int[] usage, boolean hasUsage) {
    }

    /**
     * 流式聊天（按 ChatRequest 解析配置）。
     * <p>自带 key 齐全用临时配置；否则按 modelId；都未传用 TEXT 默认模型。
     */
    public SseEmitter streamChat(ChatRequest request) {
        return doStreamChat(resolveConfig(request), request.getPrompt());
    }

    /**
     * 流式聊天（按 modelId 解析配置）。
     */
    public SseEmitter streamChat(Long modelId, String prompt) {
        return doStreamChat(aiModelService.resolveConfig(modelId), prompt);
    }

    /**
     * 非流式聊天（同步），返回完整文本。用 TEXT 默认模型。
     * <p>用于神奇海螺等需一次性拿到完整结果且不显式选模型的场景。
     */
    public String chatCompletion(String prompt) {
        return doChatCompletion(aiModelService.resolveDefaultConfig("TEXT"), prompt);
    }

    /**
     * 非流式聊天（按 modelId 解析配置）。
     */
    public String chatCompletion(Long modelId, String prompt) {
        return doChatCompletion(aiModelService.resolveConfig(modelId), prompt);
    }

    /**
     * 解析配置：自带 key 齐全 → 临时配置；否则 modelId；否则 TEXT 默认。
     */
    private AiResolvedConfig resolveConfig(ChatRequest request) {
        if (StringUtils.hasText(request.getEndpoint())
                && StringUtils.hasText(request.getApiKey())
                && StringUtils.hasText(request.getModel())) {
            // 用户自带配置（前端 localStorage 临时传入，后端不持久化）
            String endpoint = SafeUrlValidator.normalizePublicBaseUrl(request.getEndpoint(), "自定义 AI endpoint");
            return new AiResolvedConfig(null, null,
                    endpoint, request.getApiKey(), request.getModel(), "TEXT");
        }
        if (request.getModelId() != null) {
            return aiModelService.resolveConfig(request.getModelId());
        }
        return aiModelService.resolveDefaultConfig("TEXT");
    }

    private SseEmitter doStreamChat(AiResolvedConfig cfg, String prompt) {
        Subject subject = currentSubject();

        SseEmitter emitter = new SseEmitter(CHAT_SSE_TIMEOUT);
        registerEmitterLifecycle(emitter, subject.type(), subject.id());

        log.info("AI 流式请求: model={}, type={}, providerId={}, promptLen={}, subject={}:{}",
                cfg.model(), cfg.modelType(), cfg.providerId(), prompt.length(), subject.type(), subject.id());

        // 历史落库用：请求时刻、供应商/模型（lambda 内 final 捕获）
        final LocalDateTime requestTime = LocalDateTime.now();
        final long requestTimeMillis = System.currentTimeMillis();
        final Long providerId = cfg.providerId();
        final String finalModel = cfg.model();
        final boolean[] recorded = {false};
        final String operator = subject.type() + ":" + subject.id();
        final String callParams = "model=" + finalModel + ", providerId=" + providerId
                + ", promptLen=" + prompt.length() + ", subject=" + operator;

        return streamTemplate(emitter, cfg, "LLM流式",
                () -> dev.langchain4j.model.chat.request.ChatRequest.builder()
                        .messages(List.of(UserMessage.from(prompt))).build(),
                requestTimeMillis, operator, callParams,
                new StreamFlow() {
                    @Override
                    public void onSuccess(ChatStreamReply sr) {
                        aiUsageRecorder.recordTokenUsage(cfg, finalModel, prompt, sr.content(),
                                sr.hasUsage(), sr.usage(), subject.type(), subject.id());
                        aiUsageRecorder.recordHistory(recorded, subject.type(), subject.id(), providerId, finalModel,
                                prompt, sr.content(), "success", null, requestTime, requestTimeMillis);
                        log.info("AI 流式响应完成 tokens={}/{}/{} source={}",
                                sr.usage()[0], sr.usage()[1], sr.usage()[2],
                                sr.hasUsage() ? "usage" : "estimate");
                    }

                    @Override
                    public void onFailure(String message) {
                        aiUsageRecorder.recordHistory(recorded, subject.type(), subject.id(), providerId, finalModel,
                                prompt, null, "failed", message, requestTime, requestTimeMillis);
                        externalCallLogger.failure("LLM流式", displayChatUrl(cfg), callParams, message,
                                System.currentTimeMillis() - requestTimeMillis, operator);
                        sendError(emitter, message);
                    }
                },
                null);
    }

    private String doChatCompletion(AiResolvedConfig cfg, String prompt) {
        String url = displayChatUrl(cfg);
        String model = cfg.model();
        Subject subject = currentSubject();
        long start = System.currentTimeMillis();
        String callParams = "model=" + model + ", providerId=" + cfg.providerId()
                + ", promptLen=" + prompt.length() + ", subject=" + subject.type() + ":" + subject.id();

        try {
            log.info("AI 非流式请求: model={}, type={}, providerId={}, promptLen={}, subject={}:{}",
                    model, cfg.modelType(), cfg.providerId(), prompt.length(), subject.type(), subject.id());

            // 海螺只需短 JSON（top-3 id），限制输出加速生成；低温更确定
            ChatResponse response = modelFactory.chatModel(cfg).chat(dev.langchain4j.model.chat.request.ChatRequest.builder()
                    .messages(List.of(UserMessage.from(prompt)))
                    .maxOutputTokens(100)
                    .temperature(0.3)
                    .build());
            String content = aiText(response);
            int[] usage = AiToolMapper.toUsage(response.tokenUsage());
            aiUsageRecorder.recordTokenUsage(cfg, model, prompt, content, usage != null, usage,
                    subject.type(), subject.id());

            externalCallLogger.success("LLM非流式", url, callParams + ", resultLen=" + content.length(),
                    System.currentTimeMillis() - start);
            log.info("AI 非流式响应完成 tokens={}/{}/{} source={}",
                    usage == null ? 0 : usage[0], usage == null ? 0 : usage[1],
                    usage == null ? 0 : usage[2], usage != null ? "usage" : "estimate");
            return content;
        } catch (BusinessException e) {
            externalCallLogger.failure("LLM非流式", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            throw e;
        } catch (Exception e) {
            externalCallLogger.failure("LLM非流式", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            log.error("AI 非流式调用失败: {}", truncate(e.getMessage(), 300), e);
            throw new BusinessException("AI 调用失败: " + e.getMessage());
        }
    }

    private void sendError(SseEmitter emitter, String message) {
        try {
            // 前端 fetch+ReadableStream 只解析默认 message 事件的 data；
            // 历史上这里用了 name("error") 命名事件，导致错误被静默丢弃、页面只看到空白块
            emitter.send(SseEmitter.event()
                    .data(Map.of("error", message == null ? "AI 服务异常" : message), MediaType.APPLICATION_JSON));
            emitter.complete();
        } catch (Exception e) {
            // 降级：连接已断无法推送错误，completeWithError 触发清理
            log.warn("SSE 错误事件发送失败（连接已断）: {}", e.getMessage(), e);
            emitter.completeWithError(e);
        }
    }

    // ===== 多轮聊天（AI 聊天模块用）=====
    // 多轮流式不落 ai_task；消息历史由 AiChatSessionService 落 ai_chat_message。
    // 仅记 token usage（计费）。messages 为 OpenAI 格式 [{role,content}]，含 system/user/assistant。

    /**
     * 多轮流式聊天。modelId 为空用 TEXT 默认模型。仅记 token，不落历史。
     */
    public SseEmitter streamMultiChat(List<Map<String, String>> messages, Long modelId) {
        return streamMultiChat(messages, modelId, null);
    }

    /**
     * 创建聊天 SSE emitter（供 {@link AiChatSessionService} 在 RAG 检索前先建好连接，
     * 检索进度可经 {@link #sendStatus} 推给前端）。必须在主线程调用（内部解析登录态/客户端 IP）。
     */
    public SseEmitter createChatEmitter() {
        return createChatEmitter(currentSubject(), false);
    }

    /** 创建聊天 emitter；withToolTimeout=true 时用工具路径超时（覆盖判定+工具执行+二段流全程）。 */
    public SseEmitter createChatEmitter(boolean withToolTimeout) {
        return createChatEmitter(currentSubject(), withToolTimeout);
    }

    private SseEmitter createChatEmitter(Subject subject, boolean withToolTimeout) {
        SseEmitter emitter = new SseEmitter(withToolTimeout ? TOOL_SSE_TIMEOUT : CHAT_SSE_TIMEOUT);
        registerEmitterLifecycle(emitter, subject.type(), subject.id());
        return emitter;
    }

    /** 向 SSE 发 status 事件（检索进度等），发送失败忽略（连接已断/未建立等）。 */
    public void sendStatus(SseEmitter emitter, String status) {
        try {
            if (emitter != null) {
                emitter.send(SseEmitter.event().data(Map.of("status", status), MediaType.APPLICATION_JSON));
            }
        } catch (Exception e) {
            // 降级：状态进度推送失败不影响主流程，多为连接已断
            log.warn("SSE 状态事件发送失败 status={}: {}", status, e.getMessage(), e);
        }
    }

    public SseEmitter streamMultiChat(List<Map<String, String>> messages, Long modelId,
                                      Consumer<String> onComplete) {
        Subject subject = currentSubject();
        SseEmitter emitter = createChatEmitter(subject, false);
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doStreamChatMulti(emitter, messages, cfg, onComplete, subject);
    }

    /**
     * 异步线程版（主体已在主线程解析传入，避免异步线程无 sa-token/request 上下文）。
     * emitter 由调用方先创建（{@link #createChatEmitter}）。
     */
    public SseEmitter streamMultiChat(SseEmitter emitter, List<Map<String, String>> messages, Long modelId,
                                      Consumer<String> onComplete, String subjectType, String subjectId) {
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doStreamChatMulti(emitter, messages, cfg, onComplete, new Subject(subjectType, subjectId));
    }

    /**
     * 非流式多消息（system+user 等），不限制 max_tokens，记 token，不落历史。
     * <p>供长期记忆摘要等需一次性完整结果且带 system 指令的场景用。
     */
    public String chatCompletionWithMessages(List<Map<String, String>> messages, Long modelId) {
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doChatCompletionMessages(messages, cfg, currentSubject());
    }

    /**
     * 非流式多消息（异步线程版）：主体由调用方在主线程解析后传入，
     * 保证异步任务的 token 用量能归属到真实操作人，而非降级成 ip:unknown。
     * 传 null/空则回退 {@link #currentSubject()}。
     */
    public String chatCompletionWithMessages(List<Map<String, String>> messages, Long modelId,
                                             String subjectType, String subjectId) {
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doChatCompletionMessages(messages, cfg, resolveSubject(subjectType, subjectId));
    }

    private SseEmitter doStreamChatMulti(SseEmitter emitter, List<Map<String, String>> messages,
                                         AiResolvedConfig cfg, Consumer<String> onComplete, Subject subject) {
        String model = cfg.model();
        log.info("AI 多轮流式: model={}, msgCount={}, subject={}:{}", model, messages.size(), subject.type(), subject.id());

        long requestTimeMillis = System.currentTimeMillis();
        String operator = subject.type() + ":" + subject.id();
        String callParams = "model=" + model + ", providerId=" + cfg.providerId()
                + ", msgCount=" + messages.size() + ", subject=" + operator;
        String url = displayChatUrl(cfg);

        return streamTemplate(emitter, cfg, "LLM多轮流式",
                () -> dev.langchain4j.model.chat.request.ChatRequest.builder()
                        .messages(AiToolMapper.toChatMessagesString(messages)).build(),
                requestTimeMillis, operator, callParams,
                new StreamFlow() {
                    @Override
                    public void onSuccess(ChatStreamReply sr) {
                        aiUsageRecorder.recordTokenUsageForMessages(cfg, model, messages, sr.content(),
                                sr.hasUsage(), sr.usage(), subject.type(), subject.id());
                        if (onComplete != null) {
                            try {
                                onComplete.accept(sr.content());
                            } catch (Exception ce) {
                                // 降级：回调仅负责落消息表等收尾，失败不影响流式输出，但必须可查
                                log.warn("多轮流式 onComplete 回调失败（不影响流式）operator={}: {}",
                                        operator, ce.getMessage(), ce);
                            }
                        }
                        log.info("AI 多轮流式完成 tokens={}/{}/{}", sr.usage()[0], sr.usage()[1], sr.usage()[2]);
                    }

                    @Override
                    public void onFailure(String message) {
                        externalCallLogger.failure("LLM多轮流式", url, callParams, message,
                                System.currentTimeMillis() - requestTimeMillis, operator);
                        sendError(emitter, message);
                    }
                },
                null);
    }

    private String doChatCompletionMessages(List<Map<String, String>> messages, AiResolvedConfig cfg,
                                            Subject subject) {
        String url = displayChatUrl(cfg);
        String model = cfg.model();
        long start = System.currentTimeMillis();
        String callParams = "model=" + model + ", providerId=" + cfg.providerId()
                + ", msgCount=" + messages.size() + ", subject=" + subject.type() + ":" + subject.id();
        try {
            log.info("AI 非流式多消息: model={}, msgCount={}, subject={}:{}", model, messages.size(), subject.type(), subject.id());

            ChatResponse response = modelFactory.chatModel(cfg).chat(dev.langchain4j.model.chat.request.ChatRequest.builder()
                    .messages(AiToolMapper.toChatMessagesString(messages))
                    .build());
            String content = aiText(response);
            int[] usage = AiToolMapper.toUsage(response.tokenUsage());
            aiUsageRecorder.recordTokenUsageForMessages(cfg, model, messages, content, usage != null, usage,
                    subject.type(), subject.id());
            externalCallLogger.success("LLM非流式多消息", url, callParams + ", resultLen=" + content.length(),
                    System.currentTimeMillis() - start);
            log.info("AI 非流式多消息完成 tokens={}/{}/{}",
                    usage == null ? 0 : usage[0], usage == null ? 0 : usage[1], usage == null ? 0 : usage[2]);
            return content;
        } catch (BusinessException e) {
            externalCallLogger.failure("LLM非流式多消息", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            throw e;
        } catch (Exception e) {
            externalCallLogger.failure("LLM非流式多消息", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            log.error("AI 非流式多消息调用失败: {}", truncate(e.getMessage(), 300), e);
            throw new BusinessException("AI 调用失败: " + e.getMessage());
        }
    }

    // ===== 聊天工具调用（function calling）=====

    /**
     * 非流式多消息 + tools（function calling 判定用）。
     * <p>返回 OpenAI 形状完整响应 JsonNode（choices[0].message 含 content 与 tool_calls），
     * 由调用方解析。langchain4j 工具调用结果在此还原为 OpenAI 形状，保证 Agent 循环契约不变。
     */
    public JsonNode chatCompletionWithTools(List<Map<String, Object>> messages,
                                            List<Map<String, Object>> tools, Long modelId) {
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doChatCompletionWithTools(messages, tools, cfg, currentSubject());
    }

    /**
     * 非流式多消息 + tools（异步线程版）：主体由调用方在主线程解析后传入，
     * 保证异步任务的 token 用量能归属到真实操作人，而非降级成 ip:unknown。
     * 传 null/空则回退 {@link #currentSubject()}。
     */
    public JsonNode chatCompletionWithTools(List<Map<String, Object>> messages,
                                            List<Map<String, Object>> tools, Long modelId,
                                            String subjectType, String subjectId) {
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doChatCompletionWithTools(messages, tools, cfg, resolveSubject(subjectType, subjectId));
    }

    private JsonNode doChatCompletionWithTools(List<Map<String, Object>> messages,
                                               List<Map<String, Object>> tools, AiResolvedConfig cfg,
                                               Subject subject) {
        String url = displayChatUrl(cfg);
        String model = cfg.model();
        long start = System.currentTimeMillis();
        String callParams = "model=" + model + ", providerId=" + cfg.providerId()
                + ", msgCount=" + messages.size() + ", tools=" + (tools != null ? tools.size() : 0)
                + ", subject=" + subject.type() + ":" + subject.id();
        try {
            var reqBuilder = dev.langchain4j.model.chat.request.ChatRequest.builder()
                    .messages(AiToolMapper.toChatMessages(messages));
            List<ToolSpecification> specs = AiToolMapper.toToolSpecifications(tools);
            if (!specs.isEmpty()) {
                reqBuilder.toolSpecifications(specs).toolChoice(ToolChoice.AUTO);
            }
            log.info("AI 工具判定(非流式): model={}, msgCount={}, tools={}, subject={}:{}",
                    model, messages.size(), tools != null ? tools.size() : 0, subject.type(), subject.id());

            ChatResponse response = modelFactory.chatModel(cfg).chat(reqBuilder.build());
            AiMessage ai = response.aiMessage();
            String content = aiText(response);
            int[] usage = AiToolMapper.toUsage(response.tokenUsage());
            aiUsageRecorder.recordTokenUsageForMessages(cfg, model, messages, content, usage != null, usage,
                    subject.type(), subject.id());

            boolean hasToolCalls = ai.toolExecutionRequests() != null && !ai.toolExecutionRequests().isEmpty();
            externalCallLogger.success("LLM工具判定(非流式)", url, callParams
                            + ", hasToolCalls=" + hasToolCalls,
                    System.currentTimeMillis() - start);

            // 还原 OpenAI 兼容响应（调用方按 choices[0].message 解析）
            ObjectNode root = objectMapper.createObjectNode();
            ArrayNode choices = root.putArray("choices");
            ObjectNode choice = choices.addObject();
            choice.set("message", AiToolMapper.toOpenAiMessageNode(ai));
            return root;
        } catch (BusinessException e) {
            externalCallLogger.failure("LLM工具判定(非流式)", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            throw e;
        } catch (Exception e) {
            externalCallLogger.failure("LLM工具判定(非流式)", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            log.error("AI 工具判定调用失败: {}", truncate(e.getMessage(), 300), e);
            throw new BusinessException("AI 调用失败: " + e.getMessage());
        }
    }

    /**
     * 多轮流式聊天 + 工具调用（登录用户聊天入口）。
     * <p>编排：第一次非流式带 tools 判定 LLM 是否调工具 →
     * 无 tool_calls：直接把 content 一次性流式转发 + done；
     * 有 tool_calls：执行工具 → messages 追加 [assistant(tool_call), tool(result)] →
     * 发进度事件(generating_image/generating_audio) → 第二次流式(不带 tools 避免无限循环) →
     * 转发流式分片 + done → onComplete(AiChatResult(最终文本, 附件))。
     * <p>仅暴露 tools 给登录用户（调用方保证），游客走 {@link #streamMultiChat} 纯文本。
     * <p>SseEmitter 超时 8 分钟（覆盖工具判定 2min + 工具执行 30s + 二段流 5min 全程）。
     */
    public SseEmitter streamMultiChatWithTools(List<Map<String, Object>> messages, Long modelId,
                                               List<Map<String, Object>> tools, String voice,
                                               Consumer<AiChatResult> onComplete) {
        Subject subject = currentSubject();
        SseEmitter emitter = createChatEmitter(subject, true);
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doStreamChatWithTools(emitter, messages, cfg, tools, voice, onComplete, subject);
    }

    /**
     * 异步线程版（主体已在主线程解析传入，避免异步线程无 sa-token/request 上下文）。
     * emitter 由调用方先创建（{@link #createChatEmitter}）。
     */
    public SseEmitter streamMultiChatWithTools(SseEmitter emitter, List<Map<String, Object>> messages, Long modelId,
                                               List<Map<String, Object>> tools, String voice,
                                               Consumer<AiChatResult> onComplete,
                                               String subjectType, String subjectId) {
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("TEXT");
        return doStreamChatWithTools(emitter, messages, cfg, tools, voice, onComplete,
                new Subject(subjectType, subjectId));
    }

    private SseEmitter doStreamChatWithTools(SseEmitter emitter, List<Map<String, Object>> messages,
                                             AiResolvedConfig cfg, List<Map<String, Object>> tools,
                                             String voice, Consumer<AiChatResult> onComplete, Subject subject) {
        String url = displayChatUrl(cfg);
        String model = cfg.model();

        try {
            var reqBuilder = dev.langchain4j.model.chat.request.ChatRequest.builder()
                    .messages(AiToolMapper.toChatMessages(messages));
            List<ToolSpecification> specs = AiToolMapper.toToolSpecifications(tools);
            if (!specs.isEmpty()) {
                reqBuilder.toolSpecifications(specs).toolChoice(ToolChoice.AUTO);
            }
            dev.langchain4j.model.chat.request.ChatRequest request = reqBuilder.build();

            log.info("AI 聊天工具判定: model={}, msgCount={}, tools={}, subject={}:{}",
                    model, messages.size(), tools != null ? tools.size() : 0, subject.type(), subject.id());
            if (specs.isEmpty()) {
                log.warn("AI 聊天工具判定请求体不含 tools（为空），LLM 不知道有工具可用");
            }

            long firstStart = System.currentTimeMillis();
            String operator = subject.type() + ":" + subject.id();
            String firstCallParams = "model=" + model + ", providerId=" + cfg.providerId()
                    + ", msgCount=" + messages.size() + ", tools=" + (tools != null ? tools.size() : 0)
                    + ", subject=" + operator;

            // 第一腿非流式判定：异步执行避免阻塞调用线程（工具判定最长 2min）
            CompletableFuture.supplyAsync(() -> modelFactory.chatModel(cfg).chat(request), aiToolExecutor)
                    .thenAccept(firstResponse -> {
                        try {
                            AiMessage firstAi = firstResponse.aiMessage();
                            String content = aiText(firstResponse);
                            boolean hasToolCalls = firstAi.toolExecutionRequests() != null
                                    && !firstAi.toolExecutionRequests().isEmpty();

                            // 仅记录结构信息（是否触发工具、数量、内容长度），不落响应体原文，避免泄露用户内容
                            int toolCallsCount = firstAi.toolExecutionRequests() == null
                                    ? 0 : firstAi.toolExecutionRequests().size();
                            log.info("AI 聊天工具判定响应: hasToolCalls={}, toolCallsCount={}, contentLen={}",
                                    hasToolCalls, toolCallsCount, content.length());
                            externalCallLogger.success("LLM工具判定", url, firstCallParams
                                            + ", hasToolCalls=" + hasToolCalls
                                            + ", toolCallsCount=" + toolCallsCount,
                                    System.currentTimeMillis() - firstStart, operator);

                            // 记第一次 token
                            int[] usage1 = AiToolMapper.toUsage(firstResponse.tokenUsage());
                            aiUsageRecorder.recordTokenUsageForMessages(cfg, model, messages, content,
                                    usage1 != null, usage1, subject.type(), subject.id());

                            if (!hasToolCalls) {
                                // 无 tool_calls：直接把 content 一次性流式转发
                                if (!content.isEmpty()) {
                                    emitter.send(SseEmitter.event().data(Map.of("content", content), MediaType.APPLICATION_JSON));
                                }
                                emitter.send(SseEmitter.event().data(Map.of("done", true), MediaType.APPLICATION_JSON));
                                emitter.complete();
                                safeOnComplete(onComplete, new AiChatResult(content, null, null));
                                log.info("AI 聊天工具判定: 无工具调用，直接返回文本 len={}", content.length());
                                return;
                            }

                            // 有 tool_calls：取第一个（提示词已约束单工具，违规只执行首个）
                            ToolExecutionRequest req = firstAi.toolExecutionRequests().get(0);
                            if (firstAi.toolExecutionRequests().size() > 1) {
                                log.warn("AI 聊天工具判定: LLM 返回 {} 个 tool_calls，仅执行第一个",
                                        firstAi.toolExecutionRequests().size());
                            }
                            executeToolAndContinue(req, voice, subject, messages,
                                    emitter, url, cfg, model, onComplete, firstCallParams, firstStart, operator);
                        } catch (Exception e) {
                            log.error("AI 聊天工具判定处理失败: {}", e.getMessage(), e);
                            externalCallLogger.failure("LLM工具判定", url, firstCallParams, e.getMessage(),
                                    System.currentTimeMillis() - firstStart, operator);
                            sendError(emitter, e.getMessage());
                            safeOnComplete(onComplete, new AiChatResult(null, null, null));
                        }
                    })
                    .exceptionally(e -> {
                        log.error("AI 聊天工具判定调用失败: {}", e.getMessage(), e);
                        externalCallLogger.failure("LLM工具判定", url, firstCallParams, e.getMessage(),
                                System.currentTimeMillis() - firstStart, operator);
                        sendError(emitter, e.getMessage());
                        safeOnComplete(onComplete, new AiChatResult(null, null, null));
                        return null;
                    });
        } catch (Exception e) {
            log.error("构建 AI 聊天工具请求失败: {}", e.getMessage(), e);
            sendError(emitter, "构建 AI 请求失败: " + e.getMessage());
            safeOnComplete(onComplete, new AiChatResult(null, null, null));
        }
        return emitter;
    }

    /** 第二次流式调用（工具执行后），不带 tools，转发流式分片 + done + onComplete(最终文本,附件) */
    private void doSecondStream(SseEmitter emitter, String url, AiResolvedConfig cfg, String model,
                                List<Map<String, Object>> messages, Consumer<AiChatResult> onComplete,
                                ToolResult toolResult, String subjectType, String subjectId) {
        log.info("AI 聊天第二次流式(工具后): model={}, msgCount={}", model, messages.size());

        long start = System.currentTimeMillis();
        String operator = subjectType + ":" + subjectId;
        String callParams = "model=" + model + ", providerId=" + cfg.providerId()
                + ", msgCount=" + messages.size() + ", subject=" + operator;

        streamTemplate(emitter, cfg, "LLM工具后流式",
                () -> dev.langchain4j.model.chat.request.ChatRequest.builder()
                        .messages(AiToolMapper.toChatMessages(messages)).build(),
                start, operator, callParams,
                new StreamFlow() {
                    @Override
                    public void onSuccess(ChatStreamReply sr) {
                        aiUsageRecorder.recordTokenUsageForMessages(cfg, model, messages, sr.content(),
                                sr.hasUsage(), sr.usage(), subjectType, subjectId);
                        log.info("AI 聊天第二次流式完成 tokens={}/{}/{}", sr.usage()[0], sr.usage()[1], sr.usage()[2]);
                    }

                    @Override
                    public void onFailure(String message) {
                        // 与工具判定第一腿对齐：所有失败路径都收尾回调，避免助手消息漏落库
                        safeOnComplete(onComplete, new AiChatResult(null,
                                toolResult.attachmentType(), toolResult.attachmentFileId()));
                        externalCallLogger.failure("LLM工具后流式", url, callParams, message,
                                System.currentTimeMillis() - start, operator);
                        sendError(emitter, message);
                    }
                },
                // 与 onFailure 路径对齐：构建失败也要收尾回调，避免助手消息漏落库
                () -> safeOnComplete(onComplete, new AiChatResult(null,
                        toolResult.attachmentType(), toolResult.attachmentFileId())));
    }

    // ===== 私有 helper（去重核心）=====

    /** 请求构建函数：允许抛异常，构建失败由 {@link #streamTemplate} 统一转译为 SSE error 事件。 */
    @FunctionalInterface
    private interface ChatRequestSupplier {
        dev.langchain4j.model.chat.request.ChatRequest get() throws Exception;
    }

    /**
     * 流式执行统一模板：三处流式调用（单轮/多轮/工具后第二腿）共用——
     * 解析展示 URL → 构建请求 → runStream；构建失败统一记原始栈并转译 SSE error，
     * 差异收尾（如工具后第二腿的 onComplete 兜底）经 {@code onBuildFailure} 注入。
     */
    private SseEmitter streamTemplate(SseEmitter emitter, AiResolvedConfig cfg, String callName,
                                      ChatRequestSupplier requestSupplier, long start, String operator,
                                      String callParams, StreamFlow flow, Runnable onBuildFailure) {
        String url = displayChatUrl(cfg);
        try {
            dev.langchain4j.model.chat.request.ChatRequest request = requestSupplier.get();
            runStream(emitter, cfg, request, callName, url, callParams, start, operator, flow);
        } catch (Exception e) {
            // 全局处理器对 BusinessException 仅 warn 无堆栈，先记原始栈再转译，否则根因丢失
            log.error("构建 AI 流式请求失败 model={} subject={}:{}", cfg.model(), operator, e);
            if (onBuildFailure != null) {
                onBuildFailure.run();
            }
            sendError(emitter, "构建 AI 请求失败: " + e.getMessage());
        }
        return emitter;
    }

    /**
     * 解析当前请求主体：登录按账号，游客按 IP（同步阶段调用，保证 web 上下文可用）。
     * <p>必须对无 web 上下文的线程降级：异步线程（如书签新增后置任务跑在 {@code aiTaskExecutor}）里
     * Sa-Token 拿不到 HttpServletRequest，{@code StpUtil.isLogin()} 会抛
     * {@code SaTokenException("非 web 上下文无法获取 HttpServletRequest")}；
     * 而本方法是所有 AI 调用的必经前置且位于 try 之外，一抛就会让整条 AI 调用链失败
     * （表现为"新增书签后 AI 简介立刻生成失败，手动重试却正常"）。
     * 主体仅用于用量统计与限流、不参与鉴权，故降级为 anonymous 即可，与外部调用日志口径一致。
     * <p>需要精确归属的异步场景请在主线程解析后显式传入（参考 {@link ExternalCallLogger} 的 operator 重载）。
     */
    private Subject currentSubject() {
        try {
            if (StpUtil.isLogin()) {
                return new Subject("account", StpUtil.getLoginIdAsString());
            }
        } catch (Exception e) {
            // 异步线程无 web 上下文：降级，不阻断 AI 调用
            log.debug("[AI] 无 web 上下文，主体降级为 ip: {}", e.getMessage());
        }
        return new Subject("ip", WebUtils.getClientIp());
    }

    /**
     * 显式主体优先：调用方（主线程）解析好的 type/id 优先使用，保证异步任务用量归属真实操作人；
     * 缺省（null/空）回退当前上下文解析（异步线程降级为 ip:unknown）。
     */
    private Subject resolveSubject(String subjectType, String subjectId) {
        if (subjectType != null && !subjectType.isBlank()
                && subjectId != null && !subjectId.isBlank()) {
            return new Subject(subjectType, subjectId);
        }
        return currentSubject();
    }

/** 日志用聊天 URL（进 langchain4j 后由模型自行拼路径，此处仅保留外部观察上下文，/v1 规约与 LlmModelFactory 一致）。 */
    private static String displayChatUrl(AiResolvedConfig cfg) {
        String base = cfg.endpoint() == null ? "" : cfg.endpoint().replaceAll("/+$", "");
        base = base.endsWith("/v1") ? base : base + "/v1";
        return base + "/chat/completions";
    }

    /** 响应文本（tool_calls-only 场景 content 为 null，收到空串处理）。 */
    private static String aiText(ChatResponse response) {
        AiMessage ai = response.aiMessage();
        return ai == null || ai.text() == null ? "" : ai.text();
    }

    /**
     * 注册 SSE 生命周期回调：超时/完成/错误时记日志，便于排查连接泄漏。
     * <p>不手动调 emitter.complete()——Spring 在 onTimeout/onError 回调后会自动 complete。
     */
    private void registerEmitterLifecycle(SseEmitter emitter, String subjectType, String subjectId) {
        emitter.onTimeout(() -> log.warn("SSE 超时断开 subject={}:{}", subjectType, subjectId));
        emitter.onCompletion(() -> log.debug("SSE 连接关闭 subject={}:{}", subjectType, subjectId));
        emitter.onError((e) -> log.warn("SSE 传输错误 subject={}:{} msg={}", subjectType, subjectId, e.getMessage()));
    }

    /** 流式管线变体钩子：成功/失败后的差异化动作（计费、落历史、完成回调、sendError）由各入口注入。 */
    private interface StreamFlow {

        /** 流解析完成后、done 帧发送前执行。 */
        void onSuccess(ChatStreamReply reply);

        /** 非 200 / 流中断 / 传输失败统一入口，实现方负责失败收尾。 */
        void onFailure(String message);
    }

    /**
     * 流式管线模板：langchain4j 流式回调 → SSE 转发分片 → 成功钩子 → done 帧。
     * 断连分流与异常收尾统一在此处理，三条流式管线共用。
     * <p>langchain4j 回调在自带 executor 上顺序触发；客户端断开后停止转发并跳过计费/落库
     * （无取消句柄，上游流仍会走到结束，行为差异见类注释）。
     */
    private void runStream(SseEmitter emitter, AiResolvedConfig cfg,
                           dev.langchain4j.model.chat.request.ChatRequest request,
                           String callName, String url, String callParams,
                           long startMillis, String operator, StreamFlow flow) {
        StreamingChatModel model = modelFactory.streamingModel(cfg);
        SseEmitterChannel sender = new SseEmitterChannel(emitter);
        boolean[] disconnected = {false};
        model.chat(request, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String delta) {
                if (disconnected[0] || delta == null || delta.isEmpty()) {
                    return;
                }
                try {
                    sender.send(Map.of("content", delta));
                } catch (SseEmitterChannel.ClientDisconnectedException e) {
                    disconnected[0] = true;
                    log.warn("{} 客户端断开 subject={} msg={}", callName, operator, e.getMessage());
                } catch (Exception e) {
                    disconnected[0] = true;
                    log.warn("{} SSE 发送失败 subject={} msg={}", callName, operator, e.getMessage());
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                try {
                    String content = aiText(response);
                    int[] usage = AiToolMapper.toUsage(response.tokenUsage());
                    if (disconnected[0]) {
                        // 客户端已断开：停止转发，跳过计费/落库（与旧实现断连语义一致）
                        log.info("{} 客户端已断开，跳过计费/落库 subject={} resultLen={}",
                                callName, operator, content.length());
                        return;
                    }
                    flow.onSuccess(new ChatStreamReply(content, usage, usage != null));
                    externalCallLogger.success(callName, url, callParams + ", resultLen=" + content.length(),
                            System.currentTimeMillis() - startMillis, operator);
                    sender.sendAndComplete(Map.of("done", true));
                } catch (Exception e) {
                    handleStreamFailure(cfg, callName, operator, flow, e);
                } finally {
                    sender.shutdown();
                }
            }

            @Override
            public void onError(Throwable throwable) {
                try {
                    log.error("{} 调用失败 subject={}: {}", callName, operator, throwable.getMessage(), throwable);
                    handleStreamFailure(cfg, callName, operator, flow, throwable);
                } finally {
                    sender.shutdown();
                }
            }
        });
    }

    /** 流中断收尾：客户端主动断开仅告警返回；其余记错误日志并交钩子做失败收尾。 */
    private void handleStreamFailure(AiResolvedConfig cfg, String callName, String operator, StreamFlow flow,
                                     Throwable e) {
        if (isClientDisconnect(e)) {
            log.warn("{} 客户端断开 subject={} msg={}", callName, operator, e.getMessage());
            return;
        }
        log.error("{} 响应中断 model={} subject={}: {}", callName, cfg.model(), operator, e.getMessage(), e);
        flow.onFailure(e.getMessage());
    }

    /** 截断字符串用于日志（避免长响应体/用户内容进入日志）。 */
    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }

    /** 安全回调 onComplete，异常吞掉不影响流式主流程 */
    private void safeOnComplete(Consumer<AiChatResult> onComplete, AiChatResult result) {
        if (onComplete == null) {
            return;
        }
        try {
            onComplete.accept(result);
        } catch (Exception e) {
            // 降级：回调仅负责落消息等收尾，失败不影响流式输出，但需可查
            log.warn("onComplete 回调失败（不影响流式）: {}", e.getMessage(), e);
        }
    }

    private void executeToolAndContinue(ToolExecutionRequest req, String voice, Subject subject,
                                        List<Map<String, Object>> messages, SseEmitter emitter,
                                        String url, AiResolvedConfig cfg, String model,
                                        Consumer<AiChatResult> onComplete, String callParams,
                                        long start, String operator) {
        try {
            // 还原 OpenAI 形状 tool_call 供 AiChatToolService 原样解析（避免工具执行层改动）
            JsonNode toolCall = AiToolMapper.toToolCallNode(req);
            ToolResult toolResult = aiChatToolService.execute(toolCall, voice, subject.type(), subject.id());
            log.info("AI 聊天工具执行: name={}, toolCallId={}, attachmentType={}, attachmentFileId={}",
                    toolCall.path("function").path("name").asText(""), toolResult.toolCallId(),
                    toolResult.attachmentType(), toolResult.attachmentFileId());
            List<Map<String, Object>> secondMessages = new ArrayList<>(messages);
            Map<String, Object> assistantToolMsg = new HashMap<>();
            assistantToolMsg.put("role", "assistant");
            assistantToolMsg.put("content", null);
            assistantToolMsg.put("tool_calls", objectMapper.convertValue(toolCall, Map.class));
            secondMessages.add(assistantToolMsg);
            Map<String, Object> toolMsg = new HashMap<>();
            toolMsg.put("role", "tool");
            toolMsg.put("tool_call_id", toolResult.toolCallId());
            toolMsg.put("content", toolResult.content());
            secondMessages.add(toolMsg);
            String toolName = toolCall.path("function").path("name").asText("");
            String status = "generate_image".equals(toolName) ? "generating_image" : "generating_audio";
            emitter.send(SseEmitter.event().data(Map.of("status", status), MediaType.APPLICATION_JSON));
            doSecondStream(emitter, url, cfg, model, secondMessages, onComplete, toolResult,
                    subject.type(), subject.id());
        } catch (Exception e) {
            if (isClientDisconnect(e)) {
                log.warn("AI 工具执行后客户端断开 subject={} msg={}", operator, e.getMessage());
                return;
            }
            log.error("AI 聊天工具执行链失败 model={} subject={}: {}", model, operator, e.getMessage(), e);
            externalCallLogger.failure("LLM工具执行", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start, operator);
            sendError(emitter, e.getMessage());
            safeOnComplete(onComplete, new AiChatResult(null, null, null));
        }
    }

    private boolean isClientDisconnect(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SseEmitterChannel.ClientDisconnectedException) {
                return true;
            }
            String message = current.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (lower.contains("broken pipe") || lower.contains("connection reset")
                        || lower.contains("async request not usable")
                        || lower.contains("responsebodyemitter has already completed")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

}


