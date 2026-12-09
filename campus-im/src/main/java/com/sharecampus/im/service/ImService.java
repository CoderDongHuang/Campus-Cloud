package com.sharecampus.im.service;

import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.mq.*;
import com.sharecampus.common.security.*;
import com.sharecampus.im.entity.ImMessage;
import com.sharecampus.im.feign.OrderAccessClient;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ImService {
    private final MongoTemplate mongoTemplate;
    private final StringRedisTemplate redisTemplate;
    private final OrderAccessClient orderClient;

    @RabbitListener(queues = MqConstants.IM_SYSTEM_QUEUE)
    public void handleSystemCard(MqMessage event) {
        event.withTenant(() -> {
            String[] parts = event.getData().split(":", 4);
            ImMessage message = new ImMessage();
            message.setId(event.getMessageId());
            message.setTenantId(AccessGuard.tenantId());
            message.setSessionId(parts[0]);
            message.setReceiverId(Long.valueOf(parts[1]));
            message.setSenderId(0L);
            message.setSenderType("SYSTEM");
            message.setMsgType("SYSTEM_CARD");
            message.setContent(parts[2] + " " + parts[3]);
            message.setCreatedAt(new Date(event.getTimestamp()));
            mongoTemplate.save(message);
        });
    }

    public ImMessage saveMessage(ImMessage input) {
        Map<?, ?> order = requireSession(input.getSessionId());
        Long senderId = AccessGuard.userId();
        Object other = senderId.toString().equals(String.valueOf(order.get("userId"))) ? order.get("workerId") : order.get("userId");
        if (other == null) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "师傅接单后可发送消息");
        if (input.getContent() == null || input.getContent().isBlank() || input.getContent().length() > 2000
                || input.getId() == null || !input.getId().matches("[a-zA-Z0-9-]{1,64}")) throw new BizException(ErrorCode.PARAM_ERROR);
        String id = AccessGuard.tenantId() + ":" + senderId + ":" + input.getId();
        Update update = new Update().setOnInsert("tenantId", AccessGuard.tenantId())
                .setOnInsert("sessionId", input.getSessionId()).setOnInsert("senderId", senderId)
                .setOnInsert("receiverId", Long.valueOf(other.toString()))
                .setOnInsert("senderType", UserContext.get().getUserType()).setOnInsert("msgType", "TEXT")
                .setOnInsert("content", input.getContent().trim()).setOnInsert("createdAt", new Date());
        return mongoTemplate.findAndModify(Query.query(Criteria.where("_id").is(id)), update,
                FindAndModifyOptions.options().upsert(true).returnNew(true), ImMessage.class);
    }

    public List<ImMessage> getMessages(String sessionId, int page, int size) {
        requireSession(sessionId);
        if (page < 1 || size < 1 || size > 100) throw new BizException(ErrorCode.PARAM_ERROR);
        Query query = Query.query(tenantCriteria().and("sessionId").is(sessionId));
        query.with(Sort.by(Sort.Direction.DESC, "createdAt", "_id")).skip((long) (page - 1) * size).limit(size);
        return mongoTemplate.find(query, ImMessage.class);
    }

    public void acknowledge(String sessionId) {
        requireSession(sessionId);
        mongoTemplate.updateMulti(Query.query(tenantCriteria().and("sessionId").is(sessionId)
                .and("receiverId").is(AccessGuard.userId()).and("readAt").is(null)),
                new Update().set("readAt", new Date()), ImMessage.class);
    }

    public long unread() {
        return mongoTemplate.count(Query.query(tenantCriteria().and("receiverId").is(AccessGuard.userId())
                .and("readAt").is(null)), ImMessage.class);
    }

    private Map<?, ?> requireSession(String sessionId) {
        var response = orderClient.detail(sessionId);
        if (response.getCode() != 200 || response.getData() == null
                || !(response.getData().get("order") instanceof Map<?, ?> order)) throw new BizException(ErrorCode.FORBIDDEN);
        return order;
    }

    private Criteria tenantCriteria() {
        if (AccessGuard.tenantId() == 0) return new Criteria().orOperator(Criteria.where("tenantId").is(0L), Criteria.where("tenantId").is(null));
        return Criteria.where("tenantId").is(AccessGuard.tenantId());
    }

    public List<String> pullOffline(Long userId) {
        return redisTemplate.opsForList().range("im:offline:" + AccessGuard.tenantId() + ":" + userId, 0, 99);
    }
}
