package com.sharecampus.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.user.entity.SchoolPersonProfile;
import org.apache.ibatis.annotations.*;

@Mapper
public interface SchoolPersonProfileMapper extends BaseMapper<SchoolPersonProfile> {
    @Insert("INSERT INTO tenant_operation_guard (tenant_id,operation_key) VALUES (#{tenantId},'SCHOOL_SYNC') ON DUPLICATE KEY UPDATE operation_key=tenant_operation_guard.operation_key")
    int ensureGuard(long tenantId);

    @Select("SELECT operation_key FROM tenant_operation_guard WHERE tenant_id=#{tenantId} AND operation_key='SCHOOL_SYNC' FOR UPDATE")
    String lockGuard(long tenantId);

    @Select("SELECT COUNT(*) FROM sys_user WHERE id=#{userId} AND is_deleted=0")
    int accountExists(long userId);

    @Select("SELECT body_hash FROM school_sync_batch WHERE nonce=#{nonce}")
    String batchHash(String nonce);

    @Insert("INSERT INTO school_sync_batch (tenant_id,nonce,body_hash,accepted) VALUES (#{tenantId},#{nonce},#{hash},#{accepted})")
    int saveBatch(long tenantId, String nonce, String hash, int accepted);

    // Clear nullable dorm fields when the school reports a move-out.
    @Update("UPDATE school_person_profile SET person_no=#{personNo},real_name=#{realName},person_type=#{personType},academic_status=#{academicStatus},campus_name=#{campusName},building_name=#{buildingName},room_number=#{roomNumber},source_version=#{sourceVersion},source_hash=#{sourceHash},update_time=CURRENT_TIMESTAMP WHERE id=#{id}")
    int updateSnapshot(SchoolPersonProfile profile);
}
