package com.sharecampus.product.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.common.mq.MqSender;
import com.sharecampus.product.entity.ProductCategory;
import com.sharecampus.product.entity.ProductSku;
import com.sharecampus.product.entity.ProductSpu;
import com.sharecampus.product.mapper.ProductSpuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import com.sharecampus.product.mapper.ProductCategoryMapper;
import com.sharecampus.product.mapper.ProductSkuMapper;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@org.springframework.transaction.annotation.Transactional
public class ProductCommandService {

    private final ProductCategoryMapper categoryMapper;
    private final ProductSpuMapper spuMapper;
    private final ProductSkuMapper skuMapper;
    @org.springframework.beans.factory.annotation.Value("${campus.product.application-events-enabled:true}")
    private boolean applicationEventsEnabled;
    private final MqSender mqSender;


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



    // ==================== 商品列表 ====================



    // ==================== 商品详情 ====================



    // ==================== 后台管理 ====================

    public record Option(String name, java.math.BigDecimal price, int stock, int duration) {}
    public record CampusService(String name, String description, List<Option> options) {}

    public ProductSpu publish(CampusService input) {
        AccessGuard.requireRole("ADMIN");
        if (input.name() == null || !Set.of("自行车维修", "校园代取", "自定义服务").contains(input.name())
                || input.description() == null || input.description().isBlank() || input.description().length() > 300
                || input.options() == null || input.options().isEmpty() || input.options().size() > 20)
            throw new BizException(ErrorCode.PARAM_ERROR);
        Set<String> names = new HashSet<>();
        for (Option option : input.options()) {
            if (option == null || option.name() == null || option.name().isBlank() || option.name().length() > 40
                    || !names.add(option.name().trim()) || option.price() == null || option.price().signum() <= 0
                    || option.price().scale() > 2 || option.price().compareTo(java.math.BigDecimal.valueOf(99999)) > 0
                    || option.stock() < 1 || option.duration() < 1 || option.duration() > 1440)
                throw new BizException(ErrorCode.PARAM_ERROR, "请检查规格名称、价格、库存与时长");
        }
        var categories = categoryMapper.selectList(new LambdaQueryWrapper<ProductCategory>()
                .eq(ProductCategory::getParentId, 0L).eq(ProductCategory::getName, input.name()).last("FOR UPDATE"));
        ProductCategory category;
        if (categories.isEmpty()) {
            category = new ProductCategory();
            category.setName(input.name());
            saveCategory(category);
        } else {
            category = categories.get(0);
            if (!Integer.valueOf(1).equals(category.getStatus())) throw new BizException(ErrorCode.PARAM_ERROR, "类目已停用");
        }
        if (!spuMapper.selectList(new LambdaQueryWrapper<ProductSpu>().eq(ProductSpu::getName, input.name())
                .last("FOR UPDATE")).isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "服务已存在，请在规格与价格中修改");
        ProductSpu product = new ProductSpu();
        product.setCategoryId(category.getId());
        product.setName(input.name());
        product.setDescription(input.description().trim());
        product.setSalesCount(0);
        product.setStatus(1);
        saveSpu(product);
        for (Option option : input.options()) {
            ProductSku sku = new ProductSku();
            sku.setSpuId(product.getId());
            sku.setName(option.name().trim());
            sku.setPrice(option.price());
            sku.setOriginalPrice(option.price());
            sku.setStock(option.stock());
            sku.setDuration(option.duration());
            saveSku(sku);
        }
        return product;
    }

    public void saveSpu(ProductSpu spu) {
        AccessGuard.requireRole("ADMIN");
        spu.setId(null);
        spu.setTenantId(AccessGuard.tenantId());
        spuMapper.insert(spu);
        syncToEs(spuMapper.selectById(spu.getId()), "INSERT");
    }

    public void updateSpu(ProductSpu spu) {
        AccessGuard.requireRole("ADMIN");
        spu.setTenantId(AccessGuard.tenantId());
        if (spuMapper.updateById(spu) != 1) throw new BizException(ErrorCode.NOT_FOUND);
        syncToEs(spuMapper.selectById(spu.getId()), "UPDATE");
    }

    public void updateSpuStatus(Long id, Integer status) {
        AccessGuard.requireRole("ADMIN");
        ProductSpu spu = new ProductSpu();
        spu.setId(id);
        spu.setStatus(status);
        spu.setTenantId(AccessGuard.tenantId());
        if (spuMapper.updateById(spu) != 1) throw new BizException(ErrorCode.NOT_FOUND);
        ProductSpu full = spuMapper.selectById(id);
        if (full != null) syncToEs(full, status == 1 ? "INSERT" : "DELETE");
    }

    public void saveSku(ProductSku sku) {
        AccessGuard.requireRole("ADMIN");
        if (spuMapper.selectById(sku.getSpuId()) == null) throw new BizException(ErrorCode.NOT_FOUND);
        sku.setId(null);
        sku.setTenantId(AccessGuard.tenantId());
        skuMapper.insert(sku);
    }

    public void updateSku(ProductSku sku) {
        AccessGuard.requireRole("ADMIN");
        if (sku.getSpuId() != null && spuMapper.selectById(sku.getSpuId()) == null) throw new BizException(ErrorCode.NOT_FOUND);
        sku.setTenantId(AccessGuard.tenantId());
        if (skuMapper.updateById(sku) != 1) throw new BizException(ErrorCode.NOT_FOUND);
    }

    public Map<String, Object> rebuildSearch(long afterId, int size) {
        AccessGuard.requireRole("ADMIN");
        if (afterId < 0 || size < 1 || size > 500) throw new BizException(ErrorCode.PARAM_ERROR);
        List<ProductSpu> products = spuMapper.selectList(new LambdaQueryWrapper<ProductSpu>()
                .gt(ProductSpu::getId, afterId).orderByAsc(ProductSpu::getId).last("LIMIT " + size));
        for (ProductSpu product : products) publishProjection(product, "UPDATE");
        return Map.of("count", products.size(), "nextId", products.isEmpty() ? afterId : products.get(products.size() - 1).getId());
    }

    private void syncToEs(ProductSpu spu, String type) {
        if (applicationEventsEnabled) publishProjection(spu, type);
    }

    private void publishProjection(ProductSpu spu, String type) {
        if (spu == null) throw new BizException(ErrorCode.NOT_FOUND);
        Map<String, Object> data = Map.of("type", type, "product", spu);
        mqSender.send(MqConstants.DB_SYNC_EXCHANGE, "db.sync.product.insert",
                MqMessage.of("product.sync", JSONUtil.toJsonStr(data)));
    }
}
