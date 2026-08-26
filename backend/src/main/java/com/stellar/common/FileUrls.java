package com.stellar.common;

/**
 * 站内文件 URL 工具：/file/{id} 形式的相对地址与文件 ID 互转。
 */
public final class FileUrls {

    private static final String PREFIX = "/file/";

    private FileUrls() {
    }

    /** 从 /file/{id} 提取文件 ID，非该格式返回 null */
    public static Long extractFileId(String url) {
        if (url == null || !url.startsWith(PREFIX)) {
            return null;
        }
        try {
            return Long.parseLong(url.substring(PREFIX.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
