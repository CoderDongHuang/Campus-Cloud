package com.sharecampus.im.entity;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.util.Date;

@Data
@Document("im_friendship")
public class ImFriendship {
    @Id private String id;
    private Long tenantId;
    private Long firstId;
    private Long secondId;
    private Long requesterId;
    private String status;
    private Date updatedAt;
}
