package com.stellar.infra.port;

/**
 * infra 模块的设置读取端口：infra 内组件（限流、钉钉通知）需要热读 sys_setting，
 * 但 infra 不得反向依赖特性模块（system）——由 system 侧提供适配器实现本端口，
 * 与 weekly.port.SchedulerInfoPort 同一缝法（消费方持有端口，提供方适配）。
 */
public interface SettingPort {

    String get(String key, String defaultValue);

    boolean getAsBoolean(String key, boolean defaultValue);
}
