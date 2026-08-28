package com.stellar.ai.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.stellar.ai.entity.AiChatMessage;
import com.stellar.ai.entity.AiKnowledgeChunk;
import com.stellar.ai.entity.RagEvalCase;
import com.stellar.ai.entity.RagEvalCaseDraft;
import com.stellar.ai.entity.RagEvalResult;
import com.stellar.ai.entity.RagFeedback;
import com.stellar.ai.mapper.AiChatMessageMapper;
import com.stellar.ai.mapper.AiKnowledgeChunkMapper;
import com.stellar.ai.mapper.RagEvalCaseDraftMapper;
import com.stellar.ai.mapper.RagEvalCaseMapper;
import com.stellar.ai.mapper.RagEvalResultMapper;
import com.stellar.ai.mapper.RagFeedbackMapper;
import com.stellar.ai.service.rag.RagHit;
import com.stellar.ai.service.rag.RagProperties;
import com.stellar.ai.service.rag.RagSearchService;
import com.stellar.ai.service.rag.RetrievalResult;
import com.stellar.ai.vo.RagEvalRunVO;
import com.stellar.ai.vo.RagFeedbackVO;
import com.stellar.ai.vo.RagSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link RagEvalService} 单测：跑分（纯检索路径 recall@k 计算、pass 判定、落 rag_eval_result、
 * runId 生成）、反馈分页带消息快照。纯 Mockito + ReflectionTestUtils 注入 topK。
 */
class RagEvalServiceTest {

    private RagEvalCaseMapper caseMapper;
    private RagEvalResultMapper resultMapper;
    private RagFeedbackMapper feedbackMapper;
    private AiChatMessageMapper messageMapper;
    private RagEvalCaseDraftMapper draftMapper;
    private AiKnowledgeChunkMapper chunkMapper;
    private RagSearchService ragSearchService;
    private RagEvalService service;

