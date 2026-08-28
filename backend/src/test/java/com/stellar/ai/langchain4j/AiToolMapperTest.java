package com.stellar.ai.langchain4j;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageType;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link AiToolMapper} 单测：验证现有调用方的 OpenAI 形状（工具定义/消息/tool_calls）
 * 在 langchain4j 边界的互转保持语义，防止迁移时工具解析或消息映射回退。
 */
class AiToolMapperTest {

    ObjectMapper mapper = new ObjectMapper();

    /** 与 AiChatToolService.synthesize_speech 相同的工具定义形状。 */
    private Map<String, Object> sampleTool() {
        return Map.of(
                "type", "function",
                "function", Map.of(
                        "name", "synthesize_speech",
                        "description", "文字转语音。",
                        "parameters", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "text", Map.of("type", "string", "description", "要朗读的完整文字内容")
                                ),
                                "required", List.of("text")
                        )
                )
        );
    }

    @Test
    void openAi工具定义_可转ToolSpecification() {
        List<ToolSpecification> specs = AiToolMapper.toToolSpecifications(List.of(sampleTool()));
        assertEquals(1, specs.size());
        assertEquals("synthesize_speech", specs.get(0).name());
        assertNotNull(specs.get(0).description());
        assertNotNull(specs.get(0).parameters());
    }

    @Test
    void 空工具列表_返回空() {
        assertTrue(AiToolMapper.toToolSpecifications(null).isEmpty());
        assertTrue(AiToolMapper.toToolSpecifications(List.of()).isEmpty());
    }

    @Test
    void system_user_client_千消息映射() {
        List<Map<String, Object>> msgs = List.of(
                Map.of("role", "system", "content", "sys"),
                Map.of("role", "user", "content", "你好"),
                Map.of("role", "assistant", "content", "hi"));
        List<ChatMessage> out = AiToolMapper.toChatMessages(msgs);
        assertEquals(3, out.size());
        assertEquals(ChatMessageType.SYSTEM, out.get(0).type());
        assertEquals(ChatMessageType.USER, out.get(1).type());
        assertEquals(ChatMessageType.AI, out.get(2).type());
    }

    @Test
    void assistant带tool_calls_保留调用() throws Exception {
        ObjectNode tc = mapper.createObjectNode();
        tc.put("id", "call_1");
        tc.put("type", "function");
        tc.putObject("function").put("name", "generate_image").put("arguments", "{\"prompt\":\"猫\"}");
        Map<String, Object> assistant = new HashMap<>();
        assistant.put("role", "assistant");
        assistant.put("content", null);
        assistant.put("tool_calls", List.of(mapper.convertValue(tc, Map.class)));
        // assistant + tool 结果两条回填原样走 mapper，能还原（AiAgentLoopService 的循环依赖此能力）
        ChatMessage out = AiToolMapper.toChatMessage(assistant);
        assertEquals(ChatMessageType.AI, out.type());
        List<ToolExecutionRequest> reqs = ((AiMessage) out).toolExecutionRequests();
        assertEquals(1, reqs.size());
        assertEquals("call_1", reqs.get(0).id());
        assertEquals("generate_image", reqs.get(0).name());
    }

    @Test
    void tool角色映射_带toolCallId() {
        Map<String, Object> toolMsg = Map.of("role", "tool", "tool_call_id", "call_1", "content", "成功");
        ChatMessage out = AiToolMapper.toChatMessage(toolMsg);
        assertEquals(ChatMessageType.TOOL_EXECUTION_RESULT, out.type());
        assertEquals("call_1", ((ToolExecutionResultMessage) out).id());
    }

    @Test
    void usage_total为空_返回null() {
        assertNull(AiToolMapper.toUsage(null));
        assertNull(AiToolMapper.toUsage(new TokenUsage(1, 2, null)));
        assertArrayEquals(new int[]{1, 2, 3}, AiToolMapper.toUsage(new TokenUsage(1, 2, 3)));
    }

    @Test
    void toOpenAiMessageNode_含toolCalls形状() throws Exception {
        dev.langchain4j.agent.tool.ToolExecutionRequest req =
                dev.langchain4j.agent.tool.ToolExecutionRequest.builder()
                        .id("call_1").name("fetch_url").arguments("{\"url\":\"https://a.example\"}").build();
        dev.langchain4j.data.message.AiMessage msg = dev.langchain4j.data.message.AiMessage.from(null, List.of(req));
        ObjectNode node = AiToolMapper.toOpenAiMessageNode(msg);
        assertEquals("assistant", node.path("role").asText());
        assertTrue(node.path("tool_calls").isArray());
        assertEquals("call_1", node.path("tool_calls").get(0).path("id").asText());
        assertEquals("fetch_url", node.path("tool_calls").get(0).path("function").path("name").asText());
    }
}