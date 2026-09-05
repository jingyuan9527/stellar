package com.stellar.weekly.service;

import com.stellar.ai.service.AiChatService;
import com.stellar.ai.service.AiNotifyPublisher;
import com.stellar.ai.vo.AiNotifyMessage;
import com.stellar.common.BusinessException;
import com.stellar.infra.EmailGateway;
import com.stellar.system.entity.SysUser;
import com.stellar.system.service.SysSettingService;
import com.stellar.system.service.UserService;
import com.stellar.weekly.entity.WeeklyRecord;
import com.stellar.weekly.entity.WeeklyReport;
import com.stellar.weekly.mapper.WeeklyRecordMapper;
import com.stellar.weekly.mapper.WeeklyReportMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * {@link WeeklyReportService} 单测：Mock 掉 LLM/邮件/SSE 依赖，覆盖
 * prompt 组装、标题拆分、upsert 覆盖、单用户失败隔离、开关跳过与邮件降级。
 */
@ExtendWith(MockitoExtension.class)
class WeeklyReportServiceTest {

    @Mock
    private WeeklyRecordMapper recordMapper;
    @Mock
    private WeeklyReportMapper reportMapper;
    @Mock
    private UserService userService;
    @Mock
    private AiChatService aiChatService;
    @Mock
    private EmailGateway emailGateway;
    @Mock
    private AiNotifyPublisher aiNotifyPublisher;
    @Mock
    private SysSettingService settingService;

    private WeeklyReportService service;

