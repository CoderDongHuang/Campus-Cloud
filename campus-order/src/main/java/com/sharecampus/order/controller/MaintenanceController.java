package com.sharecampus.order.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.service.MaintenanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/order/maintenance")
@RequiredArgsConstructor
public class MaintenanceController {
    private final MaintenanceService service;
    record CreateRequest(String requestId, Long spaceId, Long assetId, String title, String description, String priority) {}
    record QuoteRequest(BigDecimal amount) {}
    record AssignRequest(Long workerId) {}
    record CheckinRequest(String note, String photo) {}
    record CompleteRequest(String result, String beforePhotos, String afterPhotos, Integer laborMinutes) {}
    record ConfirmRequest(boolean accepted, String remark) {}
    record MaterialRequest(String materialCode, String name, String unit) {}
    record StockRequest(String operationId, Integer quantity, String note, BigDecimal unitCost) {}
    record ConsumeMaterialRequest(String operationId, Long materialId, Integer quantity, String note) {}

    @GetMapping("/materials")
    public Result<List<MaintenanceMaterial>> materials() {
        return Result.success(service.materials());
    }

    @PostMapping("/admin/materials")
    public Result<MaintenanceMaterial> createMaterial(@RequestBody MaterialRequest request) {
        return Result.success(service.createMaterial(request.materialCode(), request.name(), request.unit()));
    }

    @GetMapping("/admin/materials/{id}/history")
    public Result<List<MaintenanceMaterialLog>> materialHistory(@PathVariable Long id,
                                                               @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.materialHistory(id, page));
    }

    @GetMapping("/admin/materials/{id}/cost")
    public Result<MaintenanceService.MaterialCost> materialCost(@PathVariable Long id) {
        return Result.success(service.materialCost(id));
    }

    @PutMapping("/admin/materials/{id}/stock")
    public Result<MaintenanceMaterial> restockMaterial(@PathVariable Long id, @RequestBody StockRequest request) {
        return Result.success(service.restockMaterial(id, request.operationId(), request.quantity(), request.note(), request.unitCost()));
    }

    @PostMapping("/worker/{id}/materials")
    public Result<MaintenanceMaterial> consumeMaterial(@PathVariable Long id, @RequestBody ConsumeMaterialRequest request) {
        return Result.success(service.consumeMaterial(id, request.operationId(), request.materialId(),
                request.quantity(), request.note()));
    }

    @PostMapping("/worker/{id}/materials/return")
    public Result<MaintenanceMaterial> returnMaterial(@PathVariable Long id, @RequestBody ConsumeMaterialRequest request) {
        return Result.success(service.returnMaterial(id, request.operationId(), request.materialId(),
                request.quantity(), request.note()));
    }

    @GetMapping("/spaces")
    public Result<List<MaintenanceSpace>> spaces(@RequestParam(required = false) Long parentId) {
        return Result.success(service.spaces(parentId));
    }

    @PostMapping("/admin/spaces")
    public Result<MaintenanceSpace> saveSpace(@RequestBody MaintenanceSpace space) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.saveSpace(space));
    }

    @GetMapping("/assets")
    public Result<List<CampusAsset>> assets(@RequestParam(required = false) Long spaceId) {
        return Result.success(service.assets(spaceId));
    }

    @GetMapping("/admin/assets/{assetId}/history")
    public Result<List<MaintenanceRequest>> assetHistory(@PathVariable Long assetId) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.assetHistory(assetId));
    }

    @PostMapping("/admin/assets")
    public Result<CampusAsset> saveAsset(@RequestBody CampusAsset asset) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.saveAsset(asset));
    }

    @GetMapping("/admin/sla")
    public Result<List<MaintenanceSlaPolicy>> policies() {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.policies());
    }

    @PostMapping("/admin/sla")
    public Result<MaintenanceSlaPolicy> savePolicy(@RequestBody MaintenanceSlaPolicy policy) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.savePolicy(policy));
    }

    @PostMapping
    public Result<MaintenanceRequest> create(@RequestBody CreateRequest request) {
        return Result.success(service.create(request.requestId(), request.spaceId(), request.assetId(),
                request.title(), request.description(), request.priority()));
    }

    @GetMapping
    public Result<List<MaintenanceRequest>> list(@RequestParam(required = false) String status,
                                                 @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.list(status, page));
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.success(service.detail(id));
    }

    @PutMapping("/admin/{id}/quote")
    public Result<Void> quote(@PathVariable Long id, @RequestBody QuoteRequest request) {
        service.quote(id, request.amount());
        return Result.success();
    }

    @PutMapping("/{id}/simulate-payment")
    public Result<Void> simulatePayment(@PathVariable Long id) {
        service.simulatePayment(id);
        return Result.success();
    }

    @PutMapping("/admin/{id}/assign")
    public Result<Void> assign(@PathVariable Long id, @RequestBody AssignRequest request) {
        service.assign(id, request.workerId());
        return Result.success();
    }

    @PutMapping("/worker/{id}/accept")
    public Result<Void> accept(@PathVariable Long id) {
        service.accept(id);
        return Result.success();
    }

    @PutMapping("/worker/{id}/checkin")
    public Result<Void> checkin(@PathVariable Long id, @RequestBody CheckinRequest request) {
        service.checkin(id, request.note(), request.photo());
        return Result.success();
    }

    @PutMapping("/worker/{id}/complete")
    public Result<Void> complete(@PathVariable Long id, @RequestBody CompleteRequest request) {
        service.complete(id, request.result(), request.beforePhotos(), request.afterPhotos(), request.laborMinutes());
        return Result.success();
    }

    @PutMapping("/{id}/confirm")
    public Result<Void> confirm(@PathVariable Long id, @RequestBody ConfirmRequest request) {
        service.confirm(id, request.accepted(), request.remark());
        return Result.success();
    }

    @PostMapping("/admin/escalate")
    public Result<Integer> escalate() {
        return Result.success(service.escalate());
    }
}
