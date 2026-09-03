package com.stellar.tts.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.enums.OperationType;
import com.stellar.system.entity.SysFile;
import com.stellar.tts.dto.TtsBatchSynthesizeDTO;
import com.stellar.tts.entity.TtsPlaylist;
import com.stellar.tts.service.TtsPlaylistService;
import com.stellar.tts.vo.TtsPlaylistDetailVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/tts/playlist")
@RequiredArgsConstructor
public class TtsPlaylistController {

    private final TtsPlaylistService playlistService;

    /**
     * 批量合成：多段文本 → 逐段 TTS → 归档 + 建播放列表。
     */
    @PostMapping("/batch")
    @Log(title = "TTS播放列表", type = OperationType.INSERT)
    public Result<Long> batch(@Valid @RequestBody TtsBatchSynthesizeDTO dto) {
        return Result.success(playlistService.batchSynthesize(dto));
    }

    /**
     * 我的播放列表分页。
     */
    @GetMapping("/page")
    @Log(title = "TTS播放列表", type = OperationType.QUERY)
    public Result<Page<TtsPlaylist>> page(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        return Result.success(playlistService.pagePlaylists(pageNum, pageSize));
    }

    /**
     * 播放列表详情（含有序音轨）。
     */
    @GetMapping("/{id}")
    @Log(title = "TTS播放列表", type = OperationType.QUERY)
    public Result<TtsPlaylistDetailVO> detail(@PathVariable Long id) {
        return Result.success(playlistService.getPlaylistDetail(id));
    }

    /**
     * 删除播放列表（含其音轨）。
     */
    @DeleteMapping("/{id}")
    @Log(title = "TTS播放列表", type = OperationType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        playlistService.deletePlaylist(id);
        return Result.success();
    }

    /**
     * 音轨音频（登录用户专属通道，校验归属）。
     */
    @GetMapping("/track/{id}/audio")
    public ResponseEntity<byte[]> trackAudio(@PathVariable Long id) {
        SysFile file = playlistService.getTrackAudio(id);
        String contentType = file.getContentType() != null ? file.getContentType() : "audio/mpeg";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=track_" + id + "." + file.getExt())
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(file.getData().length))
                .body(file.getData());
    }
}
