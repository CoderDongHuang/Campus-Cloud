package com.sharecampus.im.entity;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Data
@Document("im_conversation")
@CompoundIndex(name="tenant_member_time", def="{'tenantId':1,'studentId':1,'updatedAt':-1}")
public class ImConversation {
    @Id private String id;
    private Long tenantId;
    private String sessionId;
    private String type;
    private Long studentId;
    private Long workerId;
    private List<Long> memberIds;
    private Long ownerId;
    private List<Long> joinRequests;
    private boolean dissolved;
    private long version;
    private String studentName;
    private String title;
    private Date updatedAt;
    private Map<String, Object> support;
    private List<Map<String, Object>> supportHistory;
}
