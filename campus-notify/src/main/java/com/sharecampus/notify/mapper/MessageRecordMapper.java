package com.sharecampus.notify.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.notify.entity.MessageRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MessageRecordMapper extends BaseMapper<MessageRecord> {
    @org.apache.ibatis.annotations.Insert("INSERT IGNORE INTO message_record (id,tenant_id,event_key,user_id,type,title,content,status,attempts,provider_receipt,create_time,update_time,is_deleted) VALUES (#{id},#{tenantId},#{eventKey},#{userId},#{type},#{title},#{content},#{status},#{attempts},#{providerReceipt},#{createTime},#{updateTime},#{isDeleted})")
    int insertOnce(MessageRecord record);

    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine="true")
    @org.apache.ibatis.annotations.Select("SELECT * FROM message_record WHERE type=#{type} AND status IN (0,2) AND attempts<5 AND is_deleted=0 ORDER BY update_time,id LIMIT 100")
    java.util.List<MessageRecord> pendingDeliveries(String type);
}
