package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 书签批量新增参数：一行一个 URL。
 */
@Data
public class BookmarkBatchCreateDTO {

    /** 每行一个 URL（空行 / # 注释行跳过，批次内重复行合并） */
    @NotBlank(message = "网址列表不能为空")
    private String urls;

    /** 默认分类 ID（null=未分类） */
    private Long categoryId;

    /** 是否公开：0 私有 1 公开（默认 0） */
    private Integer isPublic;

    /** 是否密藏：1 是（仅 token 链接可达，强制 isPublic=0） */
    private Integer isSecret;

    /** 是否跳过 AI 简介自动生成：true 关闭（跟随单条模式，标题仍抓取、健康检测仍执行） */
    private Boolean skipAiSummary;
}