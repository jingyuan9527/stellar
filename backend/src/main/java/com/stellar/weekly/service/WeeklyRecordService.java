package com.stellar.weekly.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.BusinessException;
import com.stellar.weekly.entity.WeeklyRecord;
import com.stellar.weekly.entity.WeeklyReport;
import com.stellar.weekly.mapper.WeeklyRecordMapper;
import com.stellar.weekly.mapper.WeeklyReportMapper;
import com.stellar.weekly.port.SchedulerInfoPort;
import com.stellar.weekly.util.WeekKeys;
import com.stellar.weekly.vo.WeeklyOverviewVO;
import com.stellar.weekly.vo.WeeklyScheduleVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 周报速记：工作内容的随手提交与本周查询。
 * <p>所有查询按登录用户隔离；删除仅限本人记录。
 */
@Service
@RequiredArgsConstructor
public class WeeklyRecordService {

    public static final String TASK_TYPE_WEEKLY_REPORT = "WEEKLY_REPORT";

    private final WeeklyRecordMapper recordMapper;
    private final WeeklyReportMapper reportMapper;
    private final SchedulerInfoPort schedulerInfoPort;

    public Long create(Long userId, String content) {
        WeeklyRecord record = new WeeklyRecord();
        record.setUserId(userId);
        record.setContent(content.trim());
        record.setRecordDate(LocalDate.now());
        record.setDeleted(0);
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        recordMapper.insert(record);
        return record.getId();
    }

    /** 本周记录（本周一 00:00 起，含补记的更早日期），按日期升序。 */
    public List<WeeklyRecord> currentWeek(Long userId) {
        return recordMapper.selectList(new LambdaQueryWrapper<WeeklyRecord>()
                .eq(WeeklyRecord::getUserId, userId)
                .ge(WeeklyRecord::getRecordDate, WeekKeys.weekStart(LocalDate.now()))
                .orderByAsc(WeeklyRecord::getRecordDate)
                .orderByAsc(WeeklyRecord::getCreateTime));
    }

    public void delete(Long userId, Long id) {
        WeeklyRecord record = recordMapper.selectById(id);
        if (record == null) {
            throw new BusinessException("记录不存在");
        }
        if (!record.getUserId().equals(userId)) {
            throw new BusinessException("无权删除他人记录");
        }
        recordMapper.deleteById(id);
    }

    /** 周报页状态卡：本周进度 + 下次自动生成时间 + 最近一份周报。 */
    public WeeklyOverviewVO overview(Long userId) {
        WeeklyOverviewVO vo = new WeeklyOverviewVO();
        vo.setWeekKey(WeekKeys.of(LocalDate.now()));
        vo.setRecordCount(recordMapper.selectCount(new LambdaQueryWrapper<WeeklyRecord>()
                .eq(WeeklyRecord::getUserId, userId)
                .ge(WeeklyRecord::getRecordDate, WeekKeys.weekStart(LocalDate.now()))));
        vo.setNextGenerateTime(schedulerInfoPort.nextRunTime(TASK_TYPE_WEEKLY_REPORT));
        vo.setLatestReport(reportMapper.selectOne(new LambdaQueryWrapper<WeeklyReport>()
                .eq(WeeklyReport::getUserId, userId)
                .orderByDesc(WeeklyReport::getCreateTime)
                .last("LIMIT 1")));
        return vo;
    }

    /** 自动生成任务状态（设置页只读展示；启停唯一开关在定时任务中心）。 */
    public WeeklyScheduleVO schedule() {
        SchedulerInfoPort.Status s = schedulerInfoPort.taskStatus(TASK_TYPE_WEEKLY_REPORT);
        return new WeeklyScheduleVO(s.enabled(), s.cron(), s.nextRun());
    }
}
