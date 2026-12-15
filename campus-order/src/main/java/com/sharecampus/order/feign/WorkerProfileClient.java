package com.sharecampus.order.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.Map;

@FeignClient(name = "campus-auth")
public interface WorkerProfileClient {
    @GetMapping("/api/v1/auth/profile")
    Result<Map<String, Object>> profile();
}
