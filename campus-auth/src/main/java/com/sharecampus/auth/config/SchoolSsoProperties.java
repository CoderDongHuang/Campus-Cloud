package com.sharecampus.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "campus.integration.sso")
public class SchoolSsoProperties {
    private boolean enabled;
    private long tenantId;
    private String authorizationUri;
    private String tokenUri;
    private String userInfoUri;
    private String clientId;
    private String clientSecret;
    private String redirectUri;
    private String scope = "openid profile";
    private boolean secureCookie = true;
}
