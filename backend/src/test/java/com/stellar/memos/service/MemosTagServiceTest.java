package com.stellar.memos.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.ai.service.AiAgentLoopService;
import com.stellar.ai.tool.WebPageFetchTool;
import com.stellar.common.BusinessException;
import com.stellar.infra.ExternalCallLogger;
import com.stellar.infra.SubjectUtils;
import com.stellar.memos.client.MemosApiClient;
import com.stellar.memos.entity.MemosNote;
import com.stellar.memos.mapper.MemosNoteMapper;
import com.stellar.memos.vo.MemosJobResultVO;
import com.stellar.system.service.SysSettingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * {@link MemosTagService} 单测：AI 勾选打标签+自动写回、标签写回去重与兜底
 * （自 {@link MemosServiceTest} 迁入，随 aiTag/pushTags 拆分到 MemosTagService）。
 */
@ExtendWith(MockitoExtension.class)
class MemosTagServiceTest {

    @Mock
    private MemosNoteMapper memosNoteMapper;
    @Mock
    private MemosApiClient memosApiClient;
    @Mock
    private SysSettingService sysSettingService;
    @Mock
    private AiAgentLoopService agentLoopService;
    @Mock
    private WebPageFetchTool webPageFetchTool;
    @Mock
    private ExternalCallLogger externalCallLogger;

    private MemosTagCodec tagCodec;
    private MemosTagService service;
    private MockedStatic<SubjectUtils> subjectMock;

    @BeforeEach
    void setUp() {
        // aiTag 走 SubjectUtils 归属（内部 StpUtil 需 web 上下文），单测静态 mock 为登录主体
        subjectMock = org.mockito.Mockito.mockStatic(SubjectUtils.class,
                org.mockito.Mockito.withSettings().lenient());
        subjectMock.when(SubjectUtils::subjectType).thenReturn("account");
        subjectMock.when(SubjectUtils::subjectId).thenReturn("1");
        tagCodec = new MemosTagCodec(new ObjectMapper());
        service = new MemosTagService(memosNoteMapper, memosApiClient, sysSettingService,
                agentLoopService, webPageFetchTool, externalCallLogger, tagCodec);
    }

    @AfterEach
    void closeSubjectMock() {
        subjectMock.close();
    }

    private void mockConfig(String baseUrl, String token) {
        when(sysSettingService.get(MemosService.KEY_BASE_URL, "")).thenReturn(baseUrl);
        when(sysSettingService.get(MemosService.KEY_TOKEN, "")).thenReturn(token);
    }

    private MemosNote note(long id, String uid, String content) {
        MemosNote n = new MemosNote();
        n.setId(id);
        n.setUid(uid);
        n.setContent(content);
        n.setRemoteDeleted(0);
        return n;
    }

    // ===== AI 打标签（勾选 + 自动写回） =====

