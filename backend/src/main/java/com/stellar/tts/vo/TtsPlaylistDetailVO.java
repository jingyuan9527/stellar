package com.stellar.tts.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class TtsPlaylistDetailVO {

    private Long id;

    private String title;

    private Long userId;

    private LocalDateTime createTime;

    private List<TtsTrackVO> tracks;

    @Data
    public static class TtsTrackVO {

        private Long id;

        private String title;

        private Long fileId;

        private Integer sortOrder;

        /** 播放音频地址（登录用户专属通道） */
        private String audioUrl;
    }
}
