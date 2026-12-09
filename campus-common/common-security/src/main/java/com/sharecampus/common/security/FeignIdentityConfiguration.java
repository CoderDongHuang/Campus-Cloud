package com.sharecampus.common.security;

import feign.RequestInterceptor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(RequestInterceptor.class)
public class FeignIdentityConfiguration {
    @Bean
    public RequestInterceptor serviceIdentityInterceptor() {
        return template -> {
            template.header("X-Gateway-Key", "campus-cloud-gateway-2026");
            UserContext context = UserContext.get();
            if (context != null) {
                if (context.getUserId() != null) template.header("X-User-Id", context.getUserId().toString());
                template.header("X-Tenant-Id", String.valueOf(AccessGuard.tenantId()));
                template.header("X-User-Type", context.getUserType());
            }
        };
    }
}
