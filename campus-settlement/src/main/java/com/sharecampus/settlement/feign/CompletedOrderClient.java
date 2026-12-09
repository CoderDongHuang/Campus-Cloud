package com.sharecampus.settlement.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import java.math.BigDecimal;
import java.util.List;

@FeignClient(name = "campus-order", contextId = "completedOrderClient")
public interface CompletedOrderClient {
    record CompletedOrder(Long orderId, String orderNo, Long workerId, BigDecimal actualAmount, Long categoryId) {}

    @GetMapping("/api/v1/order/internal/completed-tenants")
    Result<List<Long>> tenants();

    @GetMapping("/api/v1/order/internal/completed-orders")
    Result<List<CompletedOrder>> completed(@RequestParam("afterId") long afterId);
}
