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
    private final SocialService social;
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
        if (social.social(sessionId)) social.require(sessionId);
        else if (sessionId.startsWith("ORD") || sessionId.startsWith("maintenance-")) {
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
        mongoTemplate.updateFirst(preferenceQuery(sessionId), new Update().unset("hiddenAt"), ImSessionPreference.class);
        return sessionInfo(sessionId);
    }

    public List<Map<String, Object>> sessions(int page, int size) {
        validatePage(page, size);
        if (!admin()) discoverLegacySessions(page, size);
        List<Map<String, Object>> result = new ArrayList<>();
        if (student() || worker()) {
            for (String type : List.of("orders", "support", "coupons", "school")) {
                String sessionId = type + "-" + AccessGuard.userId();
                if (type.equals("support") || type.equals("school"))
                    remember(sessionId, type, AccessGuard.userId(), null, TITLES.get(type));
                result.add(sessionInfo(sessionId));
            }
        }
        Criteria access = admin() ? Criteria.where("type").in("support", "school")
                : new Criteria().orOperator(Criteria.where("studentId").is(AccessGuard.userId()),
                        Criteria.where("workerId").is(AccessGuard.userId()), Criteria.where("memberIds").is(AccessGuard.userId()));
        Query query = Query.query(new Criteria().andOperator(tenantCriteria(), access));
        if (!admin()) query.addCriteria(Criteria.where("type").nin("support", "school"));
        query.addCriteria(Criteria.where("dissolved").ne(true));
        query.with(Sort.by(Sort.Direction.DESC, "updatedAt", "_id"));
        for (ImConversation conversation : mongoTemplate.find(query, ImConversation.class)) {
            try { result.add(sessionInfo(conversation.getSessionId())); }
            catch (BizException revoked) { /* 已撤销的订单参与关系不再显示。 */ }
        }
        result.removeIf(item -> {
            ImSessionPreference preference = preference((String) item.get("sessionId"));
            Date last = (Date) item.get("updatedAt");
            return preference != null && preference.getHiddenAt() != null
                    && (last == null || !last.after(preference.getHiddenAt()));
        });
        result.sort(Comparator.<Map<String, Object>, Boolean>comparing(item -> Boolean.TRUE.equals(item.get("pinned"))).reversed()
                .thenComparing(item -> (Date) item.get("updatedAt"), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(item -> (String) item.get("sessionId")));
        long start = (long) (page - 1) * size;
        if (start >= result.size()) return List.of();
        return new ArrayList<>(result.subList((int) start, Math.min(result.size(), (int) start + size)));
    }

    private Query preferenceQuery(String sessionId) {
        return Query.query(Criteria.where("_id").is(AccessGuard.tenantId() + ":" + AccessGuard.userId() + ":" + sessionId));
    }

    private ImSessionPreference preference(String sessionId) {
        return mongoTemplate.findOne(preferenceQuery(sessionId), ImSessionPreference.class);
    }

    private Update preferenceUpdate(String sessionId) {
        return new Update().setOnInsert("tenantId", AccessGuard.tenantId())
                .setOnInsert("userId", AccessGuard.userId()).setOnInsert("sessionId", sessionId);
    }

    public void pin(String sessionId, boolean pinned) {
        authorize(sessionId);
        mongoTemplate.upsert(preferenceQuery(sessionId), preferenceUpdate(sessionId).set("pinned", pinned), ImSessionPreference.class);
    }

    public void hide(String sessionId) {
        authorize(sessionId);
        mongoTemplate.upsert(preferenceQuery(sessionId), preferenceUpdate(sessionId)
                .set("hiddenAt", new Date()).set("pinned", false), ImSessionPreference.class);
    }

    public Map<String, Object> supportAction(String sessionId, String action, Map<String, Object> body) {
        if (!"support".equals(specialType(sessionId))) throw new BizException(ErrorCode.FORBIDDEN);
        requireSpecial(sessionId);
        String conversationId = AccessGuard.tenantId() + ":" + sessionId;
        Criteria criteria = Criteria.where("_id").is(conversationId);
        Update update = new Update();
        Date now = new Date();
        switch (action) {
            case "request" -> {
                if (!student() && !worker()) throw new BizException(ErrorCode.FORBIDDEN);
                ImConversation current = mongoTemplate.findById(conversationId, ImConversation.class);
                if (current == null) throw new BizException(ErrorCode.FORBIDDEN);
                Map<String, Object> previous = current.getSupport();
                if (previous != null && !"ENDED".equals(previous.get("status")))
                    throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "已有人工客服请求");
                criteria.and("support.id").is(previous == null ? null : previous.get("id"));
                criteria.and("support.status").in(null, "ENDED");
                criteria.and("support.score").is(previous == null ? null : previous.get("score"));
                if (previous != null) update.push("supportHistory", previous);
                update.set("support", Map.of("id", UUID.randomUUID().toString(), "status", "WAITING", "requestedAt", now));
            }
            case "claim" -> {
                AccessGuard.requireRole("ADMIN");
                criteria.and("support.status").is("WAITING");
                update.set("support.status", "ACTIVE").set("support.adminId", AccessGuard.userId()).set("support.startedAt", now);
            }
            case "end" -> {
                AccessGuard.requireRole("ADMIN");
                criteria.and("support.status").is("ACTIVE").and("support.adminId").is(AccessGuard.userId());
                update.set("support.status", "ENDED").set("support.endedAt", now);
            }
            case "rate" -> {
                if (!student() && !worker()) throw new BizException(ErrorCode.FORBIDDEN);
                Object score = body == null ? null : body.get("score");
                Object id = body == null ? null : body.get("id");
                if (!(score instanceof Number) || ((Number) score).doubleValue() != ((Number) score).intValue()
                        || ((Number) score).intValue() < 1 || ((Number) score).intValue() > 5 || !(id instanceof String))
                    throw new BizException(ErrorCode.PARAM_ERROR);
                criteria.and("support.status").is("ENDED").and("support.id").is(id).and("support.score").is(null);
                update.set("support.score", ((Number) score).intValue()).set("support.ratedAt", now);
            }
            default -> throw new BizException(ErrorCode.PARAM_ERROR);
        }
        update.max("updatedAt", now);
        ImConversation changed = mongoTemplate.findAndModify(Query.query(criteria), update,
                FindAndModifyOptions.options().returnNew(true), ImConversation.class);
        if (changed == null) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "客服状态已变化，请刷新后重试");
        return sessionInfo(sessionId);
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
        Map<String, Object> socialInfo = null;
        if (social.social(sessionId)) {
            socialInfo = social.info(sessionId);
            type = String.valueOf(socialInfo.get("type"));
            title = String.valueOf(socialInfo.get("title"));
            if (socialInfo.get("contact") instanceof Map<?, ?> person) {
                contact = new HashMap<>();
                for (var entry : person.entrySet()) contact.put(entry.getKey().toString(), entry.getValue());
            }
        } else if (type != null) {
            Long owner = requireSpecial(sessionId);
            title = TITLES.get(type);
            if (admin()) {
                ImConversation conversation = mongoTemplate.findById(AccessGuard.tenantId() + ":" + sessionId, ImConversation.class);
                title += " · " + (conversation == null ? owner : conversation.getStudentName());
                var response = contacts.contact(owner);
                if (response != null && response.getCode() == 200) contact = response.getData();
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
        if (socialInfo != null) result.putAll(socialInfo);
        result.put("sessionId", sessionId);
        result.put("type", type);
        result.put("title", title);
        result.put("contact", contact);
        ImSessionPreference preference = preference(sessionId);
        result.put("pinned", preference != null && preference.isPinned());
        result.put("muted", preference != null && preference.isMuted());
        result.put("background", preference == null ? null : preference.getBackground());
        result.put("clearedAt", preference == null ? null : preference.getClearedAt());
        Date updatedAt = last == null ? null : last.getCreatedAt();
        if (type.equals("support")) {
            ImConversation conversation = mongoTemplate.findById(AccessGuard.tenantId() + ":" + sessionId, ImConversation.class);
            if (conversation != null && conversation.getSupport() != null && conversation.getUpdatedAt() != null
                    && (updatedAt == null || conversation.getUpdatedAt().after(updatedAt))) updatedAt = conversation.getUpdatedAt();
            result.put("support", conversation == null ? null : conversation.getSupport());
            if (admin()) result.put("supportHistory", conversation == null ? null : conversation.getSupportHistory());
        }
        result.put("relatedSession", type.equals("order") || type.equals("maintenance") ? sessionId : null);
        result.put("readOnly", type.equals("orders") || type.equals("coupons"));
        result.put("lastMessage", last == null ? "" : "IMAGE".equals(last.getMsgType()) ? "[图片]"
                : "ORDER_CARD".equals(last.getMsgType()) ? "[订单] " + last.getContent() : last.getContent());
        result.put("updatedAt", updatedAt);
        Criteria recipient = unreadCriteria(sessionId);
        result.put("unread", mongoTemplate.count(Query.query(new Criteria().andOperator(messageCriteria(sessionId), recipient)), ImMessage.class));
        return result;
    }

    public ImMessage saveMessage(ImMessage input) {
        String sessionId = input.getSessionId();
        String type = specialType(sessionId);
        Long senderId = AccessGuard.userId();
        Long receiver;
        List<Long> recipients = null;
        if (social.social(sessionId)) {
            var conversation = social.require(sessionId);
            recipients = conversation.getMemberIds().stream().filter(user -> !user.equals(senderId)).toList();
            receiver = "group".equals(conversation.getType()) ? null : recipients.get(0);
        } else if (type != null) {
            Long owner = requireSpecial(sessionId);
            if (type.equals("orders") || type.equals("coupons")) throw new BizException(ErrorCode.FORBIDDEN);
            if ((student() || worker()) && mongoTemplate.findById(AccessGuard.tenantId() + ":" + sessionId, ImConversation.class) == null)
                remember(sessionId, type, owner, null, TITLES.get(type));
            if (type.equals("support")) {
                ImConversation conversation = mongoTemplate.findById(AccessGuard.tenantId() + ":" + sessionId, ImConversation.class);
                Map<String, Object> support = conversation == null ? null : conversation.getSupport();
                String status = support == null ? "" : String.valueOf(support.get("status"));
                if (admin() && !("ACTIVE".equals(status) && String.valueOf(AccessGuard.userId()).equals(String.valueOf(support.get("adminId")))))
                    throw new BizException(ErrorCode.FORBIDDEN.getCode(), "请先接入人工服务");
            }
            receiver = admin() ? owner : 0L;
        } else {
            Map<?, ?> order = requireOrder(sessionId);
            Object other = senderId.toString().equals(String.valueOf(order.get("userId"))) ? order.get("workerId") : order.get("userId");
            if (other == null) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "师傅接单后可发送消息");
            receiver = Long.valueOf(other.toString());
        }
        if (input.getContent() == null || input.getContent().isBlank() || input.getContent().length() > 2000
                || input.getId() == null || !input.getId().matches("[a-zA-Z0-9-]{1,64}")) throw new BizException(ErrorCode.PARAM_ERROR);
        String messageType = input.getMsgType() == null ? "TEXT" : input.getMsgType();
        if (!Set.of("TEXT", "IMAGE", "ORDER_CARD").contains(messageType)) throw new BizException(ErrorCode.PARAM_ERROR);
        String content = input.getContent().trim();
        if (messageType.equals("IMAGE")) {
            String prefix = "/api/v1/file/" + AccessGuard.tenantId() + "_" + senderId + "_";
            if (!content.startsWith(prefix) || !content.substring(prefix.length()).matches("[a-zA-Z0-9-]+[.](png|jpg|jpeg|webp)"))
                throw new BizException(ErrorCode.FORBIDDEN);
        }
        if (messageType.equals("ORDER_CARD")) {
            if (!sessionId.equals(content) && !sessionId.startsWith("support-") && !sessionId.startsWith("school-")
                    && !sessionId.startsWith("friend-"))
                throw new BizException(ErrorCode.FORBIDDEN, "请在订单沟通、好友私聊或客服会话中发送订单");
            Map<?, ?> order = requireOrder(content, admin() ? requireSpecial(sessionId) : senderId);
            if (sessionId.startsWith("friend-") && !receiver.toString().equals(String.valueOf(order.get("userId")))
                    && !receiver.toString().equals(String.valueOf(order.get("workerId"))))
                throw new BizException(ErrorCode.FORBIDDEN, "只能与此订单的学生或师傅分享订单");
        }
        String id = AccessGuard.tenantId() + ":" + senderId + ":" + input.getId();
        Update update = new Update().setOnInsert("tenantId", AccessGuard.tenantId())
                .setOnInsert("sessionId", sessionId).setOnInsert("senderId", senderId).setOnInsert("receiverId", receiver)
                .setOnInsert("senderType", UserContext.get().getUserType()).setOnInsert("msgType", messageType)
                .setOnInsert("content", input.getContent().trim()).setOnInsert("createdAt", new Date());
        if (recipients != null && receiver == null) update.setOnInsert("recipientIds", recipients);
        ImMessage message = mongoTemplate.findAndModify(Query.query(Criteria.where("_id").is(id)), update,
                FindAndModifyOptions.options().upsert(true).returnNew(true), ImMessage.class);
        if (message != null && (!sessionId.equals(message.getSessionId()) || !content.equals(message.getContent()) || !messageType.equals(message.getMsgType())))
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "消息编号已用于另一条消息");
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(AccessGuard.tenantId() + ":" + sessionId)),
                new Update().max("updatedAt", message == null ? new Date() : message.getCreatedAt()), ImConversation.class);
        return message;
    }

    public List<ImMessage> getMessages(String sessionId, int page, int size) {
        return searchMessages(sessionId, page, size, null);
    }

    public List<ImMessage> searchMessages(String sessionId, int page, int size, String keyword) {
        authorize(sessionId);
        validatePage(page, size);
        Query query = Query.query(messageCriteria(sessionId));
        if (keyword != null && !keyword.isBlank()) {
            if (keyword.length() > 100) throw new BizException(ErrorCode.PARAM_ERROR);
            query.addCriteria(Criteria.where("content").regex(java.util.regex.Pattern.quote(keyword.trim()), "i"));
        }
        query.with(Sort.by(Sort.Direction.DESC, "createdAt", "_id")).skip((long)(page - 1) * size).limit(size);
        return mongoTemplate.find(query, ImMessage.class);
    }

    public void acknowledge(String sessionId) {
        authorize(sessionId);
        Criteria criteria = messageCriteria(sessionId);
        if (sessionId.startsWith("group-")) {
            criteria.and("recipientIds").is(AccessGuard.userId()).and("readBy").ne(AccessGuard.userId());
            mongoTemplate.updateMulti(Query.query(criteria), new Update().addToSet("readBy", AccessGuard.userId()), ImMessage.class);
            return;
        }
        if (!sessionId.startsWith("orders-")) criteria.and("receiverId").is(admin() ? 0L : AccessGuard.userId());
        criteria.and("readAt").is(null);
        mongoTemplate.updateMulti(Query.query(criteria),
                new Update().set("readAt", new Date()), ImMessage.class);
    }

    public long unread() {
        long total = 0;
        for (int page = 1; ; page++) {
            var rows = sessions(page, 100);
            for (var row : rows) if (!Boolean.TRUE.equals(row.get("muted"))) total += ((Number) row.get("unread")).longValue();
            if (rows.size() < 100) return total;
        }
    }

    private void authorize(String sessionId) {
        if (social.social(sessionId)) social.require(sessionId);
        else if (specialType(sessionId) == null) requireOrder(sessionId);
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
        return requireOrder(sessionId, AccessGuard.userId());
    }

    private Map<?, ?> requireOrder(String sessionId, Long participantId) {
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
        String userId = participantId.toString();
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
        if (sessionId.startsWith("orders-")) return visibleCriteria(sessionId).and("receiverId").is(AccessGuard.userId())
                .and("senderId").is(0L).and("systemChannel").ne("coupons");
        var criteria = visibleCriteria(sessionId).and("sessionId").is(sessionId);
        if (sessionId.startsWith("group-")) return new Criteria().andOperator(criteria,
                new Criteria().orOperator(Criteria.where("senderId").is(AccessGuard.userId()), Criteria.where("recipientIds").is(AccessGuard.userId())));
        return criteria;
    }

    private Criteria visibleCriteria(String sessionId) {
        Criteria criteria = tenantCriteria();
        var preference = preference(sessionId);
        if (preference != null && preference.getClearedAt() != null) criteria.and("createdAt").gt(preference.getClearedAt());
        return criteria;
    }

    private Criteria unreadCriteria(String sessionId) {
        if (sessionId.startsWith("group-")) return Criteria.where("recipientIds").is(AccessGuard.userId()).and("readBy").ne(AccessGuard.userId());
        return Criteria.where("receiverId").is(admin() ? 0L : AccessGuard.userId()).and("readAt").is(null);
    }

    public void configure(String sessionId, Map<String, Object> body) {
        authorize(sessionId);
        if (body == null || body.isEmpty() || !Set.of("muted", "background").containsAll(body.keySet())) throw new BizException(ErrorCode.PARAM_ERROR);
        Update update = preferenceUpdate(sessionId);
        if (body.containsKey("muted")) {
            if (!(body.get("muted") instanceof Boolean)) throw new BizException(ErrorCode.PARAM_ERROR);
            update.set("muted", body.get("muted"));
        }
        if (body.containsKey("background")) {
            if (!(body.get("background") instanceof String background) || !Set.of("", "#f2f5f6", "#e9f2ec", "#ececfa", "#fff1e7").contains(background))
                throw new BizException(ErrorCode.PARAM_ERROR);
            update.set("background", background);
        }
        mongoTemplate.upsert(preferenceQuery(sessionId), update, ImSessionPreference.class);
    }

    public void clear(String sessionId) {
        authorize(sessionId);
        mongoTemplate.upsert(preferenceQuery(sessionId), preferenceUpdate(sessionId).set("clearedAt", new Date()), ImSessionPreference.class);
    }

    public void report(String sessionId, String reason, String requestId) {
        authorize(sessionId);
        if (reason == null || reason.isBlank() || reason.length() > 1000 || requestId == null || !requestId.matches("[a-zA-Z0-9-]{1,64}"))
            throw new BizException(ErrorCode.PARAM_ERROR);
        mongoTemplate.upsert(Query.query(Criteria.where("_id").is(AccessGuard.tenantId() + ":" + AccessGuard.userId() + ":" + requestId)),
                new Update().setOnInsert("tenantId", AccessGuard.tenantId()).setOnInsert("userId", AccessGuard.userId())
                        .setOnInsert("sessionId", sessionId).setOnInsert("reason", reason.trim()).setOnInsert("createdAt", new Date())
                        .setOnInsert("status", "PENDING"), "im_report");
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

    public List<org.bson.Document> reports(int page) {
        AccessGuard.requireRole("ADMIN");
        validatePage(page, 30);
        return mongoTemplate.find(Query.query(Criteria.where("tenantId").is(AccessGuard.tenantId()))
                .with(Sort.by(Sort.Direction.DESC, "createdAt", "_id")).skip((page - 1L) * 30).limit(30), org.bson.Document.class, "im_report");
    }

    public void resolveReport(String id) {
        AccessGuard.requireRole("ADMIN");
        if (id == null || mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(id)
                .and("tenantId").is(AccessGuard.tenantId())), new Update().set("status", "RESOLVED")
                .set("handledBy", AccessGuard.userId()).set("handledAt", new Date()), "im_report").getMatchedCount() != 1)
            throw new BizException(ErrorCode.NOT_FOUND);
    }

    public List<String> pullOffline(Long userId) {
        if (!AccessGuard.userId().equals(userId)) throw new BizException(ErrorCode.FORBIDDEN);
        return redisTemplate.opsForList().range("im:offline:" + AccessGuard.tenantId() + ":" + userId, 0, 99);
    }
}
