package com.sharecampus.common.security;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

/** HMAC envelope binding an operation, tenant, timestamp, nonce and raw body. */
public final class IntegrationSignature {
    private IntegrationSignature() {}

    public static String sign(String secret, String scope, String timestamp, String nonce, String body) {
        if (secret == null || secret.length() < 32) throw new IllegalStateException("集成签名密钥至少需要32个字符");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String payload = scope + "\n" + timestamp + "\n" + nonce + "\n" + body + "\n";
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("集成签名计算失败", e);
        }
    }

    public static void verify(String secret, String scope, String timestamp, String nonce, String body, String signature) {
        try {
            long seconds = Long.parseLong(timestamp);
            long now = Instant.now().getEpochSecond();
            if (seconds < now - 300 || seconds > now + 300 || nonce == null || !nonce.matches("[A-Za-z0-9_-]{16,100}")
                    || body == null || signature == null || !signature.matches("[a-fA-F0-9]{64}")) {
                throw new IllegalArgumentException();
            }
            byte[] expected = HexFormat.of().parseHex(sign(secret, scope, timestamp, nonce, body));
            if (!MessageDigest.isEqual(expected, HexFormat.of().parseHex(signature))) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.FORBIDDEN.getCode(), "集成请求签名无效或已过期");
        }
    }
}