    @BeforeEach
    void setUp() {
        caseMapper = mock(RagEvalCaseMapper.class);
        resultMapper = mock(RagEvalResultMapper.class);
        feedbackMapper = mock(RagFeedbackMapper.class);
        messageMapper = mock(AiChatMessageMapper.class);
        draftMapper = mock(RagEvalCaseDraftMapper.class);
        chunkMapper = mock(AiKnowledgeChunkMapper.class);
        ragSearchService = mock(RagSearchService.class);
        service = new RagEvalService(caseMapper, resultMapper, feedbackMapper,
                messageMapper, ragSearchService, new ObjectMapper(), new RagProperties(),
                draftMapper, chunkMapper);
        // 纯 Mockito 单测无 Spring 容器，需手动初始化 LambdaQueryWrapper 依赖的 TableInfo
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AiChatMessage.class);
        TableInfoHelper.initTableInfo(assistant, RagEvalCaseDraft.class);
    }

    private RagEvalCase caseRow(Long id, String query, String expectedSrcs) {
        RagEvalCase c = new RagEvalCase();
        c.setId(id);
        c.setQuery(query);
        c.setExpectedSources(expectedSrcs);
        return c;
    }

    private RetrievalResult resultWith(String... sourceKeys) {
        List<RagHit> hits = new ArrayList<>();
        for (String k : sourceKeys) {
            String[] parts = k.split(":", 2);
            hits.add(new RagHit(parts[0], parts[1], "t", null, null, 0.9));
        }
        return new RetrievalResult("q", hits, Map.of(), 1);
    }

    @Test
    void runEvaluation_命中期望_recall和pass正确() {
        when(caseMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(caseRow(1L, "问题A", "[\"memos:12\",\"kb:3\"]"),
                        caseRow(2L, "问题B", "[\"memos:99\"]")));
        // case1: top 命中 memos:12（期望 2 命中 1 → recall 0.5, pass）
        when(ragSearchService.searchTopK(eq("问题A"), eq(null), eq(true), eq(4)))
                .thenReturn(resultWith("memos:12", "kb:9"));
        // case2: 期望 memos:99 未命中 → recall 0, fail
        when(ragSearchService.searchTopK(eq("问题B"), eq(null), eq(true), eq(4)))
                .thenReturn(resultWith("memos:1", "memos:2"));

        RagEvalRunVO vo = service.runEvaluation();

        assertNotNull(vo.runId());
        assertEquals(2, vo.total());
        assertEquals(1, vo.passCount());
        assertEquals(1, vo.failCount());
        assertEquals(0.25, vo.recallAvg(), 1e-6); // (0.5+0)/2
        // 两条结果都落库
        verify(resultMapper, org.mockito.Mockito.times(2)).insert(any(RagEvalResult.class));
        assertEquals(2, vo.details().size());
        assertEquals(0.5, vo.details().get(0).recall(), 1e-6);
        assertTrue(vo.details().get(0).pass());
        assertFalse(vo.details().get(1).pass());
    }

    @Test
    void runEvaluation_空评估集_抛异常() {
        when(caseMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        try {
            service.runEvaluation();
            org.junit.jupiter.api.Assertions.fail("应抛异常");
        } catch (com.stellar.common.BusinessException e) {
            assertTrue(e.getMessage().contains("评估集为空"));
        }
    }

    @Test
    void runEvaluation_full模式_走完整管线并落库模式() {
        when(caseMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(caseRow(1L, "问题A", "[\"memos:12\"]")));
        when(ragSearchService.searchFull(eq("问题A"), eq(null), eq(true), isNull()))
                .thenReturn(resultWith("memos:12"));

        RagEvalRunVO vo = service.runEvaluation("full");

        assertEquals("full", vo.mode());
        assertEquals(1, vo.passCount());
        // full 走 searchFull（完整管线、不吃相关性闸门），不走 searchTopK
        verify(ragSearchService).searchFull(eq("问题A"), eq(null), eq(true), isNull());
        verify(ragSearchService, never()).searchTopK(any(), any(), anyBoolean(), anyInt());
        // 落库结果带模式标记
        org.mockito.ArgumentCaptor<RagEvalResult> cap =
                org.mockito.ArgumentCaptor.forClass(RagEvalResult.class);
        verify(resultMapper).insert(cap.capture());
        assertEquals("full", cap.getValue().getMode());
    }

    @Test
    void runEvaluation_非法mode_抛异常() {
        assertThrows(com.stellar.common.BusinessException.class, () -> service.runEvaluation("weird"));
    }

    @Test
    void pageFeedback_联查消息快照() {
        RagFeedback fb = new RagFeedback();
        fb.setId(1L);
        fb.setMessageId(10L);
        fb.setValue(-1);
        fb.setSubjectType("account");
        fb.setSubjectId("1");
        fb.setCreateTime(LocalDateTime.now());
        Page<RagFeedback> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(fb));
        when(feedbackMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(page);

        AiChatMessage m = new AiChatMessage();
        m.setId(10L);
        m.setContent("回答内容");
        when(messageMapper.selectBatchIds(anyList())).thenReturn(List.of(m));

        Page<RagFeedbackVO> voPage = service.pageFeedback(-1, 1, 10);

        assertEquals(1, voPage.getRecords().size());
        RagFeedbackVO vo = voPage.getRecords().get(0);
        assertEquals(-1, vo.value());
        assertEquals("回答内容", vo.content());
    }

    // ===== 候选自动采集（数据飞轮）=====

    private RagFeedback likedFb(Long messageId) {
        RagFeedback fb = new RagFeedback();
        fb.setMessageId(messageId);
        fb.setValue(1);
        return fb;
    }

    private AiChatMessage assistantMsg(Long id, Long sessionId, String ragRefs) {
        AiChatMessage m = new AiChatMessage();
        m.setId(id);
        m.setSessionId(sessionId);
        m.setRole("assistant");
        m.setRagRefs(ragRefs);
        return m;
    }

    private AiChatMessage userMsg(Long id, Long sessionId, String content) {
        AiChatMessage m = new AiChatMessage();
        m.setId(id);
        m.setSessionId(sessionId);
        m.setRole("user");
        m.setContent(content);
        return m;
    }

    @Test
    void collectDrafts_点赞带引用_生成草稿并反查kb() {
        when(feedbackMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(likedFb(10L)));
        String refs = RagSource.toJson(List.of(
                new RagSource("kb", "12", "t", null, 0.9),
                new RagSource("memos", "3", "n", "u", 0.8)));
        // 第一次查 assistant、第二次查前一条 user（consecutive stub）
        when(messageMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(assistantMsg(10L, 5L, refs)), List.of(userMsg(9L, 5L, "交通灯识别方案？")));
        when(draftMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        AiKnowledgeChunk chunk = new AiKnowledgeChunk();
        chunk.setId(12L);
        chunk.setKbId(1L);
        when(chunkMapper.selectBatchIds(anyList())).thenReturn(List.of(chunk));

        int added = service.collectDrafts();

        assertEquals(1, added);
        org.mockito.ArgumentCaptor<RagEvalCaseDraft> cap =
                org.mockito.ArgumentCaptor.forClass(RagEvalCaseDraft.class);
        verify(draftMapper).insert(cap.capture());
        RagEvalCaseDraft d = cap.getValue();
        assertEquals("交通灯识别方案？", d.getQuery());
        assertEquals(1L, d.getKbId()); // kb:12 反查同属 kb 1 → 自动填
        assertTrue(d.getExpectedSources().contains("kb:12"));
        assertTrue(d.getExpectedSources().contains("memos:3"));
        assertEquals(10L, d.getSourceMessageId());
        assertTrue(d.getNote().contains("自动采集"));
    }

    @Test
    void collectDrafts_重复采集_去重跳过() {
        when(feedbackMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(likedFb(10L)));
        when(messageMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(assistantMsg(10L, 5L,
                        RagSource.toJson(List.of(new RagSource("memos", "3", "n", "u", 0.8))))));
        RagEvalCaseDraft existed = new RagEvalCaseDraft();
        existed.setSourceMessageId(10L);
        when(draftMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(existed));

        assertEquals(0, service.collectDrafts());
        verify(draftMapper, never()).insert(any(RagEvalCaseDraft.class));
    }

    @Test
    void collectDrafts_无user消息_跳过() {
        when(feedbackMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(likedFb(10L)));
        when(messageMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(assistantMsg(10L, 5L,
                        RagSource.toJson(List.of(new RagSource("memos", "3", "n", "u", 0.8))))),
                List.of()); // 前一条 user 消息不存在
        when(draftMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        assertEquals(0, service.collectDrafts());
        verify(draftMapper, never()).insert(any(RagEvalCaseDraft.class));
    }

    @Test
    void confirmDrafts_批量复制入库并删除草稿() {
        RagEvalCaseDraft d1 = new RagEvalCaseDraft();
        d1.setId(1L);
        d1.setQuery("问题A");
        d1.setKbId(1L);
        d1.setExpectedSources("[\"kb:12\"]");
        d1.setNote("自动采集");
        RagEvalCaseDraft d2 = new RagEvalCaseDraft();
        d2.setId(2L);
        d2.setQuery("问题B");
        d2.setExpectedSources("[\"memos:3\"]");
        when(draftMapper.selectBatchIds(anyList())).thenReturn(List.of(d1, d2));

        int confirmed = service.confirmDrafts(List.of(1L, 2L));

        assertEquals(2, confirmed);
        org.mockito.ArgumentCaptor<RagEvalCase> cap =
                org.mockito.ArgumentCaptor.forClass(RagEvalCase.class);
        verify(caseMapper, org.mockito.Mockito.times(2)).insert(cap.capture());
        verify(draftMapper, org.mockito.Mockito.times(2)).deleteById(anyLong());
        assertEquals("问题A", cap.getAllValues().get(0).getQuery());
        assertEquals("[\"kb:12\"]", cap.getAllValues().get(0).getExpectedSources());
        assertEquals(1L, cap.getAllValues().get(0).getKbId());
        assertEquals("问题B", cap.getAllValues().get(1).getQuery());
    }

    @Test
    void confirmDrafts_空ids_返回0() {
        assertEquals(0, service.confirmDrafts(List.of()));
        verify(caseMapper, never()).insert(any(RagEvalCase.class));
    }
}