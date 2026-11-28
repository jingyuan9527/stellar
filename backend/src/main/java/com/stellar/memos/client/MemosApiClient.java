package com.stellar.memos.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.common.BusinessException;
import com.stellar.infra.SharedHttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Memos API 客户端：Connect unary JSON（优先）+ REST 兜底双通道访问 memo.booksy.cf。
 * <p>参考 memos-back 目录下 restore 脚本已实战验证的通道：
 * Connect（POST {base}/memos.api.[v1.]MemoService/Xxx，Content-Type: application/json +
 * Connect-Protocol-Version: 1）为主，REST（{base}/api/[v1/]memos）兜底。
 * <p>版本适配（26.x 起 Memos 去掉 API v1 版本标记，v1 路径返回 410）：统一走
 * {@link #connectPost}/{@link #restSend}，新版无版本前缀优先、404 回退旧版 v1 前缀
 * （旧版 Memos 对新路径返回 404，新版对 v1 返回 410，可精确分流）。
 * <p>仅封装模块内需要的操作：全量分页拉取（ListMemos）、更新 content（UpdateMemo，
 * 标签写回 = 在 content 末尾追加 #标签）、创建笔记（CreateMemo，收集箱审核推送）。
 */
@Slf4j
@Component
public class MemosApiClient {

    /** 分页大小：一次拉取条数（远端默认上限 100） */
    private static final int PAGE_SIZE = 100;

    /** Connect 服务路径前缀：新版无版本标记 / 旧版 v1 */
    private static final String CONNECT_PREFIX = "/memos.api.MemoService/";
    private static final String CONNECT_PREFIX_V1 = "/memos.api.v1.MemoService/";

    /** REST 备忘根路径：新版无版本标记 / 旧版 v1 */
    private static final String REST_MEMOS = "/api/memos";
    private static final String REST_MEMOS_V1 = "/api/v1/memos";

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public MemosApiClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = SharedHttpClient.CLIENT;
    }

    /** 可从外部注入（测试用）。 */
    public MemosApiClient(ObjectMapper objectMapper, HttpClient httpClient) {
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    /** 远端某条笔记的最小信息（拉取后 upsert 本地用）。 */
    public record MemosRemoteMemo(String uid, String content,
                                  LocalDateTime createTime, LocalDateTime updateTime,
                                  List<String> tags) {
    }

    /**
     * 从 webhook payload 的 memo 对象解析远端笔记（与列表解析同构字段）。
     * 缺 uid 时返回 null，由调用方跳过。
     */
    public MemosRemoteMemo parseMemo(JsonNode memo) {
        if (memo == null || memo.isNull()) {
            return null;
        }
        String uid = resolveUid(memo);
        if (uid.isBlank()) {
            return null;
        }
        return new MemosRemoteMemo(uid,
                memo.path("content").asText(""),
                parseTime(memo.path("createTime").asText(null)),
                parseTime(memo.path("updateTime").asText(null)),
                parseTags(memo));
    }

    /**
     * 全量分页拉取远端活跃笔记（ListMemos 默认只回 ACTIVE）。
     */
    public List<MemosRemoteMemo> listAllMemos(String baseUrl, String token) {
        List<MemosRemoteMemo> all = new ArrayList<>();
        String pageToken = "";
        do {
            JsonNode resp;
            try {
                resp = connectPost(baseUrl, token, "ListMemos",
                        connectBody("pageSize", String.valueOf(PAGE_SIZE), "pageToken", pageToken));
                log.debug("[备忘同步] ListMemos Connect 成功 pageToken={}", pageToken);
            } catch (Exception e) {
                log.warn("[备忘同步] ListMemos Connect 通道失败，改走 REST: {}", e.getMessage());
                resp = restList(baseUrl, token, pageToken);
            }
            JsonNode memos = resp.path("memos");
            if (memos.isArray()) {
                for (JsonNode m : memos) {
                    String uid = resolveUid(m);
                    if (uid.isBlank()) {
                        log.warn("[备忘同步] 远端 memos 缺少 uid/name，跳过 contentLen={}",
                                m.path("content").asText("").length());
                        continue;
                    }
                    all.add(new MemosRemoteMemo(
                            uid,
                            m.path("content").asText(""),
                            parseTime(m.path("createTime").asText(null)),
                            parseTime(m.path("updateTime").asText(null)),
                            parseTags(m)));
                    log.debug("[备忘同步] 远端 memos 解析 uid={} contentLen={} tags={}",
                            uid, m.path("content").asText("").length(), parseTags(m));
                }
            }
            pageToken = resp.path("nextPageToken").asText("");
            log.debug("[备忘同步] ListMemos 页码完成 count={} nextPageToken={}", memos.size(), pageToken);
        } while (!pageToken.isBlank());
        log.info("[备忘同步] 远端拉取完成 total={}", all.size());
        return all;
    }

    /**
     * 拉取远端单条笔记（冲突裁决"以远端为准"时取最新内容覆盖本地）。
     * <p>Connect GetMemo 优先，REST GET 兜底；两通道都失败抛异常由调用方统计。
     */
    public MemosRemoteMemo getMemo(String baseUrl, String token, String uid) {
        JsonNode memo;
        try {
            memo = connectPost(baseUrl, token, "GetMemo", "{\"name\":\"memos/" + uid + "\"}");
            log.debug("[备忘同步] GetMemo Connect 成功 uid={}", uid);
        } catch (Exception e) {
            log.warn("[备忘同步] GetMemo Connect 通道失败，改走 REST: {}", e.getMessage());
            memo = restGet(baseUrl, token, uid);
        }
        MemosRemoteMemo rm = parseMemo(memo);
        if (rm == null) {
            throw new BusinessException("Memos 返回的笔记缺少 uid: " + uid);
        }
        return rm;
    }

    /**
     * 创建远端笔记（收集箱审核推送用），返回新笔记的 uid。
     * <p>Connect CreateMemo 优先，REST POST 兜底；两通道都失败抛异常由调用方保持待审核状态。
     */
    public String createMemo(String baseUrl, String token, String content) {
        String body = "{\"content\":" + jsonString(content) + ",\"visibility\":\"PRIVATE\"}";
        JsonNode memo;
        try {
            memo = connectPost(baseUrl, token, "CreateMemo", body);
        } catch (Exception e) {
            log.warn("[收集箱] CreateMemo Connect 通道失败，改走 REST: {}", e.getMessage());
            memo = restCreate(baseUrl, token, body);
        }
        MemosRemoteMemo rm = parseMemo(memo);
        if (rm == null) {
            throw new BusinessException("Memos 创建返回缺少 uid，无法记录推送状态");
        }
        log.info("[收集箱] 创建远端笔记成功 uid={} contentLen={}", rm.uid(), content.length());
        return rm.uid();
    }

    /** REST POST 创建 memo 兜底（与 restList 同路径，grpc-gateway 绑定风格）。 */
    private JsonNode restCreate(String baseUrl, String token, String body) {
        HttpResponse<String> resp = restSend(baseUrl, token, "POST", "", body);
        if (resp.statusCode() != 200) {
            throw new BusinessException("Memos 创建失败: HTTP " + resp.statusCode()
                    + (resp.body() != null && !resp.body().isBlank()
                        ? " body=" + resp.body().substring(0, Math.min(200, resp.body().length())) : ""));
        }
        try {
            return objectMapper.readTree(resp.body());
        } catch (Exception e) {
            throw new BusinessException("Memos 创建响应解析失败: " + e.getMessage());
        }
    }

    /** 更新远端笔记 content（标签写回：content 末尾追加 #标签）。
     * <p>Connect UpdateMemo 优先，REST PATCH 兜底；两通道都失败抛异常由调用方统计失败数。
     */
    public void updateContent(String baseUrl, String token, String uid, String newContent) {
        String body = "{\"memo\":{\"name\":\"memos/" + uid + "\",\"content\":"
                + jsonString(newContent)
                + ",\"visibility\":\"PRIVATE\"},\"updateMask\":{\"paths\":[\"content\"]}}";
        try {
            connectPost(baseUrl, token, "UpdateMemo", body);
            return;
        } catch (Exception e) {
            log.warn("[备忘同步] UpdateMemo Connect 通道失败，改走 REST: {}", e.getMessage());
        }
        // REST 兜底：PATCH {REST根}/{uid}?updateMask.paths=content（兼容 grpc-gateway 两种绑定风格）
        BasicResult result = restPatch(baseUrl, token, uid, newContent);
        if (!result.ok()) {
            throw new BusinessException("Memos 更新失败: HTTP " + result.status()
                    + (result.body() != null && !result.body().isBlank()
                        ? " body=" + result.body().substring(0, Math.min(200, result.body().length())) : ""));
        }
    }

    /** Connect unary POST（JSON 协议），返回响应 JsonNode。新版无版本前缀优先，404 回退旧版 v1。 */
    private JsonNode connectPost(String baseUrl, String token, String method, String body) throws IOException, InterruptedException {
        HttpResponse<String> resp = connectSend(baseUrl + CONNECT_PREFIX + method, token, body);
        if (resp.statusCode() == 404) {
            // 旧版 Memos 无去版本化路径（新版对 v1 返回 410，不会进入此分支）
            resp = connectSend(baseUrl + CONNECT_PREFIX_V1 + method, token, body);
        }
        if (resp.statusCode() != 200) {
            throw new BusinessException("Memos Connect " + method + " 失败: HTTP " + resp.statusCode()
                    + (resp.body() != null && !resp.body().isBlank()
                        ? " body=" + resp.body().substring(0, Math.min(200, resp.body().length())) : ""));
        }
        return objectMapper.readTree(resp.body());
    }

    /** 发送单个 Connect unary POST。 */
    private HttpResponse<String> connectSend(String url, String token, String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMinutes(2))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + token)
                .header("Connect-Protocol-Version", "1")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * REST 请求（新版 /api/memos 优先，404 回退旧版 /api/v1/memos）。
     * <p>suffixAndQuery 为 REST 根之后的路径与查询串（如 ""、"/{uid}?updateMask.paths=content"）。
     */
    private HttpResponse<String> restSend(String baseUrl, String token, String method, String suffixAndQuery, String jsonBody) {
        try {
            HttpResponse<String> resp = restDoSend(baseUrl + REST_MEMOS + suffixAndQuery, token, method, jsonBody);
            if (resp.statusCode() == 404) {
                resp = restDoSend(baseUrl + REST_MEMOS_V1 + suffixAndQuery, token, method, jsonBody);
            }
            return resp;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("Memos 请求被中断");
        } catch (IOException e) {
            throw new BusinessException("Memos 请求失败: " + e.getMessage());
        }
    }

    /** 发送单个 REST 请求（jsonBody 为 null 表示无请求体，如 GET）。 */
    private HttpResponse<String> restDoSend(String url, String token, String method, String jsonBody)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMinutes(2))
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + token);
        if (jsonBody == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /** REST GET ListMemos 兜底。 */
    private JsonNode restList(String baseUrl, String token, String pageToken) {
        try {
            HttpResponse<String> resp = restSend(baseUrl, token, "GET",
                    "?pageSize=" + PAGE_SIZE + "&pageToken=" + encode(pageToken), null);
            if (resp.statusCode() != 200) {
                throw new BusinessException("Memos REST 列表失败: HTTP " + resp.statusCode());
            }
            return objectMapper.readTree(resp.body());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Memos 拉取失败: " + e.getMessage());
        }
    }

    /** REST GET 单条 memo 兜底。 */
    private JsonNode restGet(String baseUrl, String token, String uid) {
        try {
            HttpResponse<String> resp = restSend(baseUrl, token, "GET", "/" + encode(uid), null);
            if (resp.statusCode() != 200) {
                throw new BusinessException("Memos REST 获取笔记失败: HTTP " + resp.statusCode());
            }
            return objectMapper.readTree(resp.body());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Memos 获取笔记失败: " + e.getMessage());
        }
    }

    /** REST PATCH 更新 content 兜底；返回状态码与响应体，由调用方判定结果。 */
    private BasicResult restPatch(String baseUrl, String token, String uid, String newContent) {
        HttpResponse<String> resp = restSend(baseUrl, token, "PATCH",
                "/" + encode(uid) + "?updateMask.paths=content",
                "{\"name\":\"memos/" + uid + "\",\"content\":" + jsonString(newContent) + "}");
        return new BasicResult(resp.statusCode() == 200, resp.statusCode(),
                resp.body() == null ? "" : resp.body());
    }

    /** 解析 memo 的 uid：优先 uid 字段（旧版），v0.30+ 无 uid 字段，从 name（memos/{uid}）提取。 */
    private String resolveUid(JsonNode memo) {
        String uid = memo.path("uid").asText("").trim();
        if (!uid.isBlank()) {
            return uid;
        }
        String name = memo.path("name").asText("").trim();
        if (name.startsWith("memos/")) {
            return name.substring("memos/".length()).trim();
        }
        return "";
    }

    /** 解析远端 tags：Memo JSON 顶层 tags 或 property.tags 均可。 */
    private List<String> parseTags(JsonNode memo) {
        JsonNode tags = memo.path("tags");
        if (!tags.isArray()) {
            tags = memo.path("property").path("tags");
        }
        List<String> result = new ArrayList<>();
        if (tags.isArray()) {
            for (JsonNode t : tags) {
                String v = t.asText("").trim();
                if (!v.isBlank()) {
                    result.add(v);
                }
            }
        }
        return result;
    }

    private LocalDateTime parseTime(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(s).toLocalDateTime();
        } catch (Exception e) {
            return null;
        }
    }

    private String jsonString(String v) {
        try {
            return objectMapper.writeValueAsString(v == null ? "" : v);
        } catch (Exception e) {
            String escaped = v.replace("\\", "\\\\").replace("\"", "\\\"")
                    .replace("\n", "\\n").replace("\r", "\\r");
            return "\"" + escaped + "\"";
        }
    }

    private static String encode(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }

    /** 轻量 JSON 键值对构建（列表页请求体用），值统一按 JSON 字符串转义加引号。 */
    static String connectBody(String... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('"').append(kv[i]).append("\":");
            String v = kv[i + 1] == null ? "" : kv[i + 1];
            sb.append('"').append(v.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        }
        sb.append('}');
        return sb.toString();
    }

    /** REST 兜底结果。 */
    private record BasicResult(boolean ok, int status, String body) {
    }
}
