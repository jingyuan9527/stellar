package com.stellar.system.port;

import com.stellar.infra.port.SettingPort;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link SettingPort} 的 system 侧适配器：委托 {@link SysSettingService}（含两级缓存与
 * 热加载语义），供 infra 内的 RateLimitService / DingTalkNotifier 使用，消除 infra→system 反向依赖。
 */
@Component
@RequiredArgsConstructor
public class SettingPortAdapter implements SettingPort {

    private final SysSettingService settingService;

    @Override
    public String get(String key, String defaultValue) {
        return settingService.get(key, defaultValue);
    }

    @Override
    public boolean getAsBoolean(String key, boolean defaultValue) {
        return settingService.getAsBoolean(key, defaultValue);
    }
}
