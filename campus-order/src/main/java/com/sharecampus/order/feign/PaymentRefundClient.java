package com.sharecampus.order.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@FeignClient(name = "campus-payment")
public interface PaymentRefundClient {
    @PostMapping("/api/v1/payment/internal/refund")
    Result<Map<String, Object>> refund(@RequestBody Map<String, Object> body);
}
