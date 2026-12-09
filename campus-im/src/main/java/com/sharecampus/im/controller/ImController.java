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