    @Test
    void aiTag_勾选成功_合并标签_自动写回() {
        mockConfig("https://memo.booksy.cf", "tok");
        when(sysSettingService.get(MemosService.KEY_PROMPT, "")).thenReturn("");
        MemosNote n1 = note(1, "u1", "关于 spring boot 的文章");
        MemosNote n2 = note(2, "u2", "读书笔记");
        when(memosNoteMapper.selectBatchIds(any())).thenReturn(List.of(n1, n2));
        when(agentLoopService.runWithDegrade(any(), any(), any(), eq(5L), anyString(), anyString()))
                .thenReturn("编程、后端")
                .thenReturn("读书");

        MemosJobResultVO result = service.aiTag(List.of(1L, 2L), 5L);

        assertEquals(2, result.getProcessed());
        assertEquals(2, result.getSuccess());
        assertEquals(0, result.getFailed());
        assertEquals(2, result.getPushSuccess());
        assertEquals(0, result.getPushFailed());
        assertEquals("编程,后端", n1.getTags());
        assertEquals(1, n1.getTagsSynced());
        verify(agentLoopService, times(2)).runWithDegrade(any(), any(), any(), eq(5L), anyString(), anyString());
        verify(memosApiClient).updateContent("https://memo.booksy.cf", "tok", "u1",
                "关于 spring boot 的文章\n\n#编程 #后端");
        verify(memosApiClient).updateContent("https://memo.booksy.cf", "tok", "u2", "读书笔记\n\n#读书");
        // 每条笔记打标一次 + 写回一次
        verify(memosNoteMapper, times(4)).updateById(any(MemosNote.class));
        verify(externalCallLogger, times(2)).success(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void aiTag_已打标笔记重新打标_标签合并去重() {
        mockConfig("https://memo.booksy.cf", "tok");
        when(sysSettingService.get(MemosService.KEY_PROMPT, "")).thenReturn("");
        MemosNote n = note(1, "u1", "内容 #old #dup");
        n.setTags("old,dup");
        when(memosNoteMapper.selectBatchIds(any())).thenReturn(List.of(n));
        when(agentLoopService.runWithDegrade(any(), any(), any(), eq(null), anyString(), anyString())).thenReturn("new,dup");

        MemosJobResultVO result = service.aiTag(List.of(1L), null);

        assertEquals("old,dup,new", n.getTags());
        assertEquals(1, result.getSuccess());
        assertEquals(1, result.getPushSuccess());
        verify(memosApiClient).updateContent("https://memo.booksy.cf", "tok", "u1", "内容 #old #dup\n\n#new");
    }

    @Test
    void aiTag_自动写回失败_保持待写回() {
        mockConfig("https://memo.booksy.cf", "tok");
        when(sysSettingService.get(MemosService.KEY_PROMPT, "")).thenReturn("");
        MemosNote n = note(1, "u1", "内容");
        when(memosNoteMapper.selectBatchIds(any())).thenReturn(List.of(n));
        when(agentLoopService.runWithDegrade(any(), any(), any(), eq(null), anyString(), anyString())).thenReturn("标签a");
        doThrow(new BusinessException("HTTP 500")).when(memosApiClient)
                .updateContent(anyString(), anyString(), anyString(), anyString());

        MemosJobResultVO result = service.aiTag(List.of(1L), null);

        assertEquals(1, result.getSuccess());
        assertEquals(1, result.getPushFailed());
        assertEquals(0, result.getPushSuccess());
        assertEquals(0, n.getTagsSynced());
    }

    @Test
    void aiTag_远端已删笔记_跳过不打标() {
        mockConfig("https://memo.booksy.cf", "tok");
        when(sysSettingService.get(MemosService.KEY_PROMPT, "")).thenReturn("");
        MemosNote n = note(1, "u1", "内容");
        n.setRemoteDeleted(1);
        when(memosNoteMapper.selectBatchIds(any())).thenReturn(List.of(n));

        MemosJobResultVO result = service.aiTag(List.of(1L), null);

        assertEquals(1, result.getSkipped());
        assertEquals(0, result.getSuccess());
        verify(agentLoopService, never()).runWithDegrade(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aiTag_LLM输出为空_记失败_不更新() {
        mockConfig("https://memo.booksy.cf", "tok");
        when(sysSettingService.get(MemosService.KEY_PROMPT, "")).thenReturn("");
        MemosNote n = note(1, "u1", "内容");
        when(memosNoteMapper.selectBatchIds(any())).thenReturn(List.of(n));
        when(agentLoopService.runWithDegrade(any(), any(), any(), eq(null), anyString(), anyString())).thenReturn("  ");

        MemosJobResultVO result = service.aiTag(List.of(1L), null);

        assertEquals(1, result.getFailed());
        verify(memosNoteMapper, never()).updateById(any(MemosNote.class));
        verify(memosApiClient, never()).updateContent(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void aiTag_LLM异常_记失败() {
        mockConfig("https://memo.booksy.cf", "tok");
        when(sysSettingService.get(MemosService.KEY_PROMPT, "")).thenReturn("");
        MemosNote n = note(1, "u1", "内容");
        when(memosNoteMapper.selectBatchIds(any())).thenReturn(List.of(n));
        when(agentLoopService.runWithDegrade(any(), any(), any(), eq(null), anyString(), anyString()))
                .thenThrow(new RuntimeException("llm down"));

        MemosJobResultVO result = service.aiTag(List.of(1L), null);

        assertEquals(1, result.getFailed());
    }

    // ===== 标签写回 =====

    @Test
    void pushTags_写回成功_置已同步() {
        mockConfig("https://memo.booksy.cf", "tok");
        MemosNote n = note(1, "u1", "正文");
        n.setTags("a,b");
        n.setTagsSynced(0);
        when(memosNoteMapper.selectList(any())).thenReturn(List.of(n));

        MemosJobResultVO result = service.pushTags();

        verify(memosApiClient).updateContent("https://memo.booksy.cf", "tok", "u1", "正文\n\n#a #b");
        assertEquals(1, result.getSuccess());
        assertEquals(1, n.getTagsSynced());
    }

    @Test
    void pushTags_标签已在content_跳过并视为同步() {
        mockConfig("https://memo.booksy.cf", "tok");
        MemosNote n = note(1, "u1", "正文 #a");
        n.setTags("a");
        n.setTagsSynced(0);
        when(memosNoteMapper.selectList(any())).thenReturn(List.of(n));

        MemosJobResultVO result = service.pushTags();

        verify(memosApiClient, never()).updateContent(anyString(), anyString(), anyString(), anyString());
        assertEquals(1, result.getSkipped());
        assertEquals(1, n.getTagsSynced());
    }

    @Test
    void pushTags_写回失败_保持待同步() {
        mockConfig("https://memo.booksy.cf", "tok");
        MemosNote n = note(1, "u1", "正文");
        n.setTags("a");
        n.setTagsSynced(0);
        when(memosNoteMapper.selectList(any())).thenReturn(List.of(n));
        doThrow(new BusinessException("HTTP 500")).when(memosApiClient)
                .updateContent(anyString(), anyString(), anyString(), anyString());

        MemosJobResultVO result = service.pushTags();

        assertEquals(1, result.getFailed());
        assertEquals(0, n.getTagsSynced());
    }

    @Test
    void pushTags_无标签笔记_跳过() {
        mockConfig("https://memo.booksy.cf", "tok");
        MemosNote n = note(1, "u1", "正文");
        n.setTags("");
        n.setTagsSynced(0);
        when(memosNoteMapper.selectList(any())).thenReturn(List.of(n));

        MemosJobResultVO result = service.pushTags();

        assertEquals(1, result.getSkipped());
        verify(memosApiClient, never()).updateContent(anyString(), anyString(), anyString(), anyString());
    }
}
