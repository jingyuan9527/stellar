package com.stellar.scheduler.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("scheduled_task_log")
public class ScheduledTaskLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long taskId;

    /** success / failed */
    private String status;

    /** 动作输出摘要（抓取文本 / 生成内容截断 / 发送结果） */
    private String output;

    private String errorMsg;

    private Long durationMs;

    private LocalDateTime createTime;
}
