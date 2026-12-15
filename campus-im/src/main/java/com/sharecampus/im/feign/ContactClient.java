package com.sharecampus.im.feign;

import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@FeignClient(name="campus-user")
public interface ContactClient {
    @GetMapping("/api/v1/user/internal/contacts/{id}")
    Result<Map<String, Object>> contact(@PathVariable("id") Long id);
    @GetMapping("/api/v1/user/internal/contacts/search")
    Result<List<Map<String, Object>>> search(@RequestParam("keyword") String keyword);
    @GetMapping("/api/v1/user/internal/contacts/students")
    Result<List<Map<String, Object>>> students(@RequestParam("afterId") long afterId);
}
