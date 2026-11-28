package com.stellar.inbox.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收集箱笔记（管理员随手丢入的原始内容 + AI 整理结果 + 推送状态）。
 * <p>生命周期：丢入（待整理/整理中）→ AI 整理（待审核/整理失败）→ 站长审核编辑 → 推送 Memos（已推送）。
 * {@code status}：0待整理 1整理中 2待审核 3整理失败 4已推送。
 */
@Data
@TableName("inbox_note")
public class InboxNote {

    /** 状态常量 */
    public static final int STATUS_PENDING = 0;
    public static final int STATUS_ORGANIZING = 1;
    public static final int STATUS_REVIEW = 2;
    public static final int STATUS_FAILED = 3;
    public static final int STATUS_PUSHED = 4;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 丢入的原始内容（URL 或文本，只读不查重） */
    private String rawContent;

    /** AI 判定标题（审核可编辑） */
    private String title;

    /** AI 判定的笔记目的一句话（审核可编辑） */
    private String intent;

    /** 标签（逗号分隔，同 memos_note 口径，审核可编辑） */
    private String tags;

    /** AI 整理正文（Markdown，审核可编辑） */
    private String organizedContent;

    /** 状态：0待整理 1整理中 2待审核 3整理失败 4已推送 */
    private Integer status;

    /** 推送后的 Memos 笔记 uid（推送状态标记，同步会拉回 memos_note） */
    private String remoteUid;

    /** 整理所用 AI 模型 id（空=默认 TEXT 模型，重试沿用） */
    private Long modelId;

    /** 最近一次整理/推送失败原因（ALWAYS：成功/重试时置 null 也要落库清空，默认策略会忽略 null 导致旧报错残留） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String errorMsg;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
