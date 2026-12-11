package com.sharecampus.order.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@FeignClient(name = "campus-user")
public interface UserOrderClient {
    @GetMapping("/api/v1/user/internal/contacts/{id}")
    Result<Map<String, Object>> contact(@PathVariable("id") Long id);
    @GetMapping("/api/v1/user/internal/workers/{id}/eligible")
    Result<Void> workerEligible(@PathVariable("id") Long id);

    @GetMapping("/api/v1/user/internal/address/{id}")
    Result<Map<String, Object>> address(@PathVariable("id") Long id);
}
