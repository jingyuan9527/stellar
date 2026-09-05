package com.stellar.weekly.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("weekly_report")
public class WeeklyReport {

    /** 状态：生成成功 */
    public static final String STATUS_GENERATED = "generated";
    /** 状态：生成失败（含投递失败，errorMsg 记录原因） */
    public static final String STATUS_FAILED = "failed";

    /** 触发方式：定时任务 */
    public static final String TYPE_AUTO = "AUTO";
    /** 触发方式：手动触发 */
    public static final String TYPE_MANUAL = "MANUAL";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** ISO 周标识，如 2026-W36（与 userId 联合唯一，重复生成覆盖） */
    private String weekKey;

    /** LLM 生成的周报标题 */
    private String title;

    /** Markdown 周报正文 */
    private String content;

    /** 汇总时的工作记录条数 */
    private Integer recordCount;

    /** generated / failed */
    private String status;

    /** AUTO=定时任务 / MANUAL=手动触发 */
    private String generateType;

    /** 生成所用模型（空=默认文本模型） */
    private Long modelId;

    private String errorMsg;

    @TableLogic
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
