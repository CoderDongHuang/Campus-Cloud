package com.sharecampus.order.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.Map;

@FeignClient("campus-product")
public interface ProductOrderClient {
    @GetMapping("/api/v1/product/spu/{id}")
    Result<Map<String, Object>> detail(@PathVariable("id") Long id,
            @RequestHeader("X-Gateway-Key") String gatewayKey);
}
