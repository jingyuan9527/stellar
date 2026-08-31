package com.stellar.bookmark.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 分类方案：AI 产出的结构化动作清单，前端差异树展示，用户确认后走 {@code apply} 执行。
 * <p>状态机：suggest 产出时每动作标记 ok/invalid（invalid 前端红标展示、apply 跳过不执行），
 * apply 会对 DB 现状重新校验并覆盖状态。
 */
@Data
public class BookmarkClassifyPlanVO {

    /** 动作列表（已按依赖序归一：create 先于其指派书签，无跨动作引用） */
    private List<PlanAction> actions = new ArrayList<>();

    /** 方案内计划移动的书签总数（create/assign 去重），供前端汇总展示 */
    private int bookmarkCount;

    @Data
    public static class PlanAction {

        /** create 新建分类并指派书签 / assign 归入已有分类 / rename 重命名 / merge 合并 / delete 删除 */
        private String type;

        /** 新建或重命名后的分类名（create/rename 用） */
        private String name;

        /** 目标分类 id：assign 与 merge 目标、rename 与 delete 的操作对象 */
        private Long categoryId;

        /** merge 的源分类 id 列表（其下书签并入目标后源分类删除） */
        private List<Long> fromCategoryIds = new ArrayList<>();

        /** 受影响书签 id（create/assign） */
        private List<Long> bookmarkIds = new ArrayList<>();

        /** 校验结果：ok 待执行 / invalid 无效将被忽略 */
        private String status = "ok";

        /** invalid 原因 */
        private String reason;

        /** create 撞已有分类名时复用的既有分类 id（非空=复用，不再新建） */
        private Long resolvedCategoryId;

        /** 复用/新建后的实际分类名（展示用） */
        private String resolvedName;
    }
}