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
import java.util.List;
import java.util.Map;

/**
 * Upstash Vector Serverless REST 实现（不走官方 SDK，用全站统一出站 {@link SharedHttpClient}）。
 * <p>与 Qdrant 的集合模型不同：Upstash 一个索引 = 一张固定维度的表（索引在控制台创建，
 * 维度/相似度函数建后固定），REST 无建索引接口。因此：
 * <ul>
 *   <li>collection 名（{@code stellar_kb_1024}）只解析维度后缀与控制台索引维度比对，
 *       维度不匹配视为"集合未就绪"→ 网关回退内存余弦；不同维度需控制台另建索引并在配置页切换。</li>
 *   <li>写入/检索全走默认 namespace，payload 作为 metadata，点 ID 直接用 pointKey（Upstash 天然字符串 ID）。</li>
 *   <li>删除：point_key 单点删除用 ids（精确 O(1)），其余按 metadata 过滤表达式（文档注明 O(N) 全扫，个人规模可接受）。</li>
 * </ul>
 * 索引必须创建为 DENSE + COSINE（HYBRID/SPARSE 与其它相似度函数会判定未就绪，避免分数语义错乱）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UpstashVectorStore implements ExternalVectorStore {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    /** 与 sys_setting rag_vector_provider 取值一致（参见 {@link UpstashConnectionHolder}）。 */
    public static final String PROVIDER_ID = "upstash";

    /** 单索引下的伪集合名：让网关 ownCollections() 前缀过滤保留它，删除/检索统一作用到唯一索引。 */
    private static final String OWN_COLLECTION = "stellar_upstash";

    private final ObjectMapper objectMapper;
    private final UpstashConnectionHolder connection;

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
        // GET /info 与启用无关，只验证连通性；顺带缓存索引信息
        try {
            return info() != null;
        } catch (Exception e) {
            log.warn("[Upstash] 连通探测失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public void upsertBatch(String collection, List<VectorPoint> points) {
        if (points == null || points.isEmpty()) {
            return;
        }
        ensureReady(collection, points.get(0).vector().length);
        ArrayNode arr = objectMapper.createArrayNode();
        for (VectorPoint p : points) {
            ObjectNode item = arr.addObject();
            item.put("id", p.pointKey());
            ArrayNode vec = item.putArray("vector");
            for (float v : p.vector()) {
                vec.add(v);
            }
            item.set("metadata", objectMapper.valueToTree(p.payload()));
        }
        request("POST", "/upsert", arr);
        log.info("[Upstash] 写入完成 points={} dim={}", points.size(), points.get(0).vector().length);
    }

    @Override
    public void deleteByFilter(String collection, Map<String, Object> mustMatch) {
        ObjectNode body = objectMapper.createObjectNode();
        if (mustMatch.size() == 1 && mustMatch.containsKey(RagVectorGateway.FIELD_POINT_KEY)) {
            // 单点删除：点 ID 即 pointKey，走 ids 精确删除（避免文档标注的 O(N) filter 全扫）
            body.putArray("ids").add(String.valueOf(mustMatch.get(RagVectorGateway.FIELD_POINT_KEY)));
        } else {
            body.put("filter", filterExpression(mustMatch));
        }
        request("DELETE", "/delete", body);
    }

    @Override
    public List<ScoredVectorPoint> search(String collection, float[] query, int topK,
                                          Map<String, Object> mustMatch) {
        if (!collectionExists(collection)) {
            return List.of();
        }
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode vec = body.putArray("vector");
        for (float v : query) {
            vec.add(v);
        }
        body.put("topK", topK);
        body.put("includeMetadata", true);
        String filter = filterExpression(mustMatch);
        if (!filter.isBlank()) {
            body.put("filter", filter);
        }
        JsonNode resp = request("POST", "/query", body);
        JsonNode result = resp == null ? null : resp.path("result");
        if (result == null || !result.isArray()) {
            return List.of();
        }
        List<ScoredVectorPoint> hits = new ArrayList<>(result.size());
        for (JsonNode item : result) {
            String id = item.path("id").asText(null);
            if (id == null) {
                continue;
            }
            Map<String, Object> metadata = objectMapper.convertValue(item.path("metadata"), Map.class);
            hits.add(new ScoredVectorPoint(id, item.path("score").asDouble(), metadata));
        }
        return hits;
    }

    @Override
    public List<String> listCollections() {
        // 单索引模型：无集合枚举概念，返回伪集合名让网关前缀过滤与删除编排保持单次调用
        return List.of(OWN_COLLECTION);
    }

    @Override
    public boolean collectionExists(String name) {
        Integer dim = dimOf(name);
        if (dim == null) {
            return false;
        }
        UpstashConnectionHolder.IndexInfo info = indexInfo();
        // 维度匹配 + DENSE + COSINE 才算就绪：分数语义与系统 cosine 口径一致，其它形态一律回退内存
        return info != null && info.dimension() == dim
                && "DENSE".equalsIgnoreCase(info.indexType())
                && "COSINE".equalsIgnoreCase(info.similarityFunction());
    }

    // ===== 内部 =====

    /** 写入前校验：索引就绪（维度匹配 + DENSE + COSINE），否则抛异常由网关静默吞掉（rebuild 兜底）。 */
    private void ensureReady(String collection, int dim) {
        if (!collectionExists(collection)) {
            throw new BusinessException("Upstash 索引未就绪：需 DENSE+COSINE 且维度为 "
                    + dim + "（控制台创建索引，维度不匹配会自动回退内存余弦）");
        }
    }

    /** 取索引信息（30s 缓存）；探测失败返回 null（读取路径按未就绪处理）。 */
    private UpstashConnectionHolder.IndexInfo indexInfo() {
        UpstashConnectionHolder.IndexInfo cached = connection.currentIndexInfo();
        if (cached != null) {
            return cached;
        }
        try {
            JsonNode result = info().path("result");
            UpstashConnectionHolder.IndexInfo parsed = new UpstashConnectionHolder.IndexInfo(
                    result.path("dimension").asInt(-1),
                    result.path("similarityFunction").asText(""),
                    result.path("indexType").asText(""));
            // 仅缓存"符合写入语义"的索引形态，避免重复探测
            if (parsed.dimension() > 0) {
                connection.cacheIndexInfo(parsed);
            }
            return parsed;
        } catch (BusinessException e) {
            log.warn("[Upstash] 索引信息探测失败: {}", e.getMessage());
            return null;
        }
    }

    /** GET /info（鉴权失败/不可达抛异常，由调用方决定降级语义）。 */
    private JsonNode info() {
        return request("GET", "/info", null);
    }

    /** 从集合名解析维度后缀：stellar_kb_1024 → 1024；解析失败返回 null。 */
    private static Integer dimOf(String collection) {
        int idx = collection.lastIndexOf('_');
        if (idx < 0 || idx == collection.length() - 1) {
            return null;
        }
        try {
            return Integer.parseInt(collection.substring(idx + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * metadata 等值过滤表达式（Upstash filter DSL）：{@code source_type = "kb" AND source_key = 12}。
     * 值类型决定字面量形态：字符串加双引号转义、数字/布尔裸写。
     */
    static String filterExpression(Map<String, Object> mustMatch) {
        StringBuilder expr = new StringBuilder();
        for (Map.Entry<String, Object> e : mustMatch.entrySet()) {
            if (expr.length() > 0) {
                expr.append(" AND ");
            }
            expr.append(e.getKey()).append(" = ").append(literal(e.getValue()));
        }
        return expr.toString();
    }

    private static String literal(Object value) {
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        String s = String.valueOf(value);
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /**
     * 发请求并解析 JSON 响应体；非 2xx 抛 BusinessException（响应片段截断 500 字符供排障）。
     * 认证：Upstash 用基础 URL + Bearer token，两样都在配置里。
     */
    private ObjectNode request(String method, String path, Object body) {
        UpstashConfig cfg = connection.requireConfig();
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(cfg.baseUrl() + path))
                    .timeout(TIMEOUT);
            if (cfg.token() != null && !cfg.token().isBlank()) {
                builder.header("Authorization", "Bearer " + cfg.token());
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
                throw new BusinessException("Upstash " + method + " " + path + " 失败: HTTP "
                        + resp.statusCode() + " " + frag);
            }
            return resp.body() == null || resp.body().isBlank()
                    ? null : (ObjectNode) objectMapper.readTree(resp.body());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("[Upstash] 请求失败 {} {}: {}", method, path, e.getMessage(), e);
            throw new BusinessException("Upstash 请求失败: " + e.getMessage());
        }
    }
}