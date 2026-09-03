package com.stellar.tts.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class TtsBatchSynthesizeDTO {

    /** 播放列表标题（可空，默认"我的播放列表"） */
    private String title;

    /** 多段文本（按段逐条合成） */
    @NotEmpty(message = "请至少输入一段文本")
    private List<String> texts;

    /** Edge 音色 */
    private String voice;

    private Double rate;

    private Double pitch;

    private Double volume;
}