    private static final String WEEK_KEY = "2026-W36";
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 31);

    @BeforeEach
    void setUp() {
        service = new WeeklyReportService(recordMapper, reportMapper, userService,
                aiChatService, emailGateway, aiNotifyPublisher, settingService);
        lenient().doReturn("").when(settingService).get("weekly.report.model_id", "");
        lenient().doReturn("").when(settingService).get("weekly.report.prompt", "");
    }

    private WeeklyRecord record(long id, LocalDate date, String content) {
        WeeklyRecord r = new WeeklyRecord();
        r.setId(id);
        r.setUserId(1L);
        r.setContent(content);
        r.setRecordDate(date);
        return r;
    }

    private void stubRecords(long userId, List<WeeklyRecord> records) {
        when(recordMapper.selectList(any())).thenReturn(records);
    }

    private void stubNoExistingReport() {
        when(reportMapper.selectOne(any())).thenReturn(null);
    }

    @Test
    void prompt_包含周标识与全部记录() {
        List<WeeklyRecord> records = List.of(
                record(1, MONDAY, "完成登录模块重构"),
                record(2, MONDAY.plusDays(1), "修复时区 bug"));
        String prompt = service.buildPrompt(WEEK_KEY, records);
        assertTrue(prompt.contains(WEEK_KEY));
        assertTrue(prompt.contains("[08-31 周一] 完成登录模块重构"));
        assertTrue(prompt.contains("[09-01 周二] 修复时区 bug"));
    }

    @Test
    void prompt_自定义模板走占位符替换() {
        when(settingService.get("weekly.report.prompt", ""))
                .thenReturn("周报 {{weekKey}}：\n{{records}}");
        String prompt = service.buildPrompt(WEEK_KEY, List.of(record(1, MONDAY, "写文档")));
        assertTrue(prompt.startsWith("周报 " + WEEK_KEY + "："));
        assertTrue(prompt.contains("写文档"));
        assertFalse(prompt.contains("{{"));
    }

    @Test
    void 标题拆分_首行一级标题() {
        String[] parts = service.splitTitle("# 登录模块重构完成\n\n## 本周完成\n- 重构", WEEK_KEY);
        assertEquals("登录模块重构完成", parts[0]);
        assertEquals("## 本周完成\n- 重构", parts[1]);
    }

    @Test
    void 标题拆分_无标题行时以周标识兜底() {
        String[] parts = service.splitTitle("直接正文", WEEK_KEY);
        assertEquals("周报 " + WEEK_KEY, parts[0]);
        assertEquals("直接正文", parts[1]);
    }

    @Test
    void 生成_新记录走insert并投递邮件与SSE() {
        stubRecords(1L, List.of(record(1, MONDAY, "完成登录模块重构")));
        stubNoExistingReport();
        when(aiChatService.chatCompletionWithMessages(anyList(), isNull(), eq("account"), eq("1")))
                .thenReturn("# 登录模块重构完成\n## 本周完成");
        when(emailGateway.isEnabled()).thenReturn(true);
        SysUser user = new SysUser();
        user.setId(1L);
        user.setEmail("me@example.com");
        when(userService.getById(1L)).thenReturn(user);

        service.generateForUser(1L, WEEK_KEY, MONDAY, WeeklyReport.TYPE_AUTO);

        ArgumentCaptor<WeeklyReport> captor = ArgumentCaptor.forClass(WeeklyReport.class);
        verify(reportMapper).insert((WeeklyReport) captor.capture());
        WeeklyReport saved = captor.getValue();
        assertEquals(WEEK_KEY, saved.getWeekKey());
        assertEquals("登录模块重构完成", saved.getTitle());
        assertEquals(1, saved.getRecordCount());
        assertEquals(WeeklyReport.STATUS_GENERATED, saved.getStatus());
        assertNull(saved.getModelId());
        verify(emailGateway).send(eq("me@example.com"), contains(WEEK_KEY), contains("## 本周完成"));
        verify(aiNotifyPublisher).publish(new AiNotifyMessage("account:1", "weekly", saved.getId(), "completed"));
    }

    @Test
    void 生成_已存在本周周报时走update覆盖() {
        stubRecords(1L, List.of(record(1, MONDAY, "补记内容")));
        WeeklyReport existing = new WeeklyReport();
        existing.setId(9L);
        existing.setUserId(1L);
        existing.setWeekKey(WEEK_KEY);
        existing.setStatus(WeeklyReport.STATUS_FAILED);
        when(reportMapper.selectOne(any())).thenReturn(existing);
        when(aiChatService.chatCompletionWithMessages(anyList(), isNull(), eq("account"), eq("1")))
                .thenReturn("# 新标题\n正文");
        when(emailGateway.isEnabled()).thenReturn(false);

        service.generateForUser(1L, WEEK_KEY, MONDAY, WeeklyReport.TYPE_MANUAL);

        verify(reportMapper, never()).insert(any(WeeklyReport.class));
        verify(reportMapper).updateById(existing);
        assertEquals("新标题", existing.getTitle());
        assertEquals(WeeklyReport.STATUS_GENERATED, existing.getStatus());
        assertEquals(WeeklyReport.TYPE_MANUAL, existing.getGenerateType());
        // 邮件未启用：静默降级，仅站内通知
        verify(emailGateway, never()).send(any(), any(), any());
    }

    @Test
    void 生成_本周无记录时抛业务异常() {
        stubRecords(1L, List.of());
        assertThrows(BusinessException.class,
                () -> service.generateForUser(1L, WEEK_KEY, MONDAY, WeeklyReport.TYPE_AUTO));
        verify(aiChatService, never()).chatCompletionWithMessages(anyList(), any(), anyString(), anyString());
    }

    @Test
    void 定时生成_单用户失败不影响其他用户() {
        when(settingService.getAsBoolean("weekly.report.enabled", true)).thenReturn(true);
        when(recordMapper.selectUserIdsBetween(any(), any())).thenReturn(List.of(1L, 2L));
        when(recordMapper.selectList(any()))
                .thenReturn(List.of())                      // 用户 1：无记录 → 失败
                .thenReturn(List.of(record(2, MONDAY, "用户2的记录"))); // 用户 2：成功
        stubNoExistingReport();
        when(aiChatService.chatCompletionWithMessages(anyList(), isNull(), eq("account"), eq("2")))
                .thenReturn("# 用户2标题\n正文");
        when(emailGateway.isEnabled()).thenReturn(false);

        int ok = service.generateWeeklyReports(WeeklyReport.TYPE_AUTO);

        assertEquals(1, ok);
        verify(aiChatService, times(1)).chatCompletionWithMessages(anyList(), isNull(), eq("account"), eq("2"));
        // 用户 1 落 failed 记录（insert 两次：用户1 failed + 用户2 generated），并推送失败通知
        ArgumentCaptor<WeeklyReport> captor = ArgumentCaptor.forClass(WeeklyReport.class);
        verify(reportMapper, times(2)).insert((WeeklyReport) captor.capture());
        assertEquals(WeeklyReport.STATUS_FAILED, captor.getAllValues().get(0).getStatus());
        assertEquals(WeeklyReport.STATUS_GENERATED, captor.getAllValues().get(1).getStatus());
        verify(aiNotifyPublisher).publish(new AiNotifyMessage("account:1", "weekly", null, "failed"));
    }

    @Test
    void 定时生成_开关关闭时直接跳过() {
        when(settingService.getAsBoolean("weekly.report.enabled", true)).thenReturn(false);
        int ok = service.generateWeeklyReports(WeeklyReport.TYPE_AUTO);
        assertEquals(0, ok);
        verify(recordMapper, never()).selectUserIdsBetween(any(), any());
        verify(aiChatService, never()).chatCompletionWithMessages(anyList(), any(), anyString(), anyString());
    }

    @Test
    void 模型ID_非法配置时回退默认模型() {
        stubRecords(1L, List.of(record(1, MONDAY, "内容")));
        stubNoExistingReport();
        when(settingService.get("weekly.report.model_id", "")).thenReturn("abc");
        when(aiChatService.chatCompletionWithMessages(anyList(), isNull(), eq("account"), eq("1")))
                .thenReturn("# 标题\n正文");
        when(emailGateway.isEnabled()).thenReturn(false);

        service.generateForUser(1L, WEEK_KEY, MONDAY, WeeklyReport.TYPE_AUTO);

        // 非法 model_id → 走默认模型重载（modelId 为 null）
        verify(aiChatService).chatCompletionWithMessages(anyList(), isNull(), eq("account"), eq("1"));
        verify(aiChatService, never()).chatCompletionWithMessages(anyList(), eq(42L), anyString(), anyString());
    }

    @Test
    void 模型ID_合法配置时按指定模型调用() {
        stubRecords(1L, List.of(record(1, MONDAY, "内容")));
        stubNoExistingReport();
        when(settingService.get("weekly.report.model_id", "")).thenReturn("42");
        when(aiChatService.chatCompletionWithMessages(anyList(), eq(42L), eq("account"), eq("1")))
                .thenReturn("# 标题\n正文");
        when(emailGateway.isEnabled()).thenReturn(false);

        service.generateForUser(1L, WEEK_KEY, MONDAY, WeeklyReport.TYPE_AUTO);

        verify(aiChatService).chatCompletionWithMessages(anyList(), eq(42L), eq("account"), eq("1"));
        verify(aiChatService, never()).chatCompletionWithMessages(anyList(), isNull(), anyString(), anyString());
    }
}
