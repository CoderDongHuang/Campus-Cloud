package com.sharecampus.auth.service;

import com.sharecampus.auth.config.SchoolSsoProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import java.time.Duration;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class OAuthSchoolIdentityProvider implements SchoolIdentityProvider {
    private final SchoolSsoProperties config;
    private final RestClient http = createClient();

    private static RestClient createClient() {
        var factory = new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String exchange(String code, String verifier) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", config.getRedirectUri());
        form.add("client_id", config.getClientId());
        form.add("client_secret", config.getClientSecret());
        form.add("code_verifier", verifier);
        Map<?, ?> token = http.post().uri(config.getTokenUri()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(Map.class);
        if (token == null || !(token.get("access_token") instanceof String accessToken) || accessToken.isBlank()) {
            throw new IllegalStateException("学校身份平台未返回访问凭证");
        }
        Map<?, ?> person = http.get().uri(config.getUserInfoUri()).headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve().body(Map.class);
        if (person == null || !(person.get("sub") instanceof String subject) || subject.isBlank() || subject.length() > 128) {
            throw new IllegalStateException("学校身份平台未返回稳定身份编号");
        }
        return subject;
    }
}
