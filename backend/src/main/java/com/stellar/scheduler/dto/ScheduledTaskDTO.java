package com.stellar.scheduler.dto;

import lombok.Data;

@Data
public class ScheduledTaskDTO {

    private String name;

    /** AI_TEMPLATE / FETCH_URL / REPORT */
    private String type;

    private String cron;

    /** 动作参数 JSON */
    private String payload;

    /** 0=停用 1=启用 */
    private Integer enabled;
}
