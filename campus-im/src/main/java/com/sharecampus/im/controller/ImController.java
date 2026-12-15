package com.sharecampus.im.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.im.entity.ImMessage;
import com.sharecampus.im.service.ImService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/im")
@RequiredArgsConstructor
public class ImController {

    private final ImService imService;

    @GetMapping("/sessions")
    public Result<List<java.util.Map<String, Object>>> sessions(@RequestParam(defaultValue="1") int page,
                                                               @RequestParam(defaultValue="30") int size) {
        return Result.success(imService.sessions(page, size));
    }

    @PostMapping("/sessions/{sessionId}")
    public Result<java.util.Map<String, Object>> open(@PathVariable String sessionId) {
        return Result.success(imService.open(sessionId));
    }

    @GetMapping("/sessions/{sessionId}")
    public Result<java.util.Map<String, Object>> session(@PathVariable String sessionId) {
        return Result.success(imService.sessionInfo(sessionId));
    }

    @PutMapping("/sessions/{sessionId}/pin")
    public Result<Void> pin(@PathVariable String sessionId, @RequestParam boolean pinned) {
        imService.pin(sessionId, pinned);
        return Result.success();
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> hide(@PathVariable String sessionId) {
        imService.hide(sessionId);
        return Result.success();
    }

    @PostMapping("/sessions/{sessionId}/support/{action}")
    public Result<java.util.Map<String, Object>> support(@PathVariable String sessionId, @PathVariable String action,
                                                         @RequestBody(required = false) java.util.Map<String, Object> body) {
        return Result.success(imService.supportAction(sessionId, action, body));
    }

    @PutMapping("/sessions/{sessionId}/preferences")
    public Result<Void> configure(@PathVariable String sessionId, @RequestBody java.util.Map<String, Object> body) {
        imService.configure(sessionId, body);
        return Result.success();
    }
    @PostMapping("/sessions/{sessionId}/clear")
    public Result<Void> clear(@PathVariable String sessionId) {
        imService.clear(sessionId);
        return Result.success();
    }
    record Report(String reason, String requestId) {}
    @PostMapping("/sessions/{sessionId}/report")
    public Result<Void> report(@PathVariable String sessionId, @RequestBody Report body) {
        imService.report(sessionId, body.reason(), body.requestId());
        return Result.success();
    }
    @GetMapping("/sessions/{sessionId}/search")
    public Result<?> search(@PathVariable String sessionId, @RequestParam String keyword,
                            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="50") int size) {
        return Result.success(imService.searchMessages(sessionId, page, size, keyword));
    }

    @GetMapping("/admin/reports")
    public Result<?> reports(@RequestParam(defaultValue="1") int page) { return Result.success(imService.reports(page)); }
    @PutMapping("/admin/reports/{id}/resolve")
    public Result<?> resolve(@PathVariable String id) { imService.resolveReport(id); return Result.success(); }

    @GetMapping("/admin/students")
    public Result<List<java.util.Map<String, Object>>> students(@RequestParam(defaultValue="0") long afterId) {
        return Result.success(imService.students(afterId));
    }

    @PostMapping("/admin/students/{studentId}/contact")
    public Result<java.util.Map<String, Object>> contactStudent(@PathVariable Long studentId) {
        return Result.success(imService.contactStudent(studentId));
    }

    @PostMapping("/messages/{sessionId}")
    public Result<ImMessage> send(@PathVariable String sessionId, @RequestBody ImMessage message) {
        message.setSessionId(sessionId);
        return Result.success(imService.saveMessage(message));
    }

    @PutMapping("/messages/{sessionId}/read")
    public Result<Void> read(@PathVariable String sessionId) {
        imService.acknowledge(sessionId);
        return Result.success();
    }

    @GetMapping("/unread")
    public Result<Long> unread() { return Result.success(imService.unread()); }

    @GetMapping("/messages/{sessionId}")
    public Result<List<ImMessage>> messages(@PathVariable String sessionId,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "50") int size) {
        return Result.success(imService.getMessages(sessionId, page, size));
    }

    @GetMapping("/offline-messages")
    public Result<List<String>> offline(@RequestHeader("X-User-Id") Long userId) {
        return Result.success(imService.pullOffline(userId));
    }
}
