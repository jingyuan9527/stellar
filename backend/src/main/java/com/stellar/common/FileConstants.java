package com.stellar.common;

import java.util.Map;
import java.util.Set;

/**
 * 文件相关常量：扩展名白名单、图片/音频分组、扩展名→MIME 映射，上传校验与列表过滤共用。
 */
public final class FileConstants {

    public static final long GENERATED_IMAGE_MAX_BYTES = 20L * 1024 * 1024;

    public static final long GENERATED_VIDEO_MAX_BYTES = 200L * 1024 * 1024;

    /** 图片扩展名白名单 */
    public static final Set<String> IMAGE_EXT = Set.of(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "ico");

    /** 音频扩展名白名单 */
    public static final Set<String> AUDIO_EXT = Set.of(
            "mp3", "wav", "m4a", "aac", "ogg");

    /** 上传允许的扩展名全集（图片 + 音频） */
    public static final Set<String> ALLOWED_EXT = Set.of(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "ico",
            "mp3", "wav", "m4a", "aac", "ogg");

    /** 扩展名→MIME 映射：响应头只允许本表取值，杜绝客户端声明的 text/html 等危险类型回显 */
    public static final Map<String, String> CONTENT_TYPE_BY_EXT = Map.ofEntries(
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("png", "image/png"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("bmp", "image/bmp"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("mp3", "audio/mpeg"),
            Map.entry("wav", "audio/wav"),
            Map.entry("m4a", "audio/mp4"),
            Map.entry("aac", "audio/aac"),
            Map.entry("ogg", "audio/ogg"));

    private FileConstants() {
    }
}
