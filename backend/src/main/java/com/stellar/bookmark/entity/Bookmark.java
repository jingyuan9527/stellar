package com.stellar.bookmark.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 书签（站主个人收藏池，无 owner 维度）。
 * <p>公开书签游客只读浏览；失效书签游客页隐藏，管理页保留可重测恢复。
 * {@code is_valid} 三态：1 正常 / 0 失效 / NULL 未检测。
 */
@Data
@TableName("bookmark")
public class Bookmark {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 收藏网址（业务层补齐 scheme 并查重，无 DB 唯一约束） */
    private String url;

    /** 标题（新增时抓取，可手动改） */
    private String title;

    /** AI 简介或手动编辑（20-60 字，空=未生成可刷新） */
    private String summary;

    /** 备注（可搜索） */
    private String note;

    /** 分类 ID（null=未分类） */
    private Long categoryId;

    /** 是否公开：0 私有 1 公开 */
    private Integer isPublic;

    /** 是否密藏：1 是（仅 token 链接可达，所有公开/管理页排除） 0 否 */
    private Integer isSecret;

    /** 链接有效性：1 正常 0 失效 NULL 未检测 */
    private Integer isValid;

    /** 是否置顶：0 否 1 是（优先排序） */
    private Integer isPinned;

    /** 上次链接检测时间 */
    private LocalDateTime validCheckedAt;

    /** AI 简介生成状态：0 未生成 1 生成中 2 成功 3 失败 */
    private Integer summaryStatus;

    /** 链接检测状态：0 未检测 1 检测中 2 已完成 */
    private Integer checkStatus;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}