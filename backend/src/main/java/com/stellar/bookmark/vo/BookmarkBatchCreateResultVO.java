package com.stellar.bookmark.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 书签批量新增结果：成功条数 + 逐行失败明细（无效 URL / 已收藏等）。
 */
@Data
public class BookmarkBatchCreateResultVO {

    /** 成功新增条数 */
    private int inserted;

    /** 失败明细（原始输入行 + 原因），好行照存、坏行跳过 */
    private List<FailedItem> failed = new ArrayList<>();

    @Data
    public static class FailedItem {
        /** 原始输入行 */
        private String line;
        /** 失败原因 */
        private String reason;
    }
}