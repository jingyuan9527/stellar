package com.stellar.tts.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tts_playlist")
public class TtsPlaylist {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private Long userId;

    private LocalDateTime createTime;

    @TableLogic
    @JsonIgnore
    private Integer deleted;
}
