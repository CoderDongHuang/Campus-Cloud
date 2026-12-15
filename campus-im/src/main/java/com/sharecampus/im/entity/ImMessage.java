package com.sharecampus.im.entity;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;

@Data
@Document(collection = "im_message")
@CompoundIndexes({
    @CompoundIndex(name = "idx_session_time", def = "{'sessionId': 1, 'createdAt': -1}"),
    @CompoundIndex(name = "idx_sender_time", def = "{'senderId': 1, 'createdAt': -1}"),
    @CompoundIndex(name = "idx_tenant_session_history", def = "{'tenantId':1,'sessionId':1,'createdAt':-1,'_id':-1}"),
    @CompoundIndex(name = "idx_tenant_unread", def = "{'tenantId':1,'receiverId':1,'readAt':1}")
})
public class ImMessage {
    @Id
    private String id;
    private Long tenantId;
    private Long receiverId;
    private java.util.List<Long> recipientIds;
    private java.util.List<Long> readBy;
    private Date readAt;
    private String sessionId;
    private Long senderId;
    private String senderType;
    private String msgType;
    private String content;
    private String relatedSession;
    private String systemChannel;
    private Date createdAt;
}
