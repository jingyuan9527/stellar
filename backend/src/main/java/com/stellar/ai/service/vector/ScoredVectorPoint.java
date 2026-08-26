package com.stellar.ai.service.vector;

import java.util.Map;

/**
 * 外部向量库检索单元。
 */
public record ScoredVectorPoint(String pointKey, double score, Map<String, Object> payload) {
}
