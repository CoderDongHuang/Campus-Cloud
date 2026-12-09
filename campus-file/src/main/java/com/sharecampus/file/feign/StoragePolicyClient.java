package com.sharecampus.file.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.Map;

@FeignClient(name = "campus-tenant")
public interface StoragePolicyClient {
    @GetMapping("/api/v1/tenant/internal/active")
    Result<Map<String, Integer>> active();
}
