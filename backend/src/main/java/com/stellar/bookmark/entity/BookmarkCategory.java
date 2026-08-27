package com.stellar.bookmark.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 书签自定义分类（默认虚拟分组：全部/公开/私有/失效/未分类 不入表）。
 */
@Data
@TableName("bookmark_category")
public class BookmarkCategory {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分类名 */
    private String name;

    /** 排序权重（越小越靠前，拖拽排序） */
    private Integer sortOrder;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}