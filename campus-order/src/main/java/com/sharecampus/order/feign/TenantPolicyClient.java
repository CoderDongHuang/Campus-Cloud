package com.sharecampus.order.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
@FeignClient(name = "campus-tenant")
public interface TenantPolicyClient {
    @GetMapping("/api/v1/tenant/internal/active")
    Result<java.util.Map<String, Integer>> active();
}
