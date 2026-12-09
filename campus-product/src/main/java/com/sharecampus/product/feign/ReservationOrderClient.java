package com.sharecampus.product.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
@FeignClient(name = "campus-order")
public interface ReservationOrderClient {
    @GetMapping("/api/v1/order/internal/state/{orderNo}")
    Result<String> state(@PathVariable("orderNo") String orderNo);
}
