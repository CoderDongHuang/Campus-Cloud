package com.sharecampus.user.mapper;

import org.apache.ibatis.annotations.*;
import java.util.*;

@Mapper
public interface ContactMapper {
    @Select("SELECT id,nickname,phone,avatar,user_type AS userType FROM sys_user WHERE id=#{id} AND status=1 AND is_deleted=0")
    Map<String, Object> contact(@Param("id") Long id);

    @Select("SELECT id,nickname,phone FROM sys_user WHERE user_type='STUDENT' AND status=1 AND is_deleted=0 AND id>#{afterId} ORDER BY id LIMIT 100")
    List<Map<String, Object>> students(@Param("afterId") long afterId);
}
