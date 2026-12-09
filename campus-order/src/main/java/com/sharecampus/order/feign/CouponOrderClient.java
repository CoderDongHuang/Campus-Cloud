package com.sharecampus.order.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.Map;
@FeignClient(name = "campus-coupon")
public interface CouponOrderClient {
    @PostMapping("/api/v1/coupon/internal/lock")
    Result<BigDecimal> lock(@RequestBody Map<String, String> body);
    @DeleteMapping("/api/v1/coupon/internal/locks/{orderNo}")
    Result<Void> release(@PathVariable("orderNo") String orderNo);
}
