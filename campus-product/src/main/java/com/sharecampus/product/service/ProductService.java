package com.sharecampus.product.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.common.mq.MqSender;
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

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductCategoryMapper categoryMapper;
    private final ProductSpuMapper spuMapper;
    private final ProductSkuMapper skuMapper;
    private final StringRedisTemplate redisTemplate;
    private final MqSender mqSender;

    public List<ProductSpu> spuTop(int n) {
        return spuMapper.selectList(
                new LambdaQueryWrapper<ProductSpu>().eq(ProductSpu::getStatus, 1)
                        .orderByDesc(ProductSpu::getSalesCount).last("LIMIT " + Math.max(1, Math.min(n, 100))));
    }

    // ==================== 类目 ====================

    public ProductCategory saveCategory(ProductCategory category) {
        AccessGuard.requireRole("ADMIN");
        if (category.getName() == null || category.getName().isBlank() || category.getName().length() > 50)
            throw new BizException(ErrorCode.PARAM_ERROR);
        category.setId(null);
        category.setTenantId(AccessGuard.tenantId());
        category.setParentId(0L);
        category.setStatus(1);
        category.setIsDeleted(0);
        category.setCreateTime(null);
        category.setUpdateTime(null);
        if (category.getSortOrder() == null) category.setSortOrder(0);
        categoryMapper.insert(category);
        return category;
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

    // ==================== 商品列表 ====================

    public List<ProductSpu> spuList(Long categoryId, String keyword) {
        LambdaQueryWrapper<ProductSpu> wrapper = new LambdaQueryWrapper<ProductSpu>()
                .eq(ProductSpu::getStatus, 1)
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

    // ==================== 商品详情 ====================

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

    // ==================== 后台管理 ====================

    public void saveSpu(ProductSpu spu) {
        spu.setId(null);
        spu.setTenantId(AccessGuard.tenantId());
        spuMapper.insert(spu);
        syncToEs(spu, "INSERT");
    }

    public void updateSpu(ProductSpu spu) {
        spu.setTenantId(AccessGuard.tenantId());
        if (spuMapper.updateById(spu) != 1) throw new BizException(ErrorCode.NOT_FOUND);
        syncToEs(spu, "UPDATE");
    }

    public void updateSpuStatus(Long id, Integer status) {
        ProductSpu spu = new ProductSpu();
        spu.setId(id);
        spu.setStatus(status);
        spu.setTenantId(AccessGuard.tenantId());
        if (spuMapper.updateById(spu) != 1) throw new BizException(ErrorCode.NOT_FOUND);
        ProductSpu full = spuMapper.selectById(id);
        if (full != null) syncToEs(full, status == 1 ? "INSERT" : "DELETE");
    }

    public void saveSku(ProductSku sku) {
        if (spuMapper.selectById(sku.getSpuId()) == null) throw new BizException(ErrorCode.NOT_FOUND);
        sku.setId(null);
        sku.setTenantId(AccessGuard.tenantId());
        skuMapper.insert(sku);
    }

    public void updateSku(ProductSku sku) {
        if (sku.getSpuId() != null && spuMapper.selectById(sku.getSpuId()) == null) throw new BizException(ErrorCode.NOT_FOUND);
        sku.setTenantId(AccessGuard.tenantId());
        if (skuMapper.updateById(sku) != 1) throw new BizException(ErrorCode.NOT_FOUND);
    }

    /** 商品变更同步到ES（替代Canal） */
    private void syncToEs(ProductSpu spu, String type) {
        try {
            Map<String, Object> product = new HashMap<>();
            product.put("id", spu.getId());
            product.put("tenantId", spu.getTenantId());
            product.put("name", spu.getName());
            product.put("description", spu.getDescription());
            product.put("status", spu.getStatus());
            product.put("salesCount", spu.getSalesCount() != null ? spu.getSalesCount() : 0);
            Map<String, Object> data = new HashMap<>();
            data.put("type", type);
            data.put("product", product);
            mqSender.send(MqConstants.DB_SYNC_EXCHANGE, "db.sync.product.insert",
                    MqMessage.of("product.sync", JSONUtil.toJsonStr(data)));
            log.info("商品同步MQ: type={}, spuId={}", type, spu.getId());
        } catch (Exception e) {
            log.error("商品同步MQ失败: spuId={}", spu.getId(), e);
        }
    }
}
