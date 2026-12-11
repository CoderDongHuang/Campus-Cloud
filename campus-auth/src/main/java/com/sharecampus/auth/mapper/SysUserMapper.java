package com.sharecampus.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.auth.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户 Mapper
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
    @org.apache.ibatis.annotations.Update("UPDATE sys_user SET last_login_time=#{time} WHERE id=#{id} AND is_deleted=0")
    int touchLogin(@org.apache.ibatis.annotations.Param("id") Long id,
                   @org.apache.ibatis.annotations.Param("time") java.time.LocalDateTime time);
    // 手机号有全局唯一约束。登录时尚无租户身份，验证凭证后从账号恢复租户。
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT * FROM sys_user WHERE phone = #{phone} AND is_deleted = 0")
    SysUser findForLogin(@org.apache.ibatis.annotations.Param("phone") String phone);
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT u.* FROM sys_user u JOIN school_person_profile p ON p.user_id=u.id AND p.tenant_id=u.tenant_id WHERE p.external_subject=#{subject} AND p.tenant_id=#{tenantId} AND p.academic_status='ACTIVE' AND p.is_deleted=0 AND u.is_deleted=0")
    SysUser findForSchool(@org.apache.ibatis.annotations.Param("subject") String subject,
                         @org.apache.ibatis.annotations.Param("tenantId") long tenantId);
}
