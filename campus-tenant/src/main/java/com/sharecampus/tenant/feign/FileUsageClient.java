package com.sharecampus.tenant.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.Map;

@FeignClient(name = "campus-file")
public interface FileUsageClient {
    @GetMapping("/api/v1/file/internal/usage")
    Result<Map<String, Object>> usage(@RequestParam("tenantId") Long tenantId);
}
