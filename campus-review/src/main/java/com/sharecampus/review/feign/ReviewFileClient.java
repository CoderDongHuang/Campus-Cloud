package com.sharecampus.review.feign;
import com.sharecampus.common.core.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
@FeignClient(name = "campus-file")
public interface ReviewFileClient {
    @PostMapping(value = "/api/v1/file/upload", consumes = "multipart/form-data")
    Result<String> upload(@RequestPart("file") MultipartFile file);
}
