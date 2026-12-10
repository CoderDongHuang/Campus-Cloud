package com.sharecampus.auth.service;

import com.sharecampus.auth.config.SchoolSsoProperties;
import com.sharecampus.auth.controller.SchoolSsoController;
import com.sharecampus.auth.entity.SysUser;
import com.sharecampus.auth.mapper.SysUserMapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.security.JwtTokenProvider;
import com.sharecampus.common.security.UserContext;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.*;
import org.springframework.mock.web.MockHttpServletResponse;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SchoolSsoServiceTest {
    private final SchoolSsoProperties config = new SchoolSsoProperties();
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String,String> values = mock(ValueOperations.class);
    private final SchoolIdentityProvider provider = mock(SchoolIdentityProvider.class);
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final JwtTokenProvider jwt = new JwtTokenProvider();
    private final AuthService auth = new AuthService(new MockSmsCodeChannel(),users,jwt,redis);
    private final SchoolSsoService sso = new SchoolSsoService(config,redis,provider,auth);
    private final Map<String,String> cache = new HashMap<>();

    @BeforeEach void setup() {
        config.setEnabled(true);
        config.setTenantId(3);
        config.setClientId("school-client");
        config.setClientSecret("secret");
        config.setAuthorizationUri("https://school.example/authorize");
        config.setTokenUri("https://school.example/token");
        config.setUserInfoUri("https://school.example/userinfo");
        config.setRedirectUri("https://campus.example/login");
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call->{ cache.put(call.getArgument(0),call.getArgument(1)); return null; })
                .when(values).set(anyString(),anyString(),any(java.time.Duration.class));
        when(values.getAndDelete(anyString())).thenAnswer(call->cache.remove(call.getArgument(0)));
    }
    @AfterEach void clear() { UserContext.clear(); }

    private String state(SchoolSsoService.Authorization authorization) {
        return org.springframework.web.util.UriComponentsBuilder.fromUriString(authorization.url()).build().getQueryParams().getFirst("state");
    }

    @Test void authorizationUsesPkceAndBrowserBoundSingleUseState() {
        var authorization=sso.authorize();
        assertTrue(authorization.url().contains("code_challenge_method=S256"));
        String state=state(authorization);
        String cached=cache.get("school-sso:state:"+state);
        String verifier=cached.substring(33);
        when(provider.exchange("code",verifier)).thenReturn("subject-7");
        SysUser user=new SysUser();
        user.setId(7L); user.setTenantId(3L); user.setStatus(1); user.setNickname("School"); user.setUserType("STUDENT");
        when(users.findForSchool("subject-7",3L)).thenReturn(user);
        var session=sso.login("code",state,authorization.browserBinding());
        assertEquals(3L,jwt.parseToken(session.get("accessToken")).getTenantId());
        assertEquals("STUDENT",session.get("userType"));
        assertThrows(BizException.class,()->sso.login("code",state,authorization.browserBinding()));
        verify(provider,times(1)).exchange(anyString(),anyString());
        assertNull(UserContext.get());
    }

    @Test void foreignBrowserAndMissingMappingCannotAuthenticate() {
        var authorization=sso.authorize();
        assertThrows(BizException.class,()->sso.login("code",state(authorization),"a".repeat(32)));
        verifyNoInteractions(provider);
        when(provider.exchange(anyString(),anyString())).thenReturn("unknown");
        var finalAuthorization=sso.authorize();
        assertThrows(BizException.class,()->sso.login("code",state(finalAuthorization),finalAuthorization.browserBinding()));
    }

    @Test void disabledAndExpiredSchoolSsoFailBeforeProviderCall() {
        config.setEnabled(false);
        assertThrows(BizException.class,sso::authorize);
        config.setEnabled(true);
        assertThrows(BizException.class,()->sso.login("code","b".repeat(32),"a".repeat(32)));
        verifyNoInteractions(provider);
    }

    @Test void authorizationCookieIsHttpOnlySecureAndScoped() {
        var response=new MockHttpServletResponse();
        new SchoolSsoController(sso,config).authorize(response);
        String cookie=response.getHeader("Set-Cookie");
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("Secure"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Path=/api/v1/auth/school"));
    }
}
