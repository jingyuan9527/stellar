package com.stellar.shop.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 邮件通知工厂：下单确认邮件 + 交付邮件（含卡密钥核心交付物）。
 * 两封都由 {@link EmailSender} 实际发送，本类负责组装内容。
 *
 * @author stellar
 */
@Service
@RequiredArgsConstructor
public class ShopNotifyService {

    private final EmailSender emailSender;

    /** 下单确认邮件：订单待支付时发，提示买家等待 admin 标已支付后交付。 */
    public void sendOrderPlaced(String to, String orderNo, String productName, String amount) {
        String body = """
                您的订单已下单成功，等待确认支付后交付卡密。

                订单号：%s
                商品：%s
                金额：%s
                当前状态：待支付

                后台确认支付后将立即交付卡密钥到本邮箱。
                """.formatted(orderNo, productName, amount);
        emailSender.send(to, "【虚拟商品】订单已下单 请等待交付", body);
    }

    /** 交付邮件：admin 标已支付并交付卡密后下发，含核心交付物 + 兑换入口/说明。 */
    public void sendDelivered(String to, String orderNo, String productName, String cardNo) {
        String body = """
                您的卡密已交付，请妥善保管。

                订单号：%s
                商品：%s
                卡密钥：%s

                请在登录后前往【我的订单】或前台兑换页兑换使用。
                """.formatted(orderNo, productName, cardNo);
        emailSender.send(to, "【已交付】您的卡密钥", body);
    }
}