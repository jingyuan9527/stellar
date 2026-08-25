package com.stellar.infra;

/**
 * 邮件发送缝（infra 定义，特性模块提供实现并注册）。
 * <p>供认证/系统等非商城模块解耦使用（如验证码邮件），避免反向依赖 shop 包造成模块环。
 * 实现方自行处理开关与降级语义。
 *
 * @author stellar
 */
public interface EmailGateway {

    /** 邮件通道是否可用（未启用时调用方应直接拒绝依赖邮件的流程，而非静默丢消息）。 */
    boolean isEnabled();

    /**
     * 发送文本邮件。实现方可内部捕获失败记日志（交付类场景），调用方对时效敏感
     * （如验证码）应先以 {@link #isEnabled()} 把关并在失败时有兜底提示。
     */
    void send(String to, String subject, String body);
}
