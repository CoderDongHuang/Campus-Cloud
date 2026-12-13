package com.sharecampus.payment.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.payment.entity.PayOrder;
import com.sharecampus.payment.entity.PayRefund;
import com.sharecampus.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;
import com.sharecampus.common.security.UserContext;

@RestController
@RequestMapping("/api/v1/payment")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    public record TipInput(Long orderId, BigDecimal amount, String requestId) {}

    @PostMapping("/tips")
    public Result<PayOrder> tip(@RequestBody TipInput input) {
        return Result.success(paymentService.tip(input.orderId(), input.amount(), input.requestId()));
    }

    @GetMapping("/tips")
    public Result<java.util.List<PayOrder>> tips(@RequestParam Long orderId) {
        return Result.success(paymentService.tips(orderId));
    }

    @GetMapping("/worker/tips")
    public Result<Map<String, Object>> receivedTips() {
        return Result.success(paymentService.receivedTipsSummary());
    }

    @GetMapping("/worker/tips/summary")
    public Result<Map<String, Object>> receivedTipsSummary() {
        return Result.success(paymentService.receivedTipsSummary());
    }

    @GetMapping("/admin/tips")
    public Result<java.util.List<PayOrder>> adminTips() {
        return Result.success(paymentService.adminTips());
    }

    @GetMapping("/internal/reconciliation/{orderNo}")
    public Result<Map<String, Object>> reconciliation(@PathVariable String orderNo) {
        return Result.success(paymentService.reconciliationEvidence(orderNo));
    }

    @PostMapping("/pay")
    public Result<PayOrder> pay(@RequestBody Map<String, Object> body) {
        Long orderId = Long.valueOf(body.get("orderId").toString());
        String orderNo = (String) body.get("orderNo");
        BigDecimal amount = new BigDecimal(body.get("amount").toString());
        Long userId = UserContext.currentUserId();
        if (userId == null) throw new com.sharecampus.common.core.exception.BizException(
                com.sharecampus.common.core.exception.ErrorCode.UNAUTHORIZED);
        return Result.success(paymentService.pay(orderId, orderNo, amount, userId));
    }

    @GetMapping("/orders/{orderNo}")
    public Result<PayOrder> query(@PathVariable String orderNo) {
        return Result.success(paymentService.query(orderNo, com.sharecampus.common.security.AccessGuard.userId()));
    }

    @GetMapping("/orders/{orderNo}/launch")
    public Result<Map<String, String>> launch(@PathVariable String orderNo) {
        return Result.success(paymentService.launch(orderNo));
    }

    @PostMapping("/campus/notify")
    public Result<String> campusNotify(@RequestBody String body,
            @RequestHeader("X-School-Timestamp") String timestamp,
            @RequestHeader("X-School-Nonce") String nonce,
            @RequestHeader("X-School-Signature") String signature) {
        paymentService.handleCampusCallback(body, timestamp, nonce, signature);
        return Result.success("OK");
    }

    @PostMapping("/callback/{channel}")
    public Result<String> callback(@PathVariable String channel, @RequestBody Map<String, String> params) {
        paymentService.handleCallback(params.get("tradeNo"), params);
        return Result.success("OK");
    }

    @PostMapping("/internal/refund")
    public Result<PayRefund> refund(@RequestBody Map<String, Object> body) {
        String orderNo = (String) body.get("orderNo");
        BigDecimal amount = new BigDecimal(body.get("amount").toString());
        String reason = (String) body.getOrDefault("reason", "用户申请退款");
        PayRefund refund = paymentService.refund(orderNo, amount, reason);
        return Result.success(refund);
    }
}
