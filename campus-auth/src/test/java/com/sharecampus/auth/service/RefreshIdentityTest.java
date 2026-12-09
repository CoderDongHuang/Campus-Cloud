package com.sharecampus.auth.service;

import com.sharecampus.auth.entity.SysUser;
import com.sharecampus.auth.mapper.SysUserMapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.security.JwtTokenProvider;
import com.sharecampus.common.security.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RefreshIdentityTest {
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final JwtTokenProvider jwt = new JwtTokenProvider();
    private final AuthService service = new AuthService(new MockSmsCodeChannel(), users, jwt, mock(StringRedisTemplate.class));

    @AfterEach void clear() { UserContext.clear(); }

    @Test void refreshLoadsCurrentRoleWithinTokenTenant() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setTenantId(3L);
        user.setStatus(1);
        user.setNickname("师傅");
        user.setUserType("WORKER");
        when(users.selectById(7L)).thenAnswer(invocation -> {
            assertEquals(3L, UserContext.currentTenantId());
            return user;
        });
        var tokens = service.refreshToken(jwt.createRefreshToken(7L, 3L));
        assertEquals("WORKER", jwt.parseToken(tokens.get("accessToken")).getUserType());
        assertNull(UserContext.get());
    }

    @Test void disabledAccountAndAccessCredentialCannotRefresh() {
        SysUser user = new SysUser();
        user.setStatus(0);
        when(users.selectById(7L)).thenReturn(user);
        assertThrows(BizException.class, () -> service.refreshToken(jwt.createRefreshToken(7L, 3L)));
        assertThrows(BizException.class, () -> service.refreshToken(jwt.createAccessToken(7L, 3L, "STUDENT", List.of("STUDENT"))));
        assertNull(UserContext.get());
    }
}
