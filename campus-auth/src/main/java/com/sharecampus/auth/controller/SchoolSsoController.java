package com.sharecampus.auth.controller;

import com.sharecampus.auth.config.SchoolSsoProperties;
import com.sharecampus.auth.service.SchoolSsoService;
import com.sharecampus.common.core.model.Result;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;
import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth/school")
@RequiredArgsConstructor
public class SchoolSsoController {
    private final SchoolSsoService service;
    private final SchoolSsoProperties config;

    @GetMapping("/options")
    public Result<Map<String, Boolean>> options() { return Result.success(Map.of("enabled", config.isEnabled())); }

    @GetMapping("/authorize")
    public Result<Map<String, String>> authorize(HttpServletResponse response) {
        var authorization = service.authorize();
        cookie(response, authorization.browserBinding(), Duration.ofMinutes(5));
        return Result.success(Map.of("url", authorization.url()));
    }

    @PostMapping("/login")
    public Result<Map<String, String>> login(@RequestBody Map<String, String> body,
            @CookieValue(value="school_sso", required=false) String binding, HttpServletResponse response) {
        var tokens = service.login(body.get("code"), body.get("state"), binding);
        cookie(response, "", Duration.ZERO);
        return Result.success(tokens);
    }

    private void cookie(HttpServletResponse response, String value, Duration maxAge) {
        response.addHeader("Set-Cookie", ResponseCookie.from("school_sso", value).httpOnly(true)
                .secure(config.isSecureCookie()).sameSite("Lax").path("/api/v1/auth/school").maxAge(maxAge).build().toString());
    }
}
