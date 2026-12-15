package com.sharecampus.user.mapper;

import org.apache.ibatis.annotations.*;
import java.util.*;

@Mapper
public interface ContactMapper {
    @Select("SELECT u.id,u.nickname,u.phone,u.avatar,u.cover,u.user_type AS userType,p.person_no AS personNo " +
            "FROM sys_user u LEFT JOIN school_person_profile p ON p.user_id=u.id AND p.is_deleted=0 " +
            "WHERE u.id=#{id} AND u.status=1 AND u.is_deleted=0 LIMIT 1")
    Map<String, Object> contact(@Param("id") Long id);

    @Select("SELECT u.id,u.nickname,u.avatar,u.cover,u.user_type AS userType,p.person_no AS personNo "
            + "FROM sys_user u LEFT JOIN school_person_profile p ON p.user_id=u.id AND p.is_deleted=0 "
            + "WHERE u.status=1 AND u.is_deleted=0 AND u.user_type IN ('STUDENT','WORKER') "
            + "AND (u.phone=#{keyword} OR p.person_no=#{keyword}) ORDER BY u.id LIMIT 20")
    List<Map<String, Object>> search(@Param("keyword") String keyword);

    @Select("SELECT id,nickname,phone FROM sys_user WHERE user_type='STUDENT' AND status=1 AND is_deleted=0 AND id>#{afterId} ORDER BY id LIMIT 100")
    List<Map<String, Object>> students(@Param("afterId") long afterId);
}
