package com.sharecampus.common.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GatewayAuthorizationTest {
    @AfterEach void clear() { UserContext.clear(); }

    private int request(String path, String role, boolean trusted) throws Exception {
        UserContext context = new UserContext();
        context.setUserId(7L);
        context.setTenantId(3L);
        context.setUserType(role);
        UserContext.set(context);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        if (trusted) request.addHeader("X-Gateway-Key", GatewayAuthFilter.GATEWAY_KEY_VALUE);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new GatewayAuthFilter().doFilter(request, response, mock(FilterChain.class));
        return response.getStatus();
    }

    @Test void untrustedDirectServiceRequestRejected() throws Exception {
        assertEquals(401, request("/api/v1/order/my", "ADMIN", false));
        assertEquals(401, request("/api/v1/auth/profile", "STUDENT", false));
        assertEquals(401, request("/api/v1/auth/phone", "STUDENT", false));
        assertEquals(401, request("/api/v1/auth/password", "STUDENT", false));
        assertEquals(200, request("/api/v1/auth/profile", "STUDENT", true));
    }

    @Test void campusCallbackAllowsGatewayEnvelopeAndStillRejectsDirectRequests() throws Exception {
        UserContext.clear();
        var request = new MockHttpServletRequest("POST", "/api/v1/payment/campus/notify");
        request.addHeader("X-Gateway-Key", GatewayAuthFilter.GATEWAY_KEY_VALUE);
        FilterChain chain = mock(FilterChain.class);
        new GatewayAuthFilter().doFilter(request, new MockHttpServletResponse(), chain);
        verify(chain).doFilter(any(), any());
        assertEquals(401, request("/api/v1/payment/campus/notify", "ADMIN", false));
        assertEquals(403, request("/api/v1/user/admin/school/roster/sync", "STUDENT", true));
    }

    @Test void privilegedRoutesRequireMatchingRoles() throws Exception {
        assertEquals(403, request("/api/v1/order/admin/list", "STUDENT", true));
        assertEquals(403, request("/api/v1/settlement/wallet", "STUDENT", true));
        assertEquals(403, request("/api/v1/order/worker/pool", "STUDENT", true));
        assertEquals(200, request("/api/v1/order/admin/list", "ADMIN", true));
        assertEquals(200, request("/api/v1/order/worker/pool", "WORKER", true));
    }

    @Test void tenantOnlyInternalCallsAreSupportedAndContextIsCleared() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/order/internal/state/ORD");
        request.addHeader("X-Gateway-Key", GatewayAuthFilter.GATEWAY_KEY_VALUE);
        request.addHeader("X-Tenant-Id", "3");
        new UserContextFilter().doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            assertEquals(3L, AccessGuard.tenantId());
            new GatewayAuthFilter().doFilter(req, res, (innerReq, innerRes) -> assertNull(UserContext.currentUserId()));
        });
        assertNull(UserContext.get());
    }

    @Test void publicRequestCannotForgeTenantContext() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/register");
        request.addHeader("X-User-Id", "1");
        request.addHeader("X-Tenant-Id", "99");
        new UserContextFilter().doFilter(request, new MockHttpServletResponse(), (req, res) -> assertNull(UserContext.get()));
        assertNull(UserContext.get());
    }

    @Test void configuredSharedKeyIsUsedByFiltersAndFeign() throws Exception {
        String key = "test-configured-shared-key";
        var request = new MockHttpServletRequest("GET", "/api/v1/order/internal/state/ORD");
        request.addHeader("X-Gateway-Key", key);
        request.addHeader("X-Tenant-Id", "3");
        new UserContextFilter(key).doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            assertEquals(3L, AccessGuard.tenantId());
            new GatewayAuthFilter(key).doFilter(req, res, (innerReq, innerRes) -> assertEquals(3L, AccessGuard.tenantId()));
        });
        var template = new feign.RequestTemplate();
        template.header("X-Gateway-Key", GatewayAuthFilter.GATEWAY_KEY_VALUE);
        new FeignIdentityConfiguration().serviceIdentityInterceptor(key).apply(template);
        assertEquals(java.util.List.of(key), new java.util.ArrayList<>(template.headers().get("X-Gateway-Key")));
        request.removeHeader("X-Gateway-Key");
        request.addHeader("X-Gateway-Key", GatewayAuthFilter.GATEWAY_KEY_VALUE);
        var response = new MockHttpServletResponse();
        new GatewayAuthFilter(key).doFilter(request, response, mock(FilterChain.class));
        assertEquals(401, response.getStatus());
    }
}
