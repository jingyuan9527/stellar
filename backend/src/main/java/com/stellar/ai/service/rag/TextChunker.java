package com.stellar.ai.service.rag;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 文档分块算法（纯函数，无状态）：按字符数切分并保留相邻块重叠。
 * 中文按字符切即可；知识库文档入库前调用（见 AiKnowledgeService）。
 */
public final class TextChunker {

    /** 默认块大小（字符） */
    public static final int CHUNK_SIZE = 500;
    /** 默认相邻块重叠（字符） */
    public static final int CHUNK_OVERLAP = 50;

    private TextChunker() {
    }

    public static List<String> chunk(String text) {
        return chunk(text, CHUNK_SIZE, CHUNK_OVERLAP);
    }

    public static List<String> chunk(String text, int size, int overlap) {
        List<String> result = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return result;
        }
        String normalized = text.replaceAll("\r\n", "\n");
        int len = normalized.length();
        int step = Math.max(1, size - overlap);
        for (int i = 0; i < len; i += step) {
            int end = Math.min(i + size, len);
            String piece = normalized.substring(i, end).strip();
            if (!piece.isEmpty()) {
                result.add(piece);
            }
            if (end == len) {
                break;
            }
        }
        return result;
    }
}
