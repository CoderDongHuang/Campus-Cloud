package com.sharecampus.user.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.user.entity.SchoolPersonProfile;
import com.sharecampus.user.service.SchoolRosterSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class SchoolIntegrationController {
    private final SchoolRosterSyncService rosterSyncService;

    @PostMapping("/admin/school/roster/sync")
    public Result<Map<String, Integer>> syncRoster(
            @RequestHeader("X-School-Timestamp") String timestamp,
            @RequestHeader("X-School-Nonce") String nonce,
            @RequestHeader("X-School-Signature") String signature,
            @RequestBody String body) {
        return Result.success(Map.of("accepted", rosterSyncService.sync(timestamp, nonce, signature, body)));
    }

    @GetMapping("/school/profile")
    public Result<SchoolPersonProfile> mine() { return Result.success(rosterSyncService.mine()); }

    @GetMapping("/admin/school/profiles")
    public Result<List<SchoolPersonProfile>> profiles(@RequestParam(defaultValue="1") int page,
                                                     @RequestParam(defaultValue="50") int size) {
        return Result.success(rosterSyncService.list(page, size));
    }
}
