package com.stellar.inbox.dto;

import lombok.Data;

/**
 * 收集箱分页查询参数。
 */
@Data
public class InboxQueryDTO {

    /** 页码（从 1 起） */
    private Integer pageNum = 1;

    /** 每页条数 */
    private Integer pageSize = 10;

    /** 状态过滤：null 全部，0/1 整理中，2 待审核，3 失败，4 已推送 */
    private Integer status;

    /** 关键字（匹配原始内容 / 标题 / 整理正文 / 标签） */
    private String keyword;
}
