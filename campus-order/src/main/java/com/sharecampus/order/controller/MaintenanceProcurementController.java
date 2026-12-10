package com.sharecampus.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.order.entity.MaintenancePurchase;
import com.sharecampus.order.entity.MaintenanceSupplier;
import com.sharecampus.order.entity.MaintenanceContract;
import com.sharecampus.order.entity.MaintenancePurchasePayment;
import com.sharecampus.order.entity.MaintenanceQuote;
import com.sharecampus.order.dto.QuoteComparison;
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
    record QuoteStatusRequest(String status) {}

    @GetMapping("/quotes")
    public Result<Page<MaintenanceQuote>> quotes(@RequestParam(required = false) Long supplierId,
                                                @RequestParam(required = false) Long materialId,
                                                @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.quotes(supplierId, materialId, page));
    }

    @PostMapping("/quotes")
    public Result<MaintenanceQuote> createQuote(@RequestBody QuoteInput request) {
        return Result.success(service.createQuote(request));
    }

    @PutMapping("/quotes/{id}/status")
    public Result<MaintenanceQuote> quoteStatus(@PathVariable Long id, @RequestBody QuoteStatusRequest request) {
        return Result.success(service.quoteStatus(id, request.status()));
    }

    @GetMapping("/quotes/compare")
    public Result<Page<QuoteComparison>> compareQuotes(@RequestParam Long materialId,
                                                      @RequestParam int quantity,
                                                      @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.compareQuotes(materialId, quantity, page));
    }

    @GetMapping("/suppliers/{id}/performance")
    public Result<SupplierPerformance> performance(@PathVariable Long id) { return Result.success(service.performance(id)); }

    @GetMapping("/contracts")
    public Result<Page<MaintenanceContract>> contracts(@RequestParam(required = false) Long supplierId,
                                                       @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.contracts(supplierId, page));
    }

    @PostMapping("/contracts")
    public Result<MaintenanceContract> createContract(@RequestBody ContractInput request) {
        return Result.success(service.saveContract(null, request));
    }

    @PutMapping("/contracts/{id}")
    public Result<MaintenanceContract> updateContract(@PathVariable Long id, @RequestBody ContractInput request) {
        return Result.success(service.saveContract(id, request));
    }

    @GetMapping("/suppliers")
    public Result<List<MaintenanceSupplier>> suppliers() { return Result.success(service.suppliers()); }

    @GetMapping("/suppliers/{id}/reconciliation")
    public Result<SupplierReconciliation> reconciliation(@PathVariable Long id,
                                                         @RequestParam(defaultValue = "ALL") String view,
                                                         @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.reconciliation(id, view, page));
    }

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

    @PostMapping("/purchases/{id}/payments")
    public Result<MaintenancePurchasePayment> recordPayment(@PathVariable Long id, @RequestBody PaymentInput request) {
        return Result.success(service.recordPayment(id, request));
    }

    @PutMapping("/purchases/{id}/receive")
    public Result<MaintenancePurchase> receive(@PathVariable Long id) { return Result.success(service.receive(id)); }

    @PostMapping("/purchases/{id}/receipts")
    public Result<MaintenancePurchase> receiveLines(@PathVariable Long id, @RequestBody ReceiptInput request) {
        return Result.success(service.receiveLines(id, request));
    }

    @PutMapping("/purchases/{id}/cancel")
    public Result<MaintenancePurchase> cancel(@PathVariable Long id, @RequestBody CancelRequest request) {
        return Result.success(service.cancel(id, request.reason()));
    }
}
