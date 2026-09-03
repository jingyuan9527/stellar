package com.stellar.game.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("conch_share")
public class ConchShare {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分享令牌（唯一） */
    private String token;

    private Long answerId;

    private LocalDateTime expireAt;

    private Integer views;

    private Integer maxViews;

    private Long createdBy;

    private LocalDateTime createTime;
}
