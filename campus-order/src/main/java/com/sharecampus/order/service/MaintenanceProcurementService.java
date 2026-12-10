package com.sharecampus.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.order.OrderIdGenerator;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MaintenanceProcurementService {
    private final MaintenanceSupplierMapper suppliers;
    private final MaintenancePurchaseMapper purchases;
    private final MaintenancePurchaseItemMapper items;
    private final MaintenanceMaterialMapper materials;
    private final MaintenanceService maintenance;
    private final OrderIdGenerator ids;

    public record SupplierInput(String supplierCode, String name, String contactName, String contactPhone,
                                String serviceScope, String status) {}
    public record PurchaseLine(Long materialId, Integer quantity, BigDecimal unitPrice) {}
    public record PurchaseInput(String requestId, Long supplierId, String note, List<PurchaseLine> lines) {}
    public record PurchaseDetail(MaintenancePurchase purchase, List<MaintenancePurchaseItem> items) {}

    public List<MaintenanceSupplier> suppliers() {
        AccessGuard.requireRole("ADMIN");
        return suppliers.selectList(new LambdaQueryWrapper<MaintenanceSupplier>()
                .orderByAsc(MaintenanceSupplier::getSupplierCode));
    }

    @Transactional
    public MaintenanceSupplier saveSupplier(Long id, SupplierInput input) {
        AccessGuard.requireRole("ADMIN");
        requireText(input.supplierCode(), 64);
        requireText(input.name(), 120);
        requireText(input.contactName(), 64);
        requireText(input.contactPhone(), 32);
        if (!input.contactPhone().matches("[0-9+() -]{5,32}")
                || input.serviceScope() != null && input.serviceScope().length() > 500
                || !("ACTIVE".equals(input.status()) || "DISABLED".equals(input.status()))) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceSupplier supplier = id == null ? new MaintenanceSupplier() : lockSupplier(id);
        supplier.setSupplierCode(input.supplierCode().trim());
        supplier.setName(input.name().trim());
        supplier.setContactName(input.contactName().trim());
        supplier.setContactPhone(input.contactPhone().trim());
        supplier.setServiceScope(input.serviceScope());
        supplier.setStatus(input.status());
        try {
            if (id == null) {
                supplier.setId(ids.nextId());
                suppliers.insert(supplier);
            } else {
                suppliers.updateById(supplier);
            }
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR, "供应商编号已存在");
        }
        return supplier;
    }

    public Page<MaintenancePurchase> purchases(String status, int page) {
        AccessGuard.requireRole("ADMIN");
        if (page < 1 || page > 10000 || status != null && !status.isBlank()
                && !List.of("OPEN", "RECEIVED", "CANCELLED").contains(status)) throw new BizException(ErrorCode.PARAM_ERROR);
        return purchases.selectPage(new Page<>(page, 20), new LambdaQueryWrapper<MaintenancePurchase>()
                .eq(status != null && !status.isBlank(), MaintenancePurchase::getStatus, status)
                .orderByDesc(MaintenancePurchase::getId));
    }

    @Transactional(readOnly = true)
    public PurchaseDetail detail(Long id) {
        AccessGuard.requireRole("ADMIN");
        MaintenancePurchase purchase = purchases.selectById(id);
        if (purchase == null) throw new BizException(ErrorCode.NOT_FOUND);
        return new PurchaseDetail(purchase, purchaseItems(id));
    }

    @Transactional
    public MaintenancePurchase create(PurchaseInput input) {
        AccessGuard.requireRole("ADMIN");
        requireText(input.requestId(), 64);
        if (!input.requestId().matches("[a-zA-Z0-9-]{16,64}") || input.lines() == null || input.lines().isEmpty()
                || input.lines().size() > 100 || input.note() != null && input.note().length() > 500)
            throw new BizException(ErrorCode.PARAM_ERROR);
        Set<Long> materialIds = new HashSet<>();
        for (PurchaseLine line : input.lines()) {
            if (line == null || line.materialId() == null || !materialIds.add(line.materialId())
                    || line.quantity() == null || line.quantity() < 1 || line.quantity() > 10000
                    || line.unitPrice() == null || line.unitPrice().signum() < 0
                    || line.unitPrice().compareTo(new BigDecimal("999999.99")) > 0
                    || line.unitPrice().stripTrailingZeros().scale() > 2) throw new BizException(ErrorCode.PARAM_ERROR);
        }
        // 同一供应商的重复创建请求在锁后读取，避免并发重试创建两张采购单。
        MaintenanceSupplier supplier = lockSupplier(input.supplierId());
        MaintenancePurchase existing = purchases.selectOne(new LambdaQueryWrapper<MaintenancePurchase>()
                .eq(MaintenancePurchase::getRequestId, input.requestId()));
        if (existing != null) {
            requireSamePurchase(existing, input);
            return existing;
        }
        if (!"ACTIVE".equals(supplier.getStatus())) throw new BizException(ErrorCode.PARAM_ERROR, "供应商已停用");
        MaintenancePurchase purchase = new MaintenancePurchase();
        purchase.setId(ids.nextId());
        purchase.setPurchaseNo("PO" + purchase.getId());
        purchase.setRequestId(input.requestId());
        purchase.setCreatorId(AccessGuard.userId());
        purchase.setSupplierId(supplier.getId());
        purchase.setSupplierCode(supplier.getSupplierCode());
        purchase.setSupplierName(supplier.getName());
        purchase.setNote(input.note());
        purchase.setStatus("OPEN");
        List<MaintenancePurchaseItem> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseLine line : input.lines()) {
            MaintenanceMaterial material = materials.selectById(line.materialId());
            if (material == null || !"ACTIVE".equals(material.getStatus())) throw new BizException(ErrorCode.NOT_FOUND);
            MaintenancePurchaseItem item = new MaintenancePurchaseItem();
            item.setId(ids.nextId());
            item.setPurchaseId(purchase.getId());
            item.setMaterialId(material.getId());
            item.setMaterialCode(material.getMaterialCode());
            item.setMaterialName(material.getName());
            item.setUnit(material.getUnit());
            item.setQuantity(line.quantity());
            item.setUnitPrice(line.unitPrice().setScale(2));
            item.setLineAmount(item.getUnitPrice().multiply(BigDecimal.valueOf(line.quantity())));
            item.setStockOperationId("purchase-stock-" + item.getId());
            total = total.add(item.getLineAmount());
            lines.add(item);
        }
        purchase.setTotalAmount(total);
        try {
            purchases.insert(purchase);
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR, "采购请求编号已被其他请求使用");
        }
        for (MaintenancePurchaseItem item : lines) items.insert(item);
        return purchase;
    }

    @Transactional
    public MaintenancePurchase receive(Long id) {
        AccessGuard.requireRole("ADMIN");
        MaintenancePurchase purchase = lockPurchase(id);
        if ("RECEIVED".equals(purchase.getStatus())) return purchase;
        if (!"OPEN".equals(purchase.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        // 统一按材料编号加锁，避免不同采购单多材料验收入库时出现相反锁序。
        List<MaintenancePurchaseItem> lines = purchaseItems(id);
        lines.sort(Comparator.comparing(MaintenancePurchaseItem::getMaterialId));
        for (MaintenancePurchaseItem item : lines) {
            maintenance.restockMaterial(item.getMaterialId(), item.getStockOperationId(), item.getQuantity(),
                    "采购入库 " + purchase.getPurchaseNo());
        }
        purchase.setStatus("RECEIVED");
        purchase.setReceiverId(AccessGuard.userId());
        purchase.setReceivedAt(LocalDateTime.now());
        purchases.updateById(purchase);
        return purchase;
    }

    @Transactional
    public MaintenancePurchase cancel(Long id, String reason) {
        AccessGuard.requireRole("ADMIN");
        requireText(reason, 500);
        MaintenancePurchase purchase = lockPurchase(id);
        if ("CANCELLED".equals(purchase.getStatus())) {
            if (!Objects.equals(purchase.getCancelReason(), reason)) throw new BizException(ErrorCode.PARAM_ERROR);
            return purchase;
        }
        if (!"OPEN".equals(purchase.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        purchase.setStatus("CANCELLED");
        purchase.setCancelReason(reason);
        purchase.setCancelledBy(AccessGuard.userId());
        purchase.setCancelledAt(LocalDateTime.now());
        purchases.updateById(purchase);
        return purchase;
    }

    private void requireSamePurchase(MaintenancePurchase existing, PurchaseInput input) {
        if (!Objects.equals(existing.getCreatorId(), AccessGuard.userId())
                || !Objects.equals(existing.getSupplierId(), input.supplierId())
                || !Objects.equals(existing.getNote(), input.note())) throw new BizException(ErrorCode.PARAM_ERROR);
        List<MaintenancePurchaseItem> saved = purchaseItems(existing.getId());
        Map<Long, PurchaseLine> requested = new HashMap<>();
        input.lines().forEach(line -> requested.put(line.materialId(), line));
        if (saved.size() != requested.size()) throw new BizException(ErrorCode.PARAM_ERROR);
        for (MaintenancePurchaseItem item : saved) {
            PurchaseLine line = requested.get(item.getMaterialId());
            if (line == null || !Objects.equals(item.getQuantity(), line.quantity())
                    || item.getUnitPrice().compareTo(line.unitPrice()) != 0) throw new BizException(ErrorCode.PARAM_ERROR);
        }
    }

    private List<MaintenancePurchaseItem> purchaseItems(Long purchaseId) {
        return items.selectList(new LambdaQueryWrapper<MaintenancePurchaseItem>()
                .eq(MaintenancePurchaseItem::getPurchaseId, purchaseId).orderByAsc(MaintenancePurchaseItem::getId));
    }

    private MaintenancePurchase lockPurchase(Long id) {
        MaintenancePurchase purchase = purchases.selectOne(new LambdaQueryWrapper<MaintenancePurchase>()
                .eq(MaintenancePurchase::getId, id).last("FOR UPDATE"));
        if (purchase == null) throw new BizException(ErrorCode.NOT_FOUND);
        return purchase;
    }

    private MaintenanceSupplier lockSupplier(Long id) {
        if (id == null) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceSupplier supplier = suppliers.selectOne(new LambdaQueryWrapper<MaintenanceSupplier>()
                .eq(MaintenanceSupplier::getId, id).last("FOR UPDATE"));
        if (supplier == null) throw new BizException(ErrorCode.NOT_FOUND);
        return supplier;
    }

    private void requireText(String value, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) throw new BizException(ErrorCode.PARAM_ERROR);
    }
}
