package com.stellar.scheduler.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("scheduled_task")
public class ScheduledTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务名（展示用） */
    private String name;

    /** 动作类型：AI_TEMPLATE / FETCH_URL / REPORT / WEEKLY_REPORT */
    private String type;

    /** cron 表达式，用于计算下一次执行时间 */
    private String cron;

    /** 动作参数（JSON）：AI_TEMPLATE={templateId,vars} / FETCH_URL={url} / REPORT={templateId,email,subject} / WEEKLY_REPORT={} */
    private String payload;

    /** 0=停用 1=启用 */
    private Integer enabled;

    private LocalDateTime lastRun;

    private LocalDateTime nextRun;

    /** idle / running / success / failed */
    private String status;

    private String errorMsg;

    @TableLogic
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
