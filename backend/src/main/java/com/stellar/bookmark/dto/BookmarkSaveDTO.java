package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 书签新增/编辑参数。
 */
@Data
public class BookmarkSaveDTO {

    /** 编辑时必填；新增时为空 */
    private Long id;

    /** 收藏网址（新增必填，编辑可改） */
    @NotBlank(message = "网址不能为空")
    @Size(max = 2000, message = "网址过长")
    private String url;

    /** 标题（新增时后端抓取，可覆盖） */
    @Size(max = 300, message = "标题过长")
    private String title;

    /** AI 简介或手动编辑 */
    @Size(max = 500, message = "简介过长")
    private String summary;

    /** 备注 */
    private String note;

    /** 分类 ID（null=未分类） */
    private Long categoryId;

    /** 是否公开：0 私有 1 公开 */
    private Integer isPublic;

    /** 是否密藏：1 是（强制 isPublic=0，仅 token 链接可达） */
    private Integer isSecret;

    /** 是否置顶：0 否 1 是 */
    private Integer isPinned;

    /** 是否跳过 AI 简介自动生成：true 关闭（标题仍照常抓取，健康检测仍执行） */
    private Boolean skipAiSummary;
}