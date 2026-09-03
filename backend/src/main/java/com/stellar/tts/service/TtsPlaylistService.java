package com.stellar.tts.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.common.BusinessException;
import com.stellar.system.entity.SysFile;
import com.stellar.system.service.FileService;
import com.stellar.tts.dto.TtsBatchSynthesizeDTO;
import com.stellar.tts.entity.TtsPlaylist;
import com.stellar.tts.entity.TtsTrack;
import com.stellar.tts.mapper.TtsPlaylistMapper;
import com.stellar.tts.mapper.TtsTrackMapper;
import com.stellar.tts.vo.TtsPlaylistDetailVO;
import com.stellar.tts.vo.TtsPlaylistDetailVO.TtsTrackVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TtsPlaylistService {

    private final TtsPlaylistMapper playlistMapper;
    private final TtsTrackMapper trackMapper;
    private final TtsService ttsService;
    private final FileService fileService;

    /**
     * 批量合成：逐段调 Edge TTS，每段归档 sys_file(source=tts-audio) + 写 tts_track，整体归入一个播放列表。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long batchSynthesize(TtsBatchSynthesizeDTO dto) {
        Long uid = StpUtil.getLoginIdAsLong();
        List<String> texts = dto.getTexts().stream()
                .map(String::trim).filter(t -> !t.isEmpty()).collect(Collectors.toList());
        if (texts.isEmpty()) {
            throw new BusinessException("请至少输入一段文本");
        }
        if (texts.size() > 50) {
            throw new BusinessException("单次最多合成 50 段");
        }
        String voice = StringUtils.hasText(dto.getVoice()) ? dto.getVoice() : "zh-CN-XiaoxiaoNeural";
        Double rate = dto.getRate() == null ? 1.0 : dto.getRate();
        Double pitch = dto.getPitch() == null ? 1.0 : dto.getPitch();
        Double volume = dto.getVolume() == null ? 1.0 : dto.getVolume();

        TtsPlaylist playlist = new TtsPlaylist();
        playlist.setTitle(StringUtils.hasText(dto.getTitle()) ? dto.getTitle() : "我的播放列表");
        playlist.setUserId(uid);
        playlist.setCreateTime(LocalDateTime.now());
        playlistMapper.insert(playlist);

        int order = 0;
        for (String text : texts) {
            byte[] audio = ttsService.synthesize(text, voice, rate, pitch, volume);
            SysFile f = new SysFile();
            f.setOriginalName((text.length() > 20 ? text.substring(0, 20) : text) + ".mp3");
            f.setExt("mp3");
            f.setContentType("audio/mpeg");
            f.setSize((long) audio.length);
            f.setData(audio);
            f.setSource("tts-audio");
            f.setCreateTime(LocalDateTime.now());
            fileService.create(f);

            TtsTrack track = new TtsTrack();
            track.setPlaylistId(playlist.getId());
            track.setTitle(text);
            track.setFileId(f.getId());
            track.setSortOrder(order++);
            track.setCreateTime(LocalDateTime.now());
            trackMapper.insert(track);
        }
        log.info("[TTS播放列表] 批量合成完成 playlistId={} 段数={}", playlist.getId(), texts.size());
        return playlist.getId();
    }

    public Page<TtsPlaylist> pagePlaylists(int pageNum, int pageSize) {
        Long uid = StpUtil.getLoginIdAsLong();
        Page<TtsPlaylist> p = new Page<>(pageNum, pageSize);
        playlistMapper.selectPage(p, new LambdaQueryWrapper<TtsPlaylist>()
                .eq(TtsPlaylist::getUserId, uid).orderByDesc(TtsPlaylist::getCreateTime));
        return p;
    }

    public TtsPlaylistDetailVO getPlaylistDetail(Long id) {
        Long uid = StpUtil.getLoginIdAsLong();
        TtsPlaylist playlist = playlistMapper.selectById(id);
        if (playlist == null || !playlist.getUserId().equals(uid)) {
            throw new BusinessException("播放列表不存在");
        }
        List<TtsTrack> tracks = trackMapper.selectList(new LambdaQueryWrapper<TtsTrack>()
                .eq(TtsTrack::getPlaylistId, id).orderByAsc(TtsTrack::getSortOrder));
        TtsPlaylistDetailVO vo = new TtsPlaylistDetailVO();
        vo.setId(playlist.getId());
        vo.setTitle(playlist.getTitle());
        vo.setUserId(playlist.getUserId());
        vo.setCreateTime(playlist.getCreateTime());
        vo.setTracks(tracks.stream().map(t -> {
            TtsTrackVO tv = new TtsTrackVO();
            tv.setId(t.getId());
            tv.setTitle(t.getTitle());
            tv.setFileId(t.getFileId());
            tv.setSortOrder(t.getSortOrder());
            tv.setAudioUrl("/tts/playlist/track/" + t.getId() + "/audio");
            return tv;
        }).collect(Collectors.toList()));
        return vo;
    }

    public void deletePlaylist(Long id) {
        Long uid = StpUtil.getLoginIdAsLong();
        TtsPlaylist playlist = playlistMapper.selectById(id);
        if (playlist == null || !playlist.getUserId().equals(uid)) {
            throw new BusinessException("播放列表不存在");
        }
        playlistMapper.deleteById(id);
        trackMapper.delete(new LambdaQueryWrapper<TtsTrack>().eq(TtsTrack::getPlaylistId, id));
    }

    public SysFile getTrackAudio(Long trackId) {
        TtsTrack track = trackMapper.selectById(trackId);
        if (track == null) {
            throw new BusinessException("音轨不存在");
        }
        TtsPlaylist playlist = playlistMapper.selectById(track.getPlaylistId());
        if (playlist == null || !playlist.getUserId().equals(StpUtil.getLoginIdAsLong())) {
            throw new BusinessException("无权访问");
        }
        SysFile file = fileService.getFull(track.getFileId());
        if (file == null || file.getData() == null) {
            throw new BusinessException("音频文件不存在");
        }
        return file;
    }
}
