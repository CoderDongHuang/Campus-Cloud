package com.sharecampus.im.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@FeignClient(name = "campus-order")
public interface OrderAccessClient {
    @GetMapping("/api/v1/order/maintenance/{id}")
    Result<Map<String, Object>> maintenance(@PathVariable("id") Long id);
    @GetMapping("/api/v1/order/orders/{orderNo}")
    Result<Map<String, Object>> detail(@PathVariable("orderNo") String orderNo);
    @GetMapping("/api/v1/order/internal/review/{orderId}")
    Result<Map<String, Object>> reviewInfo(@PathVariable("orderId") Long orderId);
}
