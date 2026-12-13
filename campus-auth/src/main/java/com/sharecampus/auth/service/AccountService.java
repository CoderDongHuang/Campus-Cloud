package com.sharecampus.auth.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.sharecampus.auth.entity.SysUser;
import com.sharecampus.auth.mapper.SysUserMapper;
import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AccountService {
    private final SysUserMapper users;
    private final StringRedisTemplate redis;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    private SysUser current() {
        SysUser user = users.selectById(AccessGuard.userId());
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) throw new BizException(ErrorCode.UNAUTHORIZED);
        return user;
    }

    public Map<String, Object> profile() {
        SysUser user = current();
        Map<String, Object> result = new HashMap<>();
        result.put("id", user.getId());
        result.put("nickname", user.getNickname());
        result.put("phone", user.getPhone());
        result.put("avatar", user.getAvatar());
        result.put("cover", user.getCover());
        result.put("userType", user.getUserType());
        result.put("serviceSkills", user.getServiceSkills() == null ? List.of()
                : cn.hutool.json.JSONUtil.toList(user.getServiceSkills(), String.class));
        return result;
    }

    public void updateProfile(Map<String, String> body) {
        SysUser user = current();
        var update = new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, user.getId());
        if (body.containsKey("serviceSkills")) {
            AccessGuard.requireRole("WORKER");
            List<String> skills;
            try { skills = cn.hutool.json.JSONUtil.toList(body.get("serviceSkills"), String.class); }
            catch (RuntimeException failure) { throw new BizException(ErrorCode.PARAM_ERROR); }
            if (skills == null || skills.size() > 40 || skills.stream().anyMatch(skill -> skill == null
                    || !skill.matches("[A-Z][A-Z0-9_]{1,39}"))) throw new BizException(ErrorCode.PARAM_ERROR);
            update.set(SysUser::getServiceSkills, cn.hutool.json.JSONUtil.toJsonStr(new TreeSet<>(skills)));
        }
        if (body.containsKey("nickname")) {
            String name = body.get("nickname");
            if (name == null || name.isBlank() || name.trim().length() > 40) throw new BizException(ErrorCode.PARAM_ERROR);
            update.set(SysUser::getNickname, name.trim());
        }
        for (String field : List.of("avatar", "cover")) {
            if (!body.containsKey(field)) continue;
            String url = body.get(field);
            String prefix = "/api/v1/file/" + AccessGuard.tenantId() + "_" + user.getId() + "_";
            if (url == null || !url.isEmpty() && (!url.startsWith(prefix)
                    || !url.substring(prefix.length()).matches("[a-zA-Z0-9-]+\\.(png|jpg|jpeg|webp)"))) {
                throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "请选择本人上传的 PNG、JPEG 或 WebP 图片");
            }
            if (field.equals("avatar")) update.set(SysUser::getAvatar, url);
            else update.set(SysUser::getCover, url);
        }
        if (!Collections.disjoint(body.keySet(), List.of("nickname", "avatar", "cover", "serviceSkills"))) users.update(null, update);
    }

    private void verifyPassword(SysUser user, String password) {
        if (password == null || user.getPassword() == null || !encoder.matches(password, user.getPassword()))
            throw new BizException(ErrorCode.PASSWORD_ERROR);
    }

    @Transactional
    public void changePhone(String password, String phone, String code) {
        SysUser user = current();
        verifyPassword(user, password);
        if (phone == null || !phone.matches("1[3-9]\\d{9}")) throw new BizException(ErrorCode.PARAM_ERROR);
        String expected = redis.opsForValue().get("sms:code:" + phone);
        if (expected == null || !expected.equals(code)) throw new BizException(ErrorCode.SMS_CODE_ERROR);
        if (users.findForLogin(phone) != null) throw new BizException(ErrorCode.PHONE_ALREADY_EXISTS);
        try {
            if (users.update(null, new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, user.getId())
                    .eq(SysUser::getPassword, user.getPassword()).eq(SysUser::getPhone, user.getPhone())
                    .set(SysUser::getPhone, phone)) != 1) throw new BizException(ErrorCode.FORBIDDEN);
        } catch (DuplicateKeyException conflict) { throw new BizException(ErrorCode.PHONE_ALREADY_EXISTS); }
        redis.delete("sms:code:" + phone);
    }

    @Transactional
    public void changePassword(String oldPassword, String newPassword) {
        SysUser user = current();
        verifyPassword(user, oldPassword);
        if (newPassword == null || newPassword.length() < 8 || newPassword.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "新密码需至少 8 个字符且不超过 72 字节");
        if (users.update(null, new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, user.getId())
                .eq(SysUser::getPassword, user.getPassword()).set(SysUser::getPassword, encoder.encode(newPassword))) != 1)
            throw new BizException(ErrorCode.FORBIDDEN);
        redis.opsForValue().increment("token:version:" + AccessGuard.tenantId() + ":" + user.getId());
    }
}
