package com.stellar.tts.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tts_track")
public class TtsTrack {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long playlistId;

    private String title;

    private Long fileId;

    private Integer sortOrder;

    private LocalDateTime createTime;

    @TableLogic
    @JsonIgnore
    private Integer deleted;
}
