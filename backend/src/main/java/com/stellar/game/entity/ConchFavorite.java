package com.stellar.game.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("conch_favorite")
public class ConchFavorite {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long answerId;

    private String remark;

    private LocalDateTime createTime;

    @TableLogic
    @JsonIgnore
    private Integer deleted;
}
