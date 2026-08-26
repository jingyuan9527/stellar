package com.stellar.shop.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.enums.OperationType;
import com.stellar.shop.dto.ShopOrderCreateDTO;
import com.stellar.shop.service.ShopOrderService;
import com.stellar.shop.vo.ShopOrderVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 订单接口：登录用户下单/我的订单；admin 标记已支付（交付）/取消/全量列表。
 * <p>下单接口本身要求登录（未标 PublicAccess，游客会被鉴权拦截）。
 */
@RestController
@RequestMapping("/shop/order")
@RequiredArgsConstructor
public class ShopOrderController {

    private final ShopOrderService orderService;

    /** 下单（登录用户）。 */
    @PostMapping
    @Log(title = "虚拟商品下单", type = OperationType.INSERT)
    public Result<ShopOrderVO> placeOrder(@Valid @RequestBody ShopOrderCreateDTO dto) {
        return Result.success(orderService.placeOrder(StpUtil.getLoginIdAsLong(), dto));
    }

    /** 我的订单列表（登录用户本人）。 */
    @GetMapping("/mine")
    @Log(title = "我的订单", type = OperationType.QUERY)
    public Result<List<ShopOrderVO>> listMine() {
        return Result.success(orderService.listMine(StpUtil.getLoginIdAsLong()));
    }

    /** 订单详情：买家本人可看。 */
    @GetMapping("/{id}")
    @Log(title = "订单详情", type = OperationType.QUERY)
    public Result<ShopOrderVO> detail(@PathVariable Long id) {
        return Result.success(orderService.detail(id, StpUtil.getLoginIdAsLong(), false));
    }

    /** admin 标记已支付（交付卡密 + 发邮件）。 */
    @PostMapping("/{id}/mark-paid")
    @AdminOnly
    @Log(title = "订单交付", type = OperationType.UPDATE)
    public Result<ShopOrderVO> markPaid(@PathVariable Long id) {
        return Result.success(orderService.markPaid(id, StpUtil.getLoginIdAsLong()));
    }

    /** admin 补发交付邮件（已交付订单，首次发送失败时人工补救）。 */
    @PostMapping("/{id}/resend-email")
    @AdminOnly
    @Log(title = "订单邮件补发", type = OperationType.UPDATE)
    public Result<Void> resendEmail(@PathVariable Long id) {
        orderService.resendEmail(id, StpUtil.getLoginIdAsLong());
        return Result.success();
    }

    /** 买家取消自己的待支付订单。 */
    @PostMapping("/{id}/cancel-mine")
    @Log(title = "订单自助取消", type = OperationType.UPDATE)
    public Result<Void> cancelMine(@PathVariable Long id) {
        orderService.cancelMine(StpUtil.getLoginIdAsLong(), id);
        return Result.success();
    }

    /** admin 取消待支付订单。 */
    @PostMapping("/{id}/cancel")
    @AdminOnly
    @Log(title = "订单取消", type = OperationType.UPDATE)
    public Result<Void> cancel(@PathVariable Long id) {
        orderService.cancel(id, StpUtil.getLoginIdAsLong());
        return Result.success();
    }

    /** admin 全部订单列表。 */
    @GetMapping
    @AdminOnly
    @Log(title = "订单管理-列表", type = OperationType.QUERY)
    public Result<List<ShopOrderVO>> listAll() {
        return Result.success(orderService.listAll());
    }
}