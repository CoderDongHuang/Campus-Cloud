package com.sharecampus.auth.controller;

import com.sharecampus.auth.service.AuthService;
import com.sharecampus.common.core.model.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 认证接口
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final com.sharecampus.auth.service.AccountService accountService;

    @GetMapping("/profile")
    public Result<Map<String, Object>> profile() { return Result.success(accountService.profile()); }

    @PutMapping("/profile")
    public Result<Void> updateProfile(@RequestBody Map<String, String> body) {
        accountService.updateProfile(body);
        return Result.success();
    }

    @PutMapping("/phone")
    public Result<Void> changePhone(@RequestBody Map<String, String> body) {
        accountService.changePhone(body.get("password"), body.get("phone"), body.get("code"));
        return Result.success();
    }

    @PutMapping("/password")
    public Result<Void> changePassword(@RequestBody Map<String, String> body) {
        accountService.changePassword(body.get("oldPassword"), body.get("newPassword"));
        return Result.success();
    }

    /** 密码登录 */
    @PostMapping("/login")
    public Result<Map<String, String>> loginByPassword(@RequestBody Map<String, String> body) {
        Map<String, String> tokens = authService.loginByPassword(
                body.get("phone"), body.get("password"));
        return Result.success(tokens);
    }

    /** 验证码登录 */
    @PostMapping("/login/sms")
    public Result<Map<String, String>> loginBySms(@RequestBody Map<String, String> body) {
        Map<String, String> tokens = authService.loginBySms(
                body.get("phone"), body.get("code"));
        return Result.success(tokens);
    }

    /** 注册 */
    @PostMapping("/register")
    public Result<Void> register(@RequestBody Map<String, String> body) {
        authService.register(body.get("phone"), body.get("password"), body.get("code"),
                body.getOrDefault("userType", "STUDENT"));
        return Result.success();
    }

    /** 发送验证码 */
    @PostMapping("/sms/send")
    public Result<Map<String, String>> sendSms(@RequestBody Map<String, String> body) {
        return Result.success(authService.sendSmsCode(body.get("phone")));
    }

    /** 刷新 Token */
    @PostMapping("/refresh")
    public Result<Map<String, String>> refresh(@RequestBody Map<String, String> body) {
        return Result.success(authService.refreshToken(body.get("refreshToken")));
    }

    /** 登出 */
    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader("Authorization") String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            authService.logout(authHeader.substring(7));
        }
        return Result.success();
    }
}
