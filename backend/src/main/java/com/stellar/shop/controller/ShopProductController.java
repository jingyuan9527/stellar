package com.stellar.shop.controller;

import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.common.annotation.PublicAccess;
import com.stellar.common.annotation.RateLimit;
import com.stellar.enums.OperationType;
import com.stellar.shop.dto.ShopCardKeyGenerateDTO;
import com.stellar.shop.dto.ShopCardKeyImportDTO;
import com.stellar.shop.dto.ShopProductSaveDTO;
import com.stellar.shop.service.ShopProductService;
import com.stellar.shop.vo.ShopProductVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 商品接口：游客浏览上架商品；登录用户下单（下单走订单接口）；后台 CRUD + 卡密导入。
 */
@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class ShopProductController {

    private final ShopProductService productService;

    /** 游客可浏览的上架商品列表（微博限流防爬）。 */
    @PublicAccess
    @RateLimit(daily = 300)
    @GetMapping("/on-shelf")
    @Log(title = "商品浏览", type = OperationType.QUERY)
    public Result<List<ShopProductVO>> listOnShelf() {
        return Result.success(productService.listOnShelf());
    }

    /** 后台商品全量列表（含下架）。 */
    @GetMapping
    @AdminOnly
    @Log(title = "商品管理-列表", type = OperationType.QUERY)
    public Result<List<ShopProductVO>> listAll() {
        return Result.success(productService.listAll());
    }

    /** 后台商品详情。 */
    @GetMapping("/{id}")
    @AdminOnly
    @Log(title = "商品管理-详情", type = OperationType.QUERY)
    public Result<ShopProductVO> get(@PathVariable Long id) {
        return Result.success(productService.get(id));
    }

    @PostMapping
    @AdminOnly
    @Log(title = "商品管理-新增", type = OperationType.INSERT)
    public Result<Void> create(@Valid @RequestBody ShopProductSaveDTO dto) {
        productService.create(dto);
        return Result.success();
    }

    @PutMapping("/{id}")
    @AdminOnly
    @Log(title = "商品管理-更新", type = OperationType.UPDATE)
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody ShopProductSaveDTO dto) {
        productService.update(id, dto);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @AdminOnly
    @Log(title = "商品管理-删除", type = OperationType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        productService.delete(id);
        return Result.success();
    }

    /** 后台卡密批量导入（文本粘贴，每行一条）。 */
    @PostMapping("/{id}/card-keys/import")
    @AdminOnly
    @Log(title = "卡密导入", type = OperationType.INSERT)
    public Result<Map<String, Object>> importCardKeys(@PathVariable Long id, @Valid @RequestBody ShopCardKeyImportDTO dto) {
        int count = productService.importCardKeys(id, dto);
        return Result.success(Map.of("imported", count));
    }

    /** 后台自动生成卡密（固定 16 位分组，可选前缀）。 */
    @PostMapping("/{id}/card-keys/generate")
    @AdminOnly
    @Log(title = "卡密自动生成", type = OperationType.INSERT)
    public Result<Map<String, Object>> generateCardKeys(@PathVariable Long id, @Valid @RequestBody ShopCardKeyGenerateDTO dto) {
        int count = productService.generateCardKeys(id, dto);
        return Result.success(Map.of("generated", count));
    }
}