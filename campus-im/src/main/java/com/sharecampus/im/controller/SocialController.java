package com.sharecampus.im.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.im.service.SocialService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/im")
@RequiredArgsConstructor
public class SocialController {
    private final SocialService social;
    record GroupInput(String name, List<Long> members, String requestId) {}
    record GroupAction(Long target, String name) {}

    @GetMapping("/people")
    public Result<?> search(@RequestParam String keyword) { return Result.success(social.search(keyword)); }
    @GetMapping("/friends")
    public Result<?> friends() { return Result.success(social.friends()); }
    @GetMapping("/friend-requests")
    public Result<?> requests() { return Result.success(social.requests()); }
    @PostMapping("/friends/{id}/request")
    public Result<?> request(@PathVariable Long id) { return Result.success(social.request(id)); }
    @PutMapping("/friends/{id}/decision")
    public Result<?> decide(@PathVariable Long id, @RequestParam boolean accepted) { return Result.success(social.decide(id, accepted)); }
    @PostMapping("/groups")
    public Result<?> group(@RequestBody GroupInput input) { return Result.success(social.createGroup(input.name(), input.members(), input.requestId())); }
    @PostMapping("/groups/{session}/{action}")
    public Result<?> action(@PathVariable String session, @PathVariable String action, @RequestBody(required=false) GroupAction input) {
        social.groupAction(session, action, input == null ? null : input.target(), input == null ? null : input.name());
        return Result.success();
    }
    @PostMapping("/invitations")
    public Result<?> invite(@RequestParam(required=false) String session) { return Result.success(social.invite(session)); }
    @GetMapping("/invitations/{token}")
    public Result<?> resolve(@PathVariable String token) { return Result.success(social.resolve(token, false)); }
    @PostMapping("/invitations/{token}/join")
    public Result<?> join(@PathVariable String token) { return Result.success(social.resolve(token, true)); }
}
