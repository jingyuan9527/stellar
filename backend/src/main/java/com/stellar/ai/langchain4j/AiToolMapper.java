package com.stellar.ai.langchain4j;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.stellar.common.BusinessException;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.output.TokenUsage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容消息/工具形状 ↔ langchain4j 类型互转。
 * <p>为什么保留转换：迁移期 AiChatService 对外调用方（会话服务/海螺/Agent 循环等）仍传
 * OpenAI 形状 {@code List<Map>{role,content,tool_calls}}，本类在传输边界做一次双向映射，
 * 使外部契约稳定、langchain4j 内部类型不外溢。
 */
public final class AiToolMapper {

    private AiToolMapper() {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** OpenAI 消息数组 → langchain4j {@link ChatMessage} 列表。 */
    public static List<ChatMessage> toChatMessages(List<Map<String, Object>> messages) {
        List<ChatMessage> result = new ArrayList<>(messages.size());
        for (Map<String, Object> m : messages) {
            result.add(toChatMessage(m));
        }
        return result;
    }

    /** {@code Map<String,String>} 消息数组（conch/Agent 循环等调用方形状）→ {@link ChatMessage} 列表。 */
    public static List<ChatMessage> toChatMessagesString(List<Map<String, String>> messages) {
        List<Map<String, Object>> conv = new ArrayList<>(messages.size());
        for (Map<String, String> m : messages) {
            conv.add(new HashMap<>(m));
        }
        return toChatMessages(conv);
    }

    /** 单条 OpenAI 消息 → langchain4j {@link ChatMessage}（system/user/assistant[含 tool_calls]/tool）。 */
    public static ChatMessage toChatMessage(Map<String, Object> m) {
        String role = asText(m.get("role"));
        String content = asText(m.get("content"));
        if ("system".equals(role)) {
            return SystemMessage.from(content);
        }
        if ("tool".equals(role)) {
            return ToolExecutionResultMessage.builder()
                    .id(asText(m.get("tool_call_id")))
                    .text(content)
                    .build();
        }
        if ("assistant".equals(role)) {
            Object toolCalls = m.get("tool_calls");
            if (toolCalls instanceof List<?> list && !list.isEmpty()) {
                List<ToolExecutionRequest> reqs = new ArrayList<>(list.size());
                for (Object o : list) {
                    if (o instanceof Map<?, ?> tcMap) {
                        reqs.add(toToolExecutionRequest(tcMap));
                    }
                }
                return AiMessage.builder().text(content)
                        .toolExecutionRequests(reqs)
                        .build();
            }
            return AiMessage.from(content);
        }
        return UserMessage.from(content);
    }

    /** OpenAI tool 定义数组 → langchain4j {@link ToolSpecification} 列表。 */
    public static List<ToolSpecification> toToolSpecifications(List<Map<String, Object>> tools) {
        if (tools == null || tools.isEmpty()) {
            return List.of();
        }
        List<ToolSpecification> specs = new ArrayList<>(tools.size());
        for (Map<String, Object> tool : tools) {
            try {
                // langchain4j 的 fromJson 认扁平 form；OpenAI 形状外层是 {"type":"function","function":{...}}，
                // 需先解出 function 子对象（name/description/parameters）
                Object target = tool;
                Object fn = tool.get("function");
                if ("function".equals(tool.get("type")) && fn instanceof Map<?, ?> fnMap) {
                    target = fnMap;
                }
                specs.add(ToolSpecification.fromJson(MAPPER.writeValueAsString(target)));
            } catch (Exception e) {
                throw new BusinessException("工具定义转换 langchain4j 失败: " + e.getMessage());
            }
        }
        return specs;
    }

    /** langchain4j {@link ToolExecutionRequest} → OpenAI 形状 tool_calls 项。 */
    public static ObjectNode toToolCallNode(ToolExecutionRequest req) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("id", req.id());
        node.put("type", "function");
        ObjectNode fn = node.putObject("function");
        fn.put("name", req.name());
        fn.put("arguments", req.arguments());
        return node;
    }

    /** {{@link AiMessage} → OpenAI 形状 choices[0].message 节点（content + 可选 tool_calls）。 */
    public static ObjectNode toOpenAiMessageNode(AiMessage aiMessage) {
        ObjectNode msg = MAPPER.createObjectNode();
        msg.put("role", "assistant");
        String text = aiMessage.text();
        if (text == null) {
            msg.putNull("content");
        } else {
            msg.put("content", text);
        }
        List<ToolExecutionRequest> toolCalls = aiMessage.toolExecutionRequests();
        if (toolCalls != null && !toolCalls.isEmpty()) {
            ArrayNode arr = msg.putArray("tool_calls");
            for (ToolExecutionRequest req : toolCalls) {
                arr.add(toToolCallNode(req));
            }
        }
        return msg;
    }

    /** langchain4j {@link TokenUsage} → int[3]{prompt,completion,total}；total 缺失（无 usage 帧）返回 null。 */
    public static int[] toUsage(TokenUsage usage) {
        if (usage == null || usage.totalTokenCount() == null) {
            return null;
        }
        return new int[]{nvl(usage.inputTokenCount()), nvl(usage.outputTokenCount()), usage.totalTokenCount()};
    }

    /** OpenAI 形状 tool_calls 项（含 function.name/arguments）→ {@link ToolExecutionRequest}。 */
    private static ToolExecutionRequest toToolExecutionRequest(Map<?, ?> tcMap) {
        String id = asText(tcMap.get("id"));
        Object fnObj = tcMap.get("function");
        String name = "";
        String args = "";
        if (fnObj instanceof Map<?, ?> fnMap) {
            name = asText(fnMap.get("name"));
            args = asText(fnMap.get("arguments")).isBlank() ? "{}" : asText(fnMap.get("arguments"));
        }
        return ToolExecutionRequest.builder()
                .id(id)
                .name(name)
                .arguments(args)
                .build();
    }

    private static String asText(Object o) {
        if (o == null) {
            return "";
        }
        if (o instanceof JsonNode node) {
            return node.isNull() || node.isMissingNode() ? "" : node.asText("");
        }
        return String.valueOf(o);
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v;
    }
}