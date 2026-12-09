package com.sharecampus.order.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@FeignClient(name = "campus-product", contextId = "orderResourceClient")
public interface OrderResourceClient {
    @PostMapping("/api/v1/product/internal/reservations")
    Result<Map<String, Object>> reserve(@RequestBody Map<String, String> body);
    @DeleteMapping("/api/v1/product/internal/reservations/{orderNo}")
    Result<Void> release(@PathVariable("orderNo") String orderNo);
}
