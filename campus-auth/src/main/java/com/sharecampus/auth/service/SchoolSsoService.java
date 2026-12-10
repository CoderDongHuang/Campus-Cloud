package com.sharecampus.auth.service;

import com.sharecampus.auth.config.SchoolSsoProperties;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SchoolSsoService {
    private final SchoolSsoProperties config;
    private final StringRedisTemplate redis;
    private final SchoolIdentityProvider identityProvider;
    private final AuthService auth;

    public record Authorization(String url, String browserBinding) {}

    public Authorization authorize() {
        requireConfigured();
        String state = random();
        String browserBinding = random();
        String verifier = random() + random();
        redis.opsForValue().set("school-sso:state:" + state, browserBinding + ":" + verifier, Duration.ofMinutes(5));
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(verifier));
        String url = UriComponentsBuilder.fromUriString(config.getAuthorizationUri())
                .queryParam("response_type", "code").queryParam("client_id", config.getClientId())
                .queryParam("redirect_uri", config.getRedirectUri()).queryParam("scope", config.getScope())
                .queryParam("state", state).queryParam("code_challenge", challenge)
                .queryParam("code_challenge_method", "S256").build().encode().toUriString();
        return new Authorization(url, browserBinding);
    }

    public Map<String, String> login(String code, String state, String browserBinding) {
        requireConfigured();
        if (code == null || code.isBlank() || code.length() > 4096 || state == null || !state.matches("[a-f0-9]{32}")
                || browserBinding == null || !browserBinding.matches("[a-f0-9]{32}")) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String cached = redis.opsForValue().getAndDelete("school-sso:state:" + state);
        if (cached == null || !cached.startsWith(browserBinding + ":")) throw new BizException(ErrorCode.UNAUTHORIZED);
        String subject = identityProvider.exchange(code, cached.substring(browserBinding.length() + 1));
        return auth.loginBySchool(subject, config.getTenantId());
    }

    private void requireConfigured() {
        if (!config.isEnabled() || config.getTenantId() <= 0 || blank(config.getClientId()) || blank(config.getClientSecret())) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "学校统一身份认证尚未配置");
        }
        for (String endpoint : new String[]{config.getAuthorizationUri(), config.getTokenUri(), config.getUserInfoUri(), config.getRedirectUri()}) {
            if (blank(endpoint) || !"https".equalsIgnoreCase(java.net.URI.create(endpoint).getScheme())) {
                throw new IllegalStateException("学校身份认证端点需要配置HTTPS地址");
            }
        }
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String random() { return java.util.UUID.randomUUID().toString().replace("-", ""); }
    private byte[] sha256(String text) {
        try { return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII)); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
