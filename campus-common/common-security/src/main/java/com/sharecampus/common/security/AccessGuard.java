package com.sharecampus.common.security;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;

public final class AccessGuard {
    private AccessGuard() {}

    public static Long userId() {
        Long userId = UserContext.currentUserId();
        if (userId == null) throw new BizException(ErrorCode.UNAUTHORIZED);
        return userId;
    }

    public static void requireRole(String role) {
        if (UserContext.get() == null || !role.equals(UserContext.get().getUserType())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }

    public static long tenantId() {
        Long tenantId = UserContext.currentTenantId();
        return tenantId == null ? 0L : tenantId;
    }
}
