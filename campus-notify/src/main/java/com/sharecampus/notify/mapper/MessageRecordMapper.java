package com.sharecampus.notify.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.notify.entity.MessageRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MessageRecordMapper extends BaseMapper<MessageRecord> {
    @org.apache.ibatis.annotations.Insert("INSERT IGNORE INTO message_record (id,tenant_id,event_key,user_id,type,title,content,status,create_time,update_time,is_deleted) VALUES (#{id},#{tenantId},#{eventKey},#{userId},#{type},#{title},#{content},#{status},#{createTime},#{updateTime},#{isDeleted})")
    int insertOnce(MessageRecord record);}
