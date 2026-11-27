package com.stellar.inbox.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 收集箱笔记视图（contentType 由原始内容派生，非落库列）。
 */
@Data
public class InboxNoteVO {

    private Long id;

    /** 丢入的原始内容 */
    private String rawContent;

    /** 内容类型（派生）：GITHUB / URL / TEXT */
    private String contentType;

    /** 标题 */
    private String title;

    /** 笔记目的一句话 */
    private String intent;

    /** 标签列表 */
    private List<String> tags;

    /** 整理正文（Markdown） */
    private String organizedContent;

    /** 状态：0待整理 1整理中 2待审核 3整理失败 4已推送 */
    private Integer status;

    /** 推送后的 Memos 笔记 uid */
    private String remoteUid;

    /** 整理所用 AI 模型 id */
    private Long modelId;

    /** 最近一次失败原因 */
    private String errorMsg;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
