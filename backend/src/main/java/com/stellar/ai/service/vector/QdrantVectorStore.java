package com.stellar.ai.service.vector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.stellar.common.BusinessException;
import com.stellar.infra.SharedHttpClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Qdrant REST 实现（默认 6333 端口）：不引 SDK，走全站统一出站 {@link SharedHttpClient}。
 * <p>点 ID 用 pointKey 的确定性 UUID（nameUUIDFromBytes），删除/更新无需本地映射表；
 * 业务键同时冗余存 payload.point_key 供检索结果还原归属。
 * collection 建后维度固定，由网关按向量维度命名隔离（多 embedding 模型维度不同的防御）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QdrantVectorStore implements ExternalVectorStore {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    /** 与 sys_setting rag_vector_provider 取值一致（参见 {@link QdrantConnectionHolder}）。 */
    public static final String PROVIDER_ID = "qdrant";

    private final ObjectMapper objectMapper;
    private final QdrantConnectionHolder connection;

    // ===== ExternalVectorStore =====

    @Override
    public String providerId() {
        return PROVIDER_ID;
    }

    @Override
    public boolean enabled() {
        return connection.externalEnabled();
    }

    @Override
    public boolean ping() {
        // /readyz 返回纯文本 "all shards are ready"（非 JSON），单独发请求只看状态码
        QdrantConfig cfg = connection.requireConfig();
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(cfg.baseUrl() + "/readyz"))
                    .timeout(TIMEOUT)
                    .GET();
            if (cfg.apiKey() != null && !cfg.apiKey().isBlank()) {
                builder.header("api-key", cfg.apiKey());
            }
            HttpResponse<String> resp = SharedHttpClient.CLIENT
                    .send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return resp.statusCode() == 200;
        } catch (Exception e) {
            log.warn("[Qdrant] 连通探测失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public void upsertBatch(String collection, List<VectorPoint> points) {
        if (points == null || points.isEmpty()) {
            return;
        }
        ensureCollection(collection, points.get(0).vector().length);
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode arr = body.putArray("points");
        for (VectorPoint p : points) {
            ObjectNode pt = arr.addObject();
            pt.put("id", pointUuid(p.pointKey()).toString());
            ArrayNode vec = pt.putArray("vector");
            for (float v : p.vector()) {
                vec.add(v);
            }
            ObjectNode payload = pt.putObject("payload");
            payload.put("point_key", p.pointKey());
            for (Map.Entry<String, Object> e : p.payload().entrySet()) {
                payload.putPOJO(e.getKey(), e.getValue());
            }
        }
        request("PUT", "/collections/" + collection + "/points?wait=true", body);
    }

    @Override
    public void deleteByFilter(String collection, Map<String, Object> mustMatch) {
        ObjectNode body = objectMapper.createObjectNode();
        body.set("filter", filterNode(mustMatch));
        request("POST", "/collections/" + collection + "/points/delete?wait=true", body);
    }

    @Override
    public List<ScoredVectorPoint> search(String collection, float[] query, int topK,
                                          Map<String, Object> mustMatch) {
        if (!collectionExists(collection)) {
            return List.of();
        }
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode qvec = body.putArray("query");
        for (float v : query) {
            qvec.add(v);
        }
        body.put("limit", topK);
        body.put("with_payload", true);
        body.set("filter", filterNode(mustMatch));
        JsonNode resp = request("POST", "/collections/" + collection + "/points/query", body);
        JsonNode points = resp == null ? null : resp.path("result").path("points");
        if (points == null || !points.isArray()) {
            return List.of();
        }
        List<ScoredVectorPoint> result = new ArrayList<>(points.size());
        for (JsonNode p : points) {
            Map<String, Object> payload = objectMapper.convertValue(p.path("payload"), Map.class);
            String key = p.path("payload").path("point_key").asText(null);
            if (key != null) {
                result.add(new ScoredVectorPoint(key, p.path("score").asDouble(), payload));
            }
        }
        return result;
    }

    @Override
    public List<String> listCollections() {
        JsonNode resp = request("GET", "/collections", null);
        JsonNode cols = resp == null ? null : resp.path("result").path("collections");
        List<String> names = new ArrayList<>();
        if (cols != null && cols.isArray()) {
            for (JsonNode c : cols) {
                names.add(c.path("name").asText());
            }
        }
        return names;
    }

    // ===== 内部 =====

    /** 集合不存在则创建（COSINE 度量）；已创建集合名缓存在连接持有者，避免每次写前查 exists。 */
    private void ensureCollection(String collection, int dim) {
        if (connection.collectionKnown(collection)) {
            return;
        }
        if (!collectionExists(collection)) {
            ObjectNode vectors = objectMapper.createObjectNode();
            vectors.put("size", dim);
            vectors.put("distance", "Cosine");
            ObjectNode body = objectMapper.createObjectNode();
            body.set("vectors", vectors);
            request("PUT", "/collections/" + collection + "?timeout=30", body);
            log.info("[Qdrant] 创建集合 {} dim={}", collection, dim);
        }
        connection.markCollection(collection);
        ensurePayloadIndex(collection, "source_type");
        ensurePayloadIndex(collection, "source_key");
    }

    /** payload 过滤字段建索引（等值过滤加速）；重复创建等失败仅 debug，不阻断写入。 */
    private void ensurePayloadIndex(String collection, String field) {
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("field_name", field);
            body.putObject("field_schema").put("type", "keyword");
            request("PUT", "/collections/" + collection + "/index/" + field, body);
        } catch (Exception e) {
            log.debug("[Qdrant] payload 索引创建跳过 field={}: {}", field, e.getMessage());
        }
    }

    @Override
    public boolean collectionExists(String name) {
        try {
            JsonNode resp = request("GET", "/collections/" + name + "/exists", null);
            return resp != null && resp.path("result").path("exists").asBoolean(false);
        } catch (Exception e) {
            log.warn("[Qdrant] 检查集合存在性失败 {}: {}", name, e.getMessage());
            return false;
        }
    }

    private ObjectNode filterNode(Map<String, Object> mustMatch) {
        ObjectNode filter = objectMapper.createObjectNode();
        ArrayNode must = filter.putArray("must");
        for (Map.Entry<String, Object> e : mustMatch.entrySet()) {
            ObjectNode cond = must.addObject();
            cond.put("key", e.getKey());
            ObjectNode match = cond.putObject("match");
            Object value = e.getValue();
            if (value instanceof Integer i) {
                match.put("value", i);
            } else if (value instanceof Long l) {
                match.put("value", l);
            } else {
                match.put("value", String.valueOf(value));
            }
        }
        return filter;
    }

    /** 业务键 → 确定性 UUID（v3），跨实例/重启稳定，删除与覆盖写无需本地映射。 */
    private UUID pointUuid(String pointKey) {
        return UUID.nameUUIDFromBytes(pointKey.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 发请求并解析 JSON 响应体；非 2xx 抛 BusinessException（响应片段截断 500 字符供排障）。
     */
    private ObjectNode request(String method, String path, Object body) {
        QdrantConfig cfg = connection.requireConfig();
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(cfg.baseUrl() + path))
                    .timeout(TIMEOUT);
            if (cfg.apiKey() != null && !cfg.apiKey().isBlank()) {
                builder.header("api-key", cfg.apiKey());
            }
            if (body != null) {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(
                                objectMapper.writeValueAsString(body), StandardCharsets.UTF_8));
            } else {
                builder.GET();
            }
            HttpResponse<String> resp = SharedHttpClient.CLIENT
                    .send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                String frag = resp.body() == null ? ""
                        : resp.body().substring(0, Math.min(resp.body().length(), 500));
                throw new BusinessException("Qdrant " + method + " " + path + " 失败: HTTP "
                        + resp.statusCode() + " " + frag);
            }
            return resp.body() == null || resp.body().isBlank()
                    ? null : (ObjectNode) objectMapper.readTree(resp.body());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("[Qdrant] 请求失败 {} {}: {}", method, path, e.getMessage(), e);
            throw new BusinessException("Qdrant 请求失败: " + e.getMessage());
        }
    }
}
