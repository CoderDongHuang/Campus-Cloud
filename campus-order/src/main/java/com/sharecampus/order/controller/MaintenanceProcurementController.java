package com.sharecampus.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.order.entity.MaintenancePurchase;
import com.sharecampus.order.entity.MaintenanceSupplier;
import com.sharecampus.order.service.MaintenanceProcurementService;
import com.sharecampus.order.service.MaintenanceProcurementService.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/order/maintenance/admin")
@RequiredArgsConstructor
public class MaintenanceProcurementController {
    private final MaintenanceProcurementService service;
    record CancelRequest(String reason) {}

    @GetMapping("/suppliers")
    public Result<List<MaintenanceSupplier>> suppliers() { return Result.success(service.suppliers()); }

    @PostMapping("/suppliers")
    public Result<MaintenanceSupplier> createSupplier(@RequestBody SupplierInput request) {
        return Result.success(service.saveSupplier(null, request));
    }

    @PutMapping("/suppliers/{id}")
    public Result<MaintenanceSupplier> updateSupplier(@PathVariable Long id, @RequestBody SupplierInput request) {
        return Result.success(service.saveSupplier(id, request));
    }

    @GetMapping("/purchases")
    public Result<Page<MaintenancePurchase>> purchases(@RequestParam(required = false) String status,
                                                       @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.purchases(status, page));
    }

    @PostMapping("/purchases")
    public Result<MaintenancePurchase> createPurchase(@RequestBody PurchaseInput request) {
        return Result.success(service.create(request));
    }

    @GetMapping("/purchases/{id}")
    public Result<PurchaseDetail> detail(@PathVariable Long id) { return Result.success(service.detail(id)); }

    @PutMapping("/purchases/{id}/receive")
    public Result<MaintenancePurchase> receive(@PathVariable Long id) { return Result.success(service.receive(id)); }

    @PutMapping("/purchases/{id}/cancel")
    public Result<MaintenancePurchase> cancel(@PathVariable Long id, @RequestBody CancelRequest request) {
        return Result.success(service.cancel(id, request.reason()));
    }
}
