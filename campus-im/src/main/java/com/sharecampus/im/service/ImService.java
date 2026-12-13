package com.sharecampus.im.service;

import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.mq.*;
import com.sharecampus.common.security.*;
import com.sharecampus.im.entity.*;
import com.sharecampus.im.feign.*;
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
    private final ContactClient contacts;
    private static final Map<String, String> TITLES = Map.of(
            "orders", "订单助手", "coupons", "优惠券助手", "support", "校享客服", "school", "校方服务台");

    private boolean admin() { return "ADMIN".equals(UserContext.get().getUserType()); }
    private boolean student() { return "STUDENT".equals(UserContext.get().getUserType()); }
    private boolean worker() { return "WORKER".equals(UserContext.get().getUserType()); }

    @RabbitListener(queues = MqConstants.IM_SYSTEM_QUEUE)
    public void handleSystemCard(MqMessage event) {
        event.withTenant(() -> {
            String[] parts = event.getData().split(":", 4);
            if (parts.length != 4) throw new IllegalArgumentException("系统消息格式错误");
            Long recipient = Long.valueOf(parts[1]);
            String channel = event.getType().startsWith("coupon.") ? "coupons" : "orders";
            Update update = new Update().setOnInsert("tenantId", AccessGuard.tenantId())
                    .setOnInsert("sessionId", channel + "-" + recipient).setOnInsert("receiverId", recipient)
                    .setOnInsert("senderId", 0L).setOnInsert("senderType", "SYSTEM")
                    .setOnInsert("msgType", "SYSTEM_CARD").setOnInsert("content", parts[2] + " " + parts[3])
                    .setOnInsert("systemChannel", channel).setOnInsert("relatedSession", parts[0])
                    .setOnInsert("createdAt", new Date(event.getTimestamp()));
            mongoTemplate.findAndModify(Query.query(Criteria.where("_id").is(AccessGuard.tenantId() + ":system:" + event.getMessageId())),
                    update, FindAndModifyOptions.options().upsert(true).returnNew(true), ImMessage.class);
        });
    }

    public Map<String, Object> open(String sessionId) {
        if (sessionId.startsWith("ORD") || sessionId.startsWith("maintenance-")) {
            Map<?, ?> order = requireOrder(sessionId);
            if (order.get("workerId") == null) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "师傅接单或派单后可联系");
            remember(sessionId, sessionId.startsWith("ORD") ? "order" : "maintenance",
                    Long.valueOf(order.get("userId").toString()), Long.valueOf(order.get("workerId").toString()), "服务沟通");
        } else {
            Long owner = requireSpecial(sessionId);
            String type = specialType(sessionId);
            if ((student() || worker()) && (type.equals("support") || type.equals("school")))
                remember(sessionId, type, owner, null, TITLES.get(type));
        }
        return sessionInfo(sessionId);
    }

    public List<Map<String, Object>> sessions(int page, int size) {
        validatePage(page, size);
        if (!admin()) discoverLegacySessions(page, size);
        List<Map<String, Object>> result = new ArrayList<>();
        if ((student() || worker()) && page == 1) {
            for (String type : List.of("orders", "support", "coupons", "school")) {
                String sessionId = type + "-" + AccessGuard.userId();
                if (type.equals("support") || type.equals("school"))
                    remember(sessionId, type, AccessGuard.userId(), null, TITLES.get(type));
                result.add(sessionInfo(sessionId));
            }
        }
        Criteria access = admin() ? Criteria.where("type").in("support", "school")
                : new Criteria().orOperator(Criteria.where("studentId").is(AccessGuard.userId()),
                        Criteria.where("workerId").is(AccessGuard.userId()));
        Query query = Query.query(new Criteria().andOperator(tenantCriteria(), access));
        if (!admin()) query.addCriteria(Criteria.where("type").nin("support", "school"));
        query.with(Sort.by(Sort.Direction.DESC, "updatedAt", "_id")).skip((long)(page - 1) * size).limit(size);
        for (ImConversation conversation : mongoTemplate.find(query, ImConversation.class)) {
            try { result.add(sessionInfo(conversation.getSessionId())); }
            catch (BizException revoked) { /* 已撤销的订单参与关系不再显示。 */ }
        }
        return result;
    }

    private void discoverLegacySessions(int page, int size) {
        var aggregation = org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation(
                org.springframework.data.mongodb.core.aggregation.Aggregation.match(new Criteria().andOperator(tenantCriteria(),
                        new Criteria().orOperator(Criteria.where("senderId").is(AccessGuard.userId()), Criteria.where("receiverId").is(AccessGuard.userId())),
                        Criteria.where("msgType").is("TEXT"), Criteria.where("sessionId").regex("^(ORD|maintenance-)"))),
                org.springframework.data.mongodb.core.aggregation.Aggregation.group("sessionId").max("createdAt").as("lastAt"),
                org.springframework.data.mongodb.core.aggregation.Aggregation.sort(Sort.Direction.DESC,"lastAt","_id"),
                org.springframework.data.mongodb.core.aggregation.Aggregation.skip((long)(page - 1) * size),
                org.springframework.data.mongodb.core.aggregation.Aggregation.limit(size));
        for (org.bson.Document row : mongoTemplate.aggregate(aggregation, ImMessage.class, org.bson.Document.class)) {
            String id = row.getString("_id");
            if (mongoTemplate.findById(AccessGuard.tenantId() + ":" + id, ImConversation.class) != null) continue;
            try { open(id); }
            catch (BizException revoked) { /* 历史参与关系已撤销。 */ }
        }
    }

    private void remember(String sessionId, String type, Long studentId, Long workerId, String title) {
        String id = AccessGuard.tenantId() + ":" + sessionId;
        com.sharecampus.common.core.model.Result<Map<String, Object>> response;
        try { response = contacts.contact(studentId); }
        catch (feign.FeignException denied) {
            if (denied.status() >= 400 && denied.status() < 500) throw new BizException(ErrorCode.FORBIDDEN);
            throw denied;
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) throw new BizException(ErrorCode.USER_NOT_FOUND);
        var person = response.getData();
        if ((type.equals("school") || type.equals("support")) && !Set.of("STUDENT", "WORKER").contains(String.valueOf(person.get("userType"))))
            throw new BizException(ErrorCode.FORBIDDEN);
        Update update = new Update().setOnInsert("tenantId", AccessGuard.tenantId()).setOnInsert("sessionId", sessionId)
                .setOnInsert("type", type).setOnInsert("studentId", studentId).set("workerId", workerId)
                .set("studentName", person.get("nickname")).set("title", title).setOnInsert("updatedAt", new Date());
        mongoTemplate.upsert(Query.query(Criteria.where("_id").is(id)), update, ImConversation.class);
    }

    public Map<String, Object> sessionInfo(String sessionId) {
        String type = specialType(sessionId);
        String title;
        Map<String, Object> contact = null;
        if (type != null) {
            Long owner = requireSpecial(sessionId);
            title = TITLES.get(type);
            if (admin()) {
                ImConversation conversation = mongoTemplate.findById(AccessGuard.tenantId() + ":" + sessionId, ImConversation.class);
                title += " · " + (conversation == null ? owner : conversation.getStudentName());
            }
        } else {
            Map<?, ?> order = requireOrder(sessionId);
            Object other = AccessGuard.userId().toString().equals(String.valueOf(order.get("userId")))
                    ? order.get("workerId") : order.get("userId");
            if (other != null) {
                var response = contacts.contact(Long.valueOf(other.toString()));
                if (response != null && response.getCode() == 200) contact = response.getData();
            }
            title = contact == null ? "订单沟通" : String.valueOf(contact.get("nickname"));
            type = sessionId.startsWith("maintenance-") ? "maintenance" : "order";
        }
        Query latest = Query.query(messageCriteria(sessionId)).with(Sort.by(Sort.Direction.DESC, "createdAt", "_id")).limit(1);
        ImMessage last = mongoTemplate.findOne(latest, ImMessage.class);
        Map<String, Object> result = new HashMap<>();
        result.put("sessionId", sessionId);
        result.put("type", type);
        result.put("title", title);
        result.put("contact", contact);
        result.put("relatedSession", type.equals("order") || type.equals("maintenance") ? sessionId : null);
        result.put("readOnly", type.equals("orders") || type.equals("coupons"));
        result.put("lastMessage", last == null ? "" : last.getContent());
        result.put("updatedAt", last == null ? null : last.getCreatedAt());
        Criteria recipient = Criteria.where("receiverId").is(admin() ? 0L : AccessGuard.userId()).and("readAt").is(null);
        result.put("unread", mongoTemplate.count(Query.query(new Criteria().andOperator(messageCriteria(sessionId), recipient)), ImMessage.class));
        return result;
    }

    public ImMessage saveMessage(ImMessage input) {
        String sessionId = input.getSessionId();
        String type = specialType(sessionId);
        Long senderId = AccessGuard.userId();
        Long receiver;
        if (type != null) {
            Long owner = requireSpecial(sessionId);
            if (type.equals("orders") || type.equals("coupons")) throw new BizException(ErrorCode.FORBIDDEN);
            if ((student() || worker()) && mongoTemplate.findById(AccessGuard.tenantId() + ":" + sessionId, ImConversation.class) == null)
                remember(sessionId, type, owner, null, TITLES.get(type));
            receiver = admin() ? owner : 0L;
        } else {
            Map<?, ?> order = requireOrder(sessionId);
            Object other = senderId.toString().equals(String.valueOf(order.get("userId"))) ? order.get("workerId") : order.get("userId");
            if (other == null) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "师傅接单后可发送消息");
            receiver = Long.valueOf(other.toString());
        }
        if (input.getContent() == null || input.getContent().isBlank() || input.getContent().length() > 2000
                || input.getId() == null || !input.getId().matches("[a-zA-Z0-9-]{1,64}")) throw new BizException(ErrorCode.PARAM_ERROR);
        String id = AccessGuard.tenantId() + ":" + senderId + ":" + input.getId();
        Update update = new Update().setOnInsert("tenantId", AccessGuard.tenantId())
                .setOnInsert("sessionId", sessionId).setOnInsert("senderId", senderId).setOnInsert("receiverId", receiver)
                .setOnInsert("senderType", UserContext.get().getUserType()).setOnInsert("msgType", "TEXT")
                .setOnInsert("content", input.getContent().trim()).setOnInsert("createdAt", new Date());
        ImMessage message = mongoTemplate.findAndModify(Query.query(Criteria.where("_id").is(id)), update,
                FindAndModifyOptions.options().upsert(true).returnNew(true), ImMessage.class);
        if (message != null && (!sessionId.equals(message.getSessionId()) || !input.getContent().trim().equals(message.getContent())))
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "消息编号已用于另一条消息");
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(AccessGuard.tenantId() + ":" + sessionId)),
                new Update().max("updatedAt", message == null ? new Date() : message.getCreatedAt()), ImConversation.class);
        return message;
    }

    public List<ImMessage> getMessages(String sessionId, int page, int size) {
        authorize(sessionId);
        validatePage(page, size);
        Query query = Query.query(messageCriteria(sessionId));
        query.with(Sort.by(Sort.Direction.DESC, "createdAt", "_id")).skip((long)(page - 1) * size).limit(size);
        return mongoTemplate.find(query, ImMessage.class);
    }

    public void acknowledge(String sessionId) {
        authorize(sessionId);
        Criteria criteria = messageCriteria(sessionId);
        if (!sessionId.startsWith("orders-")) criteria.and("receiverId").is(admin() ? 0L : AccessGuard.userId());
        criteria.and("readAt").is(null);
        mongoTemplate.updateMulti(Query.query(criteria),
                new Update().set("readAt", new Date()), ImMessage.class);
    }

    public long unread() {
        return mongoTemplate.count(Query.query(tenantCriteria().and("receiverId").is(admin() ? 0L : AccessGuard.userId())
                .and("readAt").is(null)), ImMessage.class);
    }

    private void authorize(String sessionId) {
        if (specialType(sessionId) == null) requireOrder(sessionId);
        else requireSpecial(sessionId);
    }

    private String specialType(String sessionId) {
        if (sessionId == null) throw new BizException(ErrorCode.PARAM_ERROR);
        for (String type : TITLES.keySet()) if (sessionId.startsWith(type + "-")) return type;
        return null;
    }

    private Long requireSpecial(String sessionId) {
        String type = specialType(sessionId);
        if (type == null || !sessionId.substring(type.length() + 1).matches("[1-9][0-9]{0,18}")) throw new BizException(ErrorCode.FORBIDDEN);
        long owner;
        try { owner = Long.parseLong(sessionId.substring(type.length() + 1)); }
        catch (NumberFormatException invalid) { throw new BizException(ErrorCode.FORBIDDEN); }
        if ((student() || worker()) && owner == AccessGuard.userId()) return owner;
        if (admin() && (type.equals("support") || type.equals("school"))) {
            if (mongoTemplate.findById(AccessGuard.tenantId() + ":" + sessionId, ImConversation.class) != null) return owner;
        }
        throw new BizException(ErrorCode.FORBIDDEN);
    }

    private Map<?, ?> requireOrder(String sessionId) {
        com.sharecampus.common.core.model.Result<Map<String, Object>> response;
        try {
            response = sessionId.startsWith("maintenance-")
                    ? orderClient.maintenance(parseMaintenanceId(sessionId)) : orderClient.detail(sessionId);
        } catch (feign.FeignException denied) {
            if (denied.status() >= 400 && denied.status() < 500) throw new BizException(ErrorCode.FORBIDDEN);
            throw denied;
        }
        String key = sessionId.startsWith("maintenance-") ? "request" : "order";
        if (response == null || response.getCode() != 200 || response.getData() == null
                || !(response.getData().get(key) instanceof Map<?, ?> order)) throw new BizException(ErrorCode.FORBIDDEN);
        String userId = AccessGuard.userId().toString();
        if (!userId.equals(String.valueOf(order.get("userId"))) && !userId.equals(String.valueOf(order.get("workerId"))))
            throw new BizException(ErrorCode.FORBIDDEN);
        return order;
    }

    private Long parseMaintenanceId(String sessionId) {
        try { return Long.valueOf(sessionId.substring("maintenance-".length())); }
        catch (NumberFormatException invalid) { throw new BizException(ErrorCode.PARAM_ERROR); }
    }

    private Criteria messageCriteria(String sessionId) {
        // 旧订单系统卡片继续在订单助手中可见，原订单聊天保留原会话编号。
        if (sessionId.startsWith("orders-")) return tenantCriteria().and("receiverId").is(AccessGuard.userId())
                .and("senderId").is(0L).and("systemChannel").ne("coupons");
        return tenantCriteria().and("sessionId").is(sessionId);
    }

    private Criteria tenantCriteria() {
        if (AccessGuard.tenantId() == 0) return new Criteria().orOperator(Criteria.where("tenantId").is(0L), Criteria.where("tenantId").is(null));
        return Criteria.where("tenantId").is(AccessGuard.tenantId());
    }

    private void validatePage(int page, int size) {
        if (page < 1 || page > 10000 || size < 1 || size > 100) throw new BizException(ErrorCode.PARAM_ERROR);
    }

    public List<Map<String, Object>> students(long afterId) {
        AccessGuard.requireRole("ADMIN");
        return contacts.students(afterId).getData();
    }

    public Map<String, Object> contactStudent(Long studentId) {
        AccessGuard.requireRole("ADMIN");
        String sessionId = "school-" + studentId;
        remember(sessionId, "school", studentId, null, TITLES.get("school"));
        return sessionInfo(sessionId);
    }

    public List<String> pullOffline(Long userId) {
        if (!AccessGuard.userId().equals(userId)) throw new BizException(ErrorCode.FORBIDDEN);
        return redisTemplate.opsForList().range("im:offline:" + AccessGuard.tenantId() + ":" + userId, 0, 99);
    }
}
