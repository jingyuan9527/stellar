package com.stellar.bookmark.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 分类方案执行结果。
 */
@Data
public class BookmarkClassifyApplyResultVO {

    /** 成功执行的动作数 */
    private int executed;

    /** 回显动作（status 已更新为 ok/invalid，invalid 带原因） */
    private List<BookmarkClassifyPlanVO.PlanAction> actions = new ArrayList<>();
}