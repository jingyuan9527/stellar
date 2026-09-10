package com.stellar.mcp;

import com.stellar.common.BusinessException;
import com.stellar.common.ResultCode;
import com.stellar.shop.dto.ShopConsumeDTO;
import com.stellar.shop.dto.ShopProductSaveDTO;
import com.stellar.shop.service.ShopConsumeService;
import com.stellar.shop.service.ShopOrderService;
import com.stellar.shop.service.ShopProductService;
import com.stellar.shop.vo.ShopConsumeVO;
import com.stellar.shop.vo.ShopOrderVO;
import com.stellar.shop.vo.ShopProductVO;
import com.stellar.system.entity.SysUser;
import com.stellar.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * 对外 MCP 工具集：把商城核心能力（商品浏览/新增、订单查询、卡密兑换）以 MCP 工具形式暴露，
 * 供外部 AI 客户端（opencode/Claude 等）通过 Streamable HTTP 远程调用。
 *
 * <p>鉴权：MCP 端点由 {@link McpAuthInterceptor} 强制登录（复用 Sa-Token 登录态），
 * 工具内再按角色分流——商品新增、后台按订单核销登记为管理员操作，
 * 角色判定与 {@code AdminOnlyAspect} 同源（读 sys_user.role）。
 *
 * <p>工具在请求线程内同步执行（MCP server immediateExecution=true），
 * 因此 {@code UserService.getCurrentUser()} 的 Sa-Token 上下文可用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpShopTools {

    private final ShopProductService productService;
    private final ShopOrderService orderService;
    private final ShopConsumeService consumeService;
    private final UserService userService;

    /** 当前登录用户（未登录由 UserService 抛 401 语义异常，工具调用链转为 MCP 错误结果） */
    private SysUser currentUser() {
        return userService.getCurrentUser();
    }

    /** 当前登录用户 id。 */
    private Long currentUserId() {
        return currentUser().getId();
    }

    /** 管理员校验：与 {@code AdminOnlyAspect} 同源判定，非 admin 抛 403 业务异常。 */
    private void requireAdmin() {
        SysUser user = currentUser();
        if (!UserService.ROLE_ADMIN.equals(user.getRole())) {
            log.warn("[MCP] 非管理员拒绝: userId={} username={}", user.getId(), user.getUsername());
            throw new BusinessException(ResultCode.FORBIDDEN.getCode(), "无管理员权限");
        }
    }

    /** 商品浏览：上架列表（附库存），兑换内容不暴露（与游客浏览同口径）。 */
    @Tool(name = "shop_list_products", description = "浏览上架商品列表（含库存与描述），兑换内容不返回")
    public List<ShopProductVO> shopListProducts() {
        return productService.listOnShelf();
    }

    /** 商品新增：需管理员权限。 */
    @Tool(name = "shop_create_product", description = "新增商品（需管理员权限）")
    public void shopCreateProduct(
            @ToolParam(description = "商品名称，必填") String name,
            @ToolParam(description = "图标（emoji 或图片 URL），可空") String icon,
            @ToolParam(description = "商品描述，可空") String description,
            @ToolParam(description = "单价（数字），必填") BigDecimal price,
            @ToolParam(description = "状态：1 上架，0 下架，必填") Integer status,
            @ToolParam(description = "兑换后展示的文本内容，可空") String contentText,
            @ToolParam(description = "兑换后展示的图片 URL，可空") String contentImage) {
        requireAdmin();
        if (name == null || name.isBlank()) {
            throw new BusinessException("商品名不能为空");
        }
        if (price == null) {
            throw new BusinessException("单价不能为空");
        }
        if (status == null) {
            throw new BusinessException("状态不能为空");
        }
        ShopProductSaveDTO dto = new ShopProductSaveDTO();
        dto.setName(name.trim());
        dto.setIcon(icon);
        dto.setDescription(description);
        dto.setPrice(price);
        dto.setStatus(status);
        dto.setContentText(contentText);
        dto.setContentImage(contentImage);
        productService.create(dto);
    }

    /** 订单列表：管理员返回全部订单，普通用户仅自己的订单。 */
    @Tool(name = "shop_list_orders", description = "订单列表：管理员返回全部订单，普通用户只返回自己的订单")
    public List<ShopOrderVO> shopListOrders() {
        SysUser user = currentUser();
        if (UserService.ROLE_ADMIN.equals(user.getRole())) {
            return orderService.listAll();
        }
        return orderService.listMine(user.getId());
    }

    /** 订单详情：管理员可看任意订单，普通用户仅看自己的。 */
    @Tool(name = "shop_get_order", description = "订单详情：管理员可查任意订单，普通用户只能查自己的订单")
    public ShopOrderVO shopGetOrder(
            @ToolParam(description = "订单 ID，必填") Long orderId) {
        SysUser user = currentUser();
        boolean isAdmin = UserService.ROLE_ADMIN.equals(user.getRole());
        return orderService.detail(orderId, user.getId(), isAdmin);
    }

    /** 卡密兑换（按卡号自助兑换）：买家输入卡密钥兑换，仅限自己订单的卡密。 */
    @Tool(name = "shop_redeem_card", description = "卡密兑换：输入卡密钥兑换，仅限自己订单的卡密，兑换成功返回商品内容")
    public ShopConsumeVO shopRedeemCard(
            @ToolParam(description = "卡密钥（卡号），必填") String cardNo,
            @ToolParam(description = "兑换所得说明，可空") String exchangeNote) {
        if (cardNo == null || cardNo.isBlank()) {
            throw new BusinessException("卡密钥不能为空");
        }
        ShopConsumeDTO dto = new ShopConsumeDTO();
        dto.setCardNo(cardNo.trim());
        dto.setExchangeNote(exchangeNote);
        return consumeService.consumeOwn(currentUserId(), dto);
    }

    /** 后台按订单核销登记（管理员兜底）：买家线下已兑换时补登记。 */
    @Tool(name = "shop_redeem_order", description = "按订单核销登记（需管理员）：买家线下已兑换时后台兜底补登记")
    public ShopConsumeVO shopRedeemOrder(
            @ToolParam(description = "订单 ID，必填") Long orderId,
            @ToolParam(description = "兑换说明，可空") String exchangeNote) {
        requireAdmin();
        return consumeService.consumeByAdmin(orderId, exchangeNote, currentUserId());
    }
}