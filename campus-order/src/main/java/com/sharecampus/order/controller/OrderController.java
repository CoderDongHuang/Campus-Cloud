package com.sharecampus.order.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.UserContext;

@RestController
@RequestMapping("/api/v1/order")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final HttpServletRequest request;

    @GetMapping("/internal/completed-tenants")
    public Result<List<Long>> completedTenants() {
        return Result.success(orderService.completedTenants());
    }

    @GetMapping("/internal/completed-orders")
    public Result<List<Map<String, Object>>> completedOrders(@RequestParam(defaultValue = "0") long afterId) {
        return Result.success(orderService.completedOrders(afterId));
    }

    private Long userId() {
        String uid = request.getHeader("X-User-Id");
        if (uid == null || uid.isEmpty() || "null".equals(uid)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return Long.valueOf(uid);
    }
    private Long tenantId() {
        String tid = request.getHeader("X-Tenant-Id");
        return tid != null && !tid.isEmpty() && !"null".equals(tid) ? Long.valueOf(tid) : 0L;
    }

    @PostMapping("/orders")
    public Result<Order> create(@RequestBody Order order) {
        return Result.success(orderService.createOrder(order, userId(), tenantId()));
    }

    @GetMapping("/orders/{orderNo}")
    public Result<Map<String, Object>> detail(@PathVariable String orderNo) {
        return Result.success(orderService.detail(orderNo, userId(), UserContext.get().getUserType()));
    }

    @GetMapping("/internal/payment/{orderNo}")
    public Result<Map<String, Object>> paymentInfo(@PathVariable String orderNo) {
        return Result.success(orderService.paymentInfo(orderNo, userId()));
    }

    @GetMapping("/orders")
    public Result<List<Order>> myOrders(@RequestParam(required = false) String status,
                                        @RequestParam(defaultValue = "1") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return Result.success(orderService.myOrders(status, page, size, userId()));
    }

    @PutMapping("/orders/{orderNo}/confirm")
    public Result<Void> confirm(@PathVariable String orderNo) {
        orderService.confirm(orderNo, userId());
        return Result.success();
    }

    @GetMapping("/worker/orders")
    public Result<List<Order>> workOrders(@RequestParam(defaultValue = "false") boolean pool,
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        requireRole("WORKER");
        return Result.success(orderService.workOrders(pool, status, page, size, userId()));
    }

    @GetMapping("/admin/orders")
    public Result<List<Order>> adminOrders(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        requireRole("ADMIN");
        return Result.success(orderService.adminOrders(status, page, size));
    }

    @GetMapping("/internal/state/{orderNo}")
    public Result<String> resourceState(@PathVariable String orderNo) {
        return Result.success(orderService.expireAndState(orderNo));
    }

    @GetMapping("/internal/review/{orderId}")
    public Result<Order> reviewInfo(@PathVariable Long orderId) {
        return Result.success(orderService.reviewInfo(orderId, userId()));
    }

    @PutMapping("/orders/{orderNo}/cancel")
    public Result<Void> cancel(@PathVariable String orderNo, @RequestBody Map<String, String> body) {
        orderService.cancel(orderNo, body.getOrDefault("reason", "用户取消"), userId());
        return Result.success();
    }

    @PutMapping("/orders/{orderNo}/refund")
    public Result<Void> refund(@PathVariable String orderNo) { orderService.applyRefund(orderNo, userId()); return Result.success(); }

    // ===== 退款审核（运营端） =====
    @GetMapping("/admin/refunds")
    public Result<java.util.List<com.sharecampus.order.entity.OrderRefund>> pendingRefunds() {
        requireRole("ADMIN");
        return Result.success(orderService.pendingRefunds());
    }

    @PutMapping("/admin/refunds/{refundId}/approve")
    public Result<Void> approveRefund(@PathVariable Long refundId) {
        requireRole("ADMIN");
        orderService.approveRefund(refundId);
        return Result.success();
    }

    @PutMapping("/admin/orders/{orderNo}/assign")
    public Result<Void> assign(@PathVariable String orderNo, @RequestBody Map<String, String> body) {
        requireRole("ADMIN");
        orderService.assign(orderNo, Long.valueOf(body.get("workerId")), body.get("reason"));
        return Result.success();
    }

    @PutMapping("/worker/orders/{orderNo}/decline")
    public Result<Void> decline(@PathVariable String orderNo, @RequestBody Map<String, String> body) {
        requireRole("WORKER");
        orderService.decline(orderNo, userId(), body.get("reason"));
        return Result.success();
    }

    @PutMapping("/worker/orders/{orderNo}/accept")
    public Result<Void> accept(@PathVariable String orderNo) { requireRole("WORKER"); orderService.accept(orderNo, userId()); return Result.success(); }

    @PutMapping("/worker/orders/{orderNo}/complete")
    public Result<Void> complete(@PathVariable String orderNo) { requireRole("WORKER"); orderService.complete(orderNo, userId()); return Result.success(); }

    private void requireRole(String role) {
        if (UserContext.get() == null || !role.equals(UserContext.get().getUserType())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }

    @GetMapping("/stats/tenant-today")
    public Result<Long> tenantToday(@RequestParam Long tenantId) {
        requireRole("ADMIN");
        long currentTenant = com.sharecampus.common.security.AccessGuard.tenantId();
        if (currentTenant != 0 && !java.util.Objects.equals(tenantId, currentTenant)) throw new BizException(ErrorCode.FORBIDDEN);
        return Result.success(orderService.todayOrderCount(tenantId));
    }

    @GetMapping("/stats/today")
    public Result<Map<String, Object>> todayStats() { requireRole("ADMIN"); return Result.success(orderService.todayStats()); }

    @GetMapping("/stats/trend")
    public Result<Map<String, Object>> trend(@RequestParam(defaultValue = "week") String period) { requireRole("ADMIN"); return Result.success(orderService.trend(period)); }

    @GetMapping("/stats/worker-ranking")
    public Result<java.util.List<java.util.Map<String, Object>>> workerRanking() {
        requireRole("ADMIN");
        return Result.success(orderService.workerRanking());
    }
}
