package com.sharecampus.user.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.user.mapper.ContactMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/user/internal/contacts")
public class ContactController {
    private final ContactMapper contacts;

    @GetMapping("/{id}")
    public Result<Map<String, Object>> contact(@PathVariable Long id) {
        AccessGuard.userId();
        Map<String, Object> contact = contacts.contact(id);
        if (contact == null) throw new BizException(ErrorCode.USER_NOT_FOUND);
        return Result.success(contact);
    }

    @GetMapping("/search")
    public Result<List<Map<String, Object>>> search(@RequestParam String keyword) {
        AccessGuard.userId();
        if (keyword == null || keyword.trim().length() < 3 || keyword.trim().length() > 50)
            throw new BizException(ErrorCode.PARAM_ERROR);
        return Result.success(contacts.search(keyword.trim()));
    }

    @GetMapping("/students")
    public Result<List<Map<String, Object>>> students(@RequestParam(defaultValue="0") long afterId) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(contacts.students(afterId));
    }
}
