package com.stellar.ai.controller;

import com.stellar.annotation.Log;
import com.stellar.ai.service.vector.RagVectorGateway;
import com.stellar.ai.service.vector.VectorStoreConfigDTO;
import com.stellar.ai.service.vector.VectorStoreConfigService;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.enums.OperationType;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 向量库配置：全局存储源（内存余弦 / 外部 Qdrant / Upstash Vector）的查看、保存、连通测试。
 * 全部 @AdminOnly：改全局检索源属管理员操作（与商城邮件配置同口径）。
 */
@Slf4j
@RestController
@RequestMapping("/ai/vector-store")
@RequiredArgsConstructor
public class AiVectorStoreController {

    private final VectorStoreConfigService configService;
    private final RagVectorGateway gateway;

    @GetMapping("/config")
    @AdminOnly
    @Log(title = "向量库配置", type = OperationType.QUERY)
    public Result<VectorStoreConfigDTO> get() {
        return Result.success(configService.get());
    }

    /** 保存配置（provider=qdrant 时校验 host 与主密钥可用性）。 */
    @PutMapping("/config")
    @AdminOnly
    @Log(title = "向量库配置", type = OperationType.UPDATE)
    public Result<Void> save(@Valid @RequestBody VectorStoreConfigDTO dto) {
        configService.save(dto);
        return Result.success();
    }

    /** 保存并测试 Qdrant 连通性（失败返回 ok=false 而非报错，前端展示原因靠日志）。 */
    @PostMapping("/test")
    @AdminOnly
    @Log(title = "向量库配置", type = OperationType.OTHER)
    public Result<Boolean> test(@Valid @RequestBody VectorStoreConfigDTO dto) {
        return Result.success(configService.test(dto));
    }

    /** 外部源是否启用（配置页状态提示）。 */
    @GetMapping("/status")
    @AdminOnly
    @Log(title = "向量库配置", type = OperationType.QUERY)
    public Result<Boolean> status() {
        return Result.success(gateway.pingQuietly());
    }
}
