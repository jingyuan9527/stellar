package com.stellar.system.service;

import java.util.Collection;
import java.util.List;

/**
 * 文件引用提供者 SPI：各业务模块自行上报「哪些业务数据引用了 sys_file」。
 * <p>文件删除前的引用校验由 system 模块统一发起，但引用关系分散在
 * game/ai/shop 等模块的表里；system 不反向依赖业务模块，故用此接口收集。
 * 实现类注册为 Spring Bean 即自动生效，新增引用点无需改删除逻辑。
 */
public interface FileReferenceProvider {

    /**
     * 查询指定文件被哪些业务数据引用。
     *
     * @param fileIds 待检查的文件 ID 集合
     * @return 引用明细（人类可读描述，如「海螺回答#3」「商品《xx》兑换内容」），无引用返回空列表
     */
    List<String> findReferences(Collection<Long> fileIds);
}
