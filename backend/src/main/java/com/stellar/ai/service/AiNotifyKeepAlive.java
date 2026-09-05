package com.stellar.ai.service;

import com.stellar.ai.vo.AiNotifyMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * AI 通知频道保活：定时向 pub/sub 频道发心跳，让订阅连接持续有收包流量。
 * <p>订阅连接是"只收不发"的长连接，跨公网/广域网接入时（本地开发连远端 Redis），
 * 空闲几分钟即被 NAT/防火墙静默掐断映射，TCP 仍显示 ESTABLISHED 的半开僵尸连接，
 * 客户端与服务端均不感知也不重连，表现为运行一段时间后 SSE 实时通知全部失联。
 * 应用层心跳收包即刷新 NAT 映射，规避该问题（OS 级 TCP keepalive 在 Windows
 * 默认空闲 2h 才探测，指望不上）。
 * <p>subject 用通配 "*"：{@link com.stellar.infra.SseEmitterManager} 按精确 subject 投递，"*" 匹配不到
 * 任何连接，故心跳只产生 Redis 频道流量，不会推送给任何浏览器。
 */
@Component
@RequiredArgsConstructor
public class AiNotifyKeepAlive {

    /** 心跳间隔：须小于常见 NAT 空闲超时（5~15 分钟） */
    static final long INTERVAL_MS = 60_000;

    private final AiNotifyPublisher publisher;

    @Scheduled(fixedDelay = INTERVAL_MS, initialDelay = INTERVAL_MS)
    public void beat() {
        publisher.publish(new AiNotifyMessage("*", "ping", null, "ping"));
    }
}
