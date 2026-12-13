package com.sharecampus.payment.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.Map;

@FeignClient("campus-order")
public interface OrderPaymentClient {
    @GetMapping("/api/v1/order/internal/review/{orderId}")
    Result<Map<String, Object>> reviewInfo(@PathVariable("orderId") Long orderId,
            @RequestHeader("X-Gateway-Key") String gatewayKey,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Type") String userType);
    @GetMapping("/api/v1/order/internal/payment/{orderNo}")
    Result<Map<String, Object>> paymentInfo(@PathVariable("orderNo") String orderNo,
            @RequestHeader("X-Gateway-Key") String gatewayKey,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Type") String userType);
}
