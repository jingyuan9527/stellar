package com.stellar.weekly.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("weekly_record")
public class WeeklyRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 工作速记内容 */
    private String content;

    /** 工作归属日期（默认提交当天） */
    private LocalDate recordDate;

    @TableLogic
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
