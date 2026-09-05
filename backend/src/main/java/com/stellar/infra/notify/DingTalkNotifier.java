package com.stellar.infra.notify;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.common.BusinessException;
import com.stellar.infra.SharedHttpClient;
import com.stellar.infra.port.SettingPort;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 钉钉自定义机器人通知实现：webhook + 加签（timestamp+sign）。
 * <p>配置走 {@link com.stellar.infra.port.SettingPort}（热加载），未启用或 webhook 缺失时短路跳过。
 * 出站复用 {@link SharedHttpClient#CLIENT}（禁自动重定向、10s 超时）；任何失败仅记日志，
 * 不阻断主业务流程（通知是旁路能力）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DingTalkNotifier implements OutboundNotifier {

    private static final String KEY_ENABLED = "notify.dingtalk.enabled";
    private static final String KEY_WEBHOOK = "notify.dingtalk.webhook";
    private static final String KEY_SECRET = "notify.dingtalk.secret";
    private static final String TEST_TITLE = "【Stellar 连接测试】";
    private static final String TEST_CONTENT = "钉钉通知配置连通正常";

    private final SettingPort settingService;
    private final ObjectMapper objectMapper;

    /**
     * 出站 HTTP 客户端。默认共享 {@link SharedHttpClient#CLIENT}；字段非 final，
     * 便于单测用 {@code ReflectUtil} 注入 mock。
     */
    private HttpClient httpClient = SharedHttpClient.CLIENT;

    @PostConstruct
    void checkBean() {
        // 仅校验 Bean 装配，真正开关在 push 时读取，保证热加载生效
        log.info("[钉钉通知] OutboundNotifier(DingTalk) 已装配");
    }

    @Override
    public void push(String eventKey, String title, String content) {
        if (!settingService.getAsBoolean(KEY_ENABLED, false)) {
            return;
        }
        String webhook = settingService.get(KEY_WEBHOOK, "");
        if (!StringUtils.hasText(webhook)) {
            log.warn("[钉钉通知] 未配置 webhook，跳过 event={}", eventKey);
            return;
        }
        String secret = settingService.get(KEY_SECRET, "");
        try {
            sendToWebhook(webhook, secret, title, content);
            log.info("[钉钉通知] 推送成功 event={}", eventKey);
        } catch (Exception e) {
            // 旁路通知失败绝不向上抛：主业务流程不受影响
            log.warn("[钉钉通知] 推送失败 event={} : {}", eventKey, e.getMessage());
        }
    }

    /**
     * 测试连通性：用页面上「当前表单值」（未保存也允许）真实推送一条测试消息，
     * 以钉钉返回 errcode==0 判定连通。失败时抛 {@link BusinessException} 携带钉钉 errmsg，
     * 供页面直接展示；测试不落库、不依赖 enabled 开关。
     */
    public void testConfiguration(String webhook, String secret) {
        if (!StringUtils.hasText(webhook)) {
            throw new BusinessException("请先填写 Webhook 地址");
        }
        try {
            String respBody = sendToWebhook(webhook, secret, TEST_TITLE, TEST_CONTENT);
            Map<String, Object> resp = objectMapper.readValue(respBody, new TypeReference<>() {});
            Object errcode = resp.get("errcode");
            boolean ok = errcode instanceof Number n && n.intValue() == 0;
            if (!ok) {
                String errmsg = String.valueOf(resp.get("errmsg"));
                log.warn("[钉钉通知] 连通测试失败 webhook={} resp={}", maskWebhook(webhook), respBody);
                throw new BusinessException("连通失败(errcode=" + errcode + "): " + errmsg);
            }
            log.info("[钉钉通知] 连通测试成功 webhook={}", maskWebhook(webhook));
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("连通失败: " + e.getMessage());
        }
    }

    /**
     * 真实发送一条钉钉文本消息，返回响应体；非 2xx 抛异常。
     */
    private String sendToWebhook(String webhook, String secret, String title, String content) throws Exception {
        String url = buildSignedUrl(webhook, secret);
        String body = buildBody(title, content);
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode() + " " + truncateBody(resp.body()));
        }
        return resp.body();
    }

    /** 钉钉加签：HMAC-SHA256(secret, timestamp+"\n"+secret) 后 Base64 再 URL 编码；无密钥则不加签。 */
    private String buildSignedUrl(String webhook, String secret) throws Exception {
        if (!StringUtils.hasText(secret)) {
            return webhook;
        }
        long timestamp = System.currentTimeMillis();
        String stringToSign = timestamp + "\n" + secret;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] signData = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
        String sign = URLEncoder.encode(Base64.getEncoder().encodeToString(signData), StandardCharsets.UTF_8);
        String connector = webhook.contains("?") ? "&" : "?";
        return webhook + connector + "timestamp=" + timestamp + "&sign=" + sign;
    }

    private String buildBody(String title, String content) throws Exception {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("content", (title == null ? "" : title + "\n") + (content == null ? "" : content));
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("msgtype", "text");
        msg.put("text", text);
        return objectMapper.writeValueAsString(msg);
    }

    /** 日志脱敏：webhook 里的 access_token 是敏感凭据，只留前 200 字符。 */
    private static String maskWebhook(String webhook) {
        if (!StringUtils.hasText(webhook)) {
            return "";
        }
        String masked = webhook.replaceAll("access_token=[^&\\s]+", "access_token=****");
        return masked.length() <= 200 ? masked : masked.substring(0, 200) + "...";
    }

    private static String truncateBody(String body) {
        return body == null ? "" : (body.length() <= 300 ? body : body.substring(0, 300) + "...");
    }
}
