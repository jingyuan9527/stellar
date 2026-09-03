package com.stellar.infra.notify;

/**
 * 出站通知缝：把站内业务事件推送到外部渠道（钉钉/飞书/Discord/Server酱…）。
 * <p>实现类各自承载一种渠道；调用方（ai/memos/shop 等特性模块）只依赖本接口，
 * 新增渠道不影响任何调用点（依赖方向：特性模块 → infra，合规）。
 */
public interface OutboundNotifier {

    /**
     * 推送一条事件通知。
     *
     * @param eventKey 事件标识（如 ai.image / memos.sync / shop.order / shop.consume）
     * @param title    标题
     * @param content  正文
     */
    void push(String eventKey, String title, String content);
}
