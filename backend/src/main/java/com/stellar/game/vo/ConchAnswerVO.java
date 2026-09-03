package com.stellar.game.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 神奇海螺预设回答展示对象
 */
@Data
public class ConchAnswerVO {

    private Long id;

    private String answerText;

    private String matchDescription;

    private Long fileId;

    private Integer enabled;

    private Integer sortOrder;

    /** 命中次数（ask 命中该预设时 +1） */
    private Long hits;

    private LocalDateTime createTime;
}
