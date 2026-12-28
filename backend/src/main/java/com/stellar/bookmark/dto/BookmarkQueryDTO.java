package com.stellar.bookmark.dto;

import lombok.Data;

/**
 * 书签分页查询参数（管理页）。
 */
@Data
public class BookmarkQueryDTO {

    /** 页码（从 1 起） */
    private Integer pageNum = 1;

    /** 每页条数 */
    private Integer pageSize = 12;

    /** 关键字（匹配 title/summary/note/url/分类名） */
    private String keyword;

    /** 公开过滤：null 全部，0 私有，1 公开 */
    private Integer isPublic;

    /** 有效性过滤：null 全部，0 失效，1 正常 */
    private Integer isValid;

    /** 密藏过滤：null 排除密藏(默认不列出)；1 仅密藏；0 排除密藏 */
    private Integer isSecret;

    /** 分类 ID：null 全部；-1 未分类；其他 指定分类 */
    private Long categoryId;

    /** 公开页排序：default 置顶优先 + 最新；oldest 最早；title 标题 */
    private String sort;
}
