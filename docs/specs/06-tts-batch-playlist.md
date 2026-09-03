# 06 TTS：批量合成 + 播放列表（个人播客雏形）

> 状态：草稿 / 2026-09-03 / 关联：`tts/service/TtsService.java:83`(synthesize)、`sys_file`、`frontend/api/tts.ts`
> 方向：深化已有模块

## 背景
用户要 TTS 批量合成 + 播放列表（个人播客雏形），复用现有 TTS。当前 `TtsService.synthesize` 已支持多 voice/rate/pitch/volume 单次合成，产物存 `sys_file`，但无批量、无归档回看、无顺序播放。

## 决策（方向级，待细化）
- 批量：前端多段文本 → 后端逐段 `TtsService.synthesize` → 各自归档 `sys_file`(source=tts-audio) + 记录 `tts_track`(title/order/file_id/playlist_id)。
- 播放列表：`tts_playlist` 表 + 顺序播放 VO；前端 audio 列表 + 进度 + 上一/下一/连续播放。
- 批量合成走 `aiTaskExecutor` 异步（参考图片生成异步范式），避免阻塞 HTTP 线程。
- 复用：TtsService 现有合成能力、sys_file 归档、前端 audio 组件。

## 影响
- 新增 `tts_playlist` / `tts_track` 表 + 批量接口 + 前端播放列表。
- ⚠️ 音频 BYTEA 入堆问题（架构债 P16）：大音频会放大 DB 体积与堆压力，规模化前建议先做对象存储化（见 `BACKEND_15_DIRECTIONS.md` P16）。

## 开放问题（待澄清）
- 批量是否异步 + 进度回传？
- 播放列表是否公开分享？
- 与现有 TTS 页面如何整合（新增 Tab 还是独立页）？
