package com.sharecampus.product.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.product.entity.ProductCategory;
import com.sharecampus.product.entity.ProductSku;
import com.sharecampus.product.entity.ProductSpu;
import com.sharecampus.product.mapper.ProductCategoryMapper;
import com.sharecampus.product.mapper.ProductSkuMapper;
import com.sharecampus.product.mapper.ProductSpuMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@org.springframework.transaction.annotation.Transactional(readOnly = true)
public class ProductQueryService {
    private final ProductCategoryMapper categoryMapper;
    private final ProductSpuMapper spuMapper;
    private final ProductSkuMapper skuMapper;
    private final StringRedisTemplate redisTemplate;

    public List<ProductSpu> spuTop(int n) {
        return spuMapper.selectList(
                new LambdaQueryWrapper<ProductSpu>().eq(ProductSpu::getStatus, 1)
                        .orderByDesc(ProductSpu::getSalesCount).last("LIMIT " + Math.max(1, Math.min(n, 100))));
    }

    public List<ProductCategory> categoryTree() {
        List<ProductCategory> all = categoryMapper.selectList(
                new LambdaQueryWrapper<ProductCategory>()
                        .eq(ProductCategory::getStatus, 1)
                        .orderByAsc(ProductCategory::getSortOrder));
        // 构建树：先返回顶级，再嵌套子级
        Map<Long, List<ProductCategory>> childrenMap = all.stream()
                .filter(c -> c.getParentId() != null && c.getParentId() != 0)
                .collect(Collectors.groupingBy(ProductCategory::getParentId));
        return all.stream()
                .filter(c -> c.getParentId() == null || c.getParentId() == 0)
                .peek(c -> c.setChildren(childrenMap.getOrDefault(c.getId(), Collections.emptyList())))
                .collect(Collectors.toList());
    }

    public List<ProductSpu> spuList(Long categoryId, String keyword) {
        var caller = com.sharecampus.common.security.UserContext.get();
        LambdaQueryWrapper<ProductSpu> wrapper = new LambdaQueryWrapper<ProductSpu>()
                .eq(caller == null || !"ADMIN".equals(caller.getUserType()), ProductSpu::getStatus, 1)
                .orderByDesc(ProductSpu::getSalesCount);
        if (categoryId != null) {
            wrapper.eq(ProductSpu::getCategoryId, categoryId);
        }
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like(ProductSpu::getName, keyword);
            // 记录搜索热词
            redisTemplate.opsForZSet().incrementScore("hot:search:" + AccessGuard.tenantId(), keyword, 1);
        }
        List<ProductSpu> products = spuMapper.selectList(wrapper);
        if (products.isEmpty()) return products;
        List<ProductSku> skus = skuMapper.selectList(new LambdaQueryWrapper<ProductSku>()
                .in(ProductSku::getSpuId, products.stream().map(ProductSpu::getId).toList()).gt(ProductSku::getStock, 0));
        Map<Long, java.math.BigDecimal> prices = new HashMap<>();
        for (ProductSku sku : skus) prices.merge(sku.getSpuId(), sku.getPrice(), java.math.BigDecimal::min);
        for (ProductSpu product : products) product.setStartingPrice(prices.get(product.getId()));
        return products;
    }

    public Map<String, Object> spuDetail(Long spuId) {
        ProductSpu spu = spuMapper.selectById(spuId);
        if (spu == null) return null;

        List<ProductSku> skus = skuMapper.selectList(
                new LambdaQueryWrapper<ProductSku>().eq(ProductSku::getSpuId, spuId));
        Map<String, Object> result = new HashMap<>();
        result.put("spu", spu);
        result.put("skus", skus);
        return result;
    }
}
