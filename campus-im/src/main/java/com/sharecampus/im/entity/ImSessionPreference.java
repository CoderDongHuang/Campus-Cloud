package com.sharecampus.im.entity;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.util.Date;

@Data
@Document("im_session_preference")
public class ImSessionPreference {
    @Id private String id;
    private Long tenantId;
    private Long userId;
    private String sessionId;
    private boolean pinned;
    private Date hiddenAt;
    private Date clearedAt;
    private boolean muted;
    private String background;
}
