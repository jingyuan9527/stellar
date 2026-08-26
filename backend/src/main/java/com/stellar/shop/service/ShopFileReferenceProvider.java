package com.stellar.shop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.FileUrls;
import com.stellar.shop.entity.ShopProduct;
import com.stellar.shop.mapper.ShopProductMapper;
import com.stellar.system.service.FileReferenceProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * shop 模块文件引用：商品图标与兑换内容图片（URL 形如 /file/{id}）。
 */
@Component
@RequiredArgsConstructor
public class ShopFileReferenceProvider implements FileReferenceProvider {

    private final ShopProductMapper productMapper;

    @Override
    public List<String> findReferences(Collection<Long> fileIds) {
        List<String> refs = new ArrayList<>();
        for (ShopProduct p : productMapper.selectList(new LambdaQueryWrapper<ShopProduct>()
                .like(ShopProduct::getIcon, "/file/")
                .or()
                .like(ShopProduct::getContentImage, "/file/"))) {
            Long iconId = FileUrls.extractFileId(p.getIcon());
            if (iconId != null && fileIds.contains(iconId)) {
                refs.add("商品「" + p.getName() + "」图标");
            }
            Long contentId = FileUrls.extractFileId(p.getContentImage());
            if (contentId != null && fileIds.contains(contentId)) {
                refs.add("商品「" + p.getName() + "」兑换内容图");
            }
        }
        return refs;
    }
}
