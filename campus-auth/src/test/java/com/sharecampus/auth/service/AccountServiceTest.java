package com.sharecampus.auth.service;

import com.sharecampus.auth.entity.SysUser;
import com.sharecampus.auth.mapper.SysUserMapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.security.*;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountServiceTest {
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final AccountService service = new AccountService(users, redis);
    private final SysUser user = new SysUser();

    @BeforeEach void identity() {
        UserContext context = new UserContext();
        context.setTenantId(3L); context.setUserId(7L); context.setUserType("STUDENT"); UserContext.set(context);
        user.setId(7L); user.setTenantId(3L); user.setStatus(1); user.setNickname("学生");
        user.setPassword(new BCryptPasswordEncoder().encode("Password2026!"));
        when(users.selectById(7L)).thenReturn(user);
    }
    @AfterEach void clear() { UserContext.clear(); }

    @Test void profileNeverReturnsCredentialsAndRejectsForeignImageOwnership() {
        assertFalse(service.profile().containsKey("password"));
        assertThrows(BizException.class, () -> service.updateProfile(Map.of("avatar","/api/v1/file/4_7_image.jpg")));
        assertThrows(BizException.class, () -> service.updateProfile(Map.of("cover","/api/v1/file/3_8_image.jpg")));
        verify(users, never()).update(any(), any());
    }

    @Test void incorrectCurrentPasswordCannotChangeCredentials() {
        assertThrows(BizException.class, () -> service.changePassword("wrong","NewPassword2026!"));
        assertThrows(BizException.class, () -> service.changePhone("wrong","13800000000","123456"));
        verifyNoInteractions(redis);
    }
    @Test void workerCanSaveSkillsImmediatelyAndStudentsCannotChangeThem() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(new com.baomidou.mybatisplus.core.MybatisConfiguration(), "worker-profile-test"), SysUser.class);
        assertEquals(List.of(),service.profile().get("serviceSkills"));
        assertThrows(BizException.class, () -> service.updateProfile(Map.of("serviceSkills","[\"PLUMBING\"]")));
        UserContext.get().setUserType("WORKER");
        service.updateProfile(Map.of("serviceSkills","[\"PLUMBING\",\"LAUNDRY\"]"));
        verify(users,times(1)).update(any(),any());
        user.setServiceSkills("[\"LAUNDRY\",\"PLUMBING\"]");
        assertEquals(List.of("LAUNDRY","PLUMBING"),service.profile().get("serviceSkills"));
        assertThrows(BizException.class, () -> service.updateProfile(Map.of("serviceSkills","[\"invalid skill\"]")));
    }

    @Test void credentialVersionInvalidatesAccessAndRefreshIncludingLegacyTokens() {
        @SuppressWarnings("unchecked") ValueOperations<String,String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        JwtTokenProvider jwt = new JwtTokenProvider();
        ReflectionTestUtils.setField(jwt,"redisTemplate",redis);
        String access = jwt.createAccessToken(7L,3L,"STUDENT",List.of("STUDENT"));
        String refresh = jwt.createRefreshToken(7L,3L);
        assertTrue(jwt.validateToken(access));
        when(values.get("token:version:3:7")).thenReturn("1");
        assertFalse(jwt.validateToken(access));
        assertFalse(jwt.validateToken(refresh));
        assertTrue(jwt.validateToken(jwt.createAccessToken(7L,3L,"STUDENT",List.of("STUDENT"))));
    }
}
