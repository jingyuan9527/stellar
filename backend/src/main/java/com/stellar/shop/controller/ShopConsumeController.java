package com.stellar.shop.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.common.annotation.RateLimit;
import com.stellar.enums.OperationType;
import com.stellar.shop.dto.ShopAdminConsumeDTO;
import com.stellar.shop.dto.ShopConsumeDTO;
import com.stellar.shop.service.ShopConsumeService;
import com.stellar.shop.vo.ShopConsumeVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 兑换核销接口：买家前台自助兑换 + 后台兜底登记 + 兑换单据列表。
 */
@RestController
@RequestMapping("/shop/consume")
@RequiredArgsConstructor
public class ShopConsumeController {

    private final ShopConsumeService consumeService;

    /** 前台自助兑换（买家输入卡密 + 所得说明）。限流防猜卡密爆破。 */
    @PostMapping("/mine")
    @RateLimit(daily = 20)
    @Log(title = "卡密兑换", type = OperationType.INSERT)
    public Result<ShopConsumeVO> consumeOwn(@Valid @RequestBody ShopConsumeDTO dto) {
        return Result.success(consumeService.consumeOwn(StpUtil.getLoginIdAsLong(), dto));
    }

    /** 后台兜底核销登记。 */
    @PostMapping("/admin")
    @AdminOnly
    @Log(title = "后台核销登记", type = OperationType.INSERT)
    public Result<ShopConsumeVO> consumeByAdmin(@Valid @RequestBody ShopAdminConsumeDTO dto) {
        return Result.success(consumeService.consumeByAdmin(dto.getOrderId(), dto.getExchangeNote(), StpUtil.getLoginIdAsLong()));
    }

    /** 后台兑换单据列表。 */
    @GetMapping
    @AdminOnly
    @Log(title = "兑换单据-列表", type = OperationType.QUERY)
    public Result<List<ShopConsumeVO>> listAll() {
        return Result.success(consumeService.listAll());
    }
}