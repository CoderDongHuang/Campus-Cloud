package com.sharecampus.common.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Signed JSON protocol used by the deployable school payment and messaging adapters. */
public class SchoolAdapterClient {
    private final String secret;
    private final ObjectMapper json;
    private final RestClient http;

    public SchoolAdapterClient(String baseUrl, String secret, ObjectMapper json) {
        this(baseUrl, secret, json, defaultBuilder());
    }

    public SchoolAdapterClient(String baseUrl, String secret, ObjectMapper json, RestClient.Builder builder) {
        URI uri = URI.create(baseUrl);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("校园适配器需要HTTPS基础地址");
        }
        this.secret = secret;
        this.json = json;
        this.http = builder.baseUrl(baseUrl.replaceAll("/+$", "")).build();
    }

    private static RestClient.Builder defaultBuilder() {
        var factory = new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory);
    }

    public JsonNode post(String endpoint, String scope, Object payload) {
        try {
            String body = json.writeValueAsString(payload);
            String timestamp = Long.toString(Instant.now().getEpochSecond());
            String nonce = UUID.randomUUID().toString().replace("-", "");
            String signature = IntegrationSignature.sign(secret, scope, timestamp, nonce, body);
            JsonNode response = http.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                    .header("X-School-Scope", scope).header("X-School-Timestamp", timestamp)
                    .header("X-School-Nonce", nonce).header("X-School-Signature", signature)
                    .body(body).retrieve().body(JsonNode.class);
            if (response == null || !response.isObject()) throw new IllegalStateException("校园适配器响应为空");
            return response;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("校园适配器请求格式无效", e);
        }
    }
}
