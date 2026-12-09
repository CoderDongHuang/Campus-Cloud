package com.sharecampus.settlement.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.Map;

@FeignClient(name = "campus-payment")
public interface PaymentReconciliationClient {
    @GetMapping("/api/v1/payment/internal/reconciliation/{orderNo}")
    Result<Map<String, Object>> evidence(@PathVariable("orderNo") String orderNo);
}
