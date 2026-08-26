package com.stellar.ai.service.vector;

import java.util.Map;

/**
 * 外部向量库写入单元：pointKey 全局唯一（如 "kb:12"/"note:3"），由网关派生为确定性 UUID 作 Qdrant 点 ID。
 *
 * @param pointKey 业务主键（源类型:业务ID）
 * @param vector   稠密向量
 * @param payload  标量负载（text/source_type/source_key 等，检索结果回传）
 */
public record VectorPoint(String pointKey, float[] vector, Map<String, Object> payload) {
}
