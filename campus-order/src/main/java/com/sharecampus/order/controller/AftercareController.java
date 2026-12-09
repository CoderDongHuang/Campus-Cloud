package com.sharecampus.order.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.order.entity.AftercareCase;
import com.sharecampus.order.service.AftercareService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/order/aftercare")
@RequiredArgsConstructor
public class AftercareController {
    private final AftercareService service;
    record CreateRequest(String orderNo, String type, String reason, String requestId) {}
    record ActionRequest(String action, String remark, Long workerId) {}

    @PostMapping
    public Result<AftercareCase> create(@RequestBody CreateRequest request) {
        return Result.success(service.create(request.orderNo(), request.type(), request.reason(), request.requestId()));
    }

    @GetMapping
    public Result<List<AftercareCase>> list(@RequestParam(required = false) String orderNo,
                                          @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.list(orderNo, page));
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) { return Result.success(service.detail(id)); }

    @PutMapping("/{id}")
    public Result<Void> handle(@PathVariable Long id, @RequestBody ActionRequest request) {
        service.handle(id, request.action(), request.remark(), request.workerId());
        return Result.success();
    }
}
