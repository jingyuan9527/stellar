package com.stellar.game.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ConchFavoriteVO {

    private Long id;

    private Long answerId;

    private String answerText;

    private String audioUrl;

    private String remark;

    private LocalDateTime createTime;
}
