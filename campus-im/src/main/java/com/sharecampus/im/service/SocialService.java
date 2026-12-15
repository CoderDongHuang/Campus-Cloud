package com.sharecampus.im.service;

import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.security.*;
import com.sharecampus.im.entity.*;
import com.sharecampus.im.feign.ContactClient;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SocialService {
    private final MongoTemplate mongo;
    private final ContactClient contacts;

    public boolean social(String sessionId) {
        return sessionId != null && (sessionId.startsWith("friend-") || sessionId.startsWith("group-"));
    }

    private void userRole() {
        if (UserContext.get() == null || !Set.of("STUDENT", "WORKER").contains(UserContext.get().getUserType()))
            throw new BizException(ErrorCode.FORBIDDEN);
    }

    private String pair(Long other) {
        Long user = AccessGuard.userId();
        if (other == null || other < 1 || other.equals(user)) throw new BizException(ErrorCode.PARAM_ERROR);
        return "friend-" + Math.min(user, other) + "-" + Math.max(user, other);
    }

    private String id(String session) {
        return AccessGuard.tenantId() + ":" + session;
    }

    public Map<String, Object> person(Long userId) {
        var response = contacts.contact(userId);
        if (response == null || response.getCode() != 200 || response.getData() == null)
            throw new BizException(ErrorCode.USER_NOT_FOUND);
        var data = new HashMap<>(response.getData());
        data.remove("phone");
        return data;
    }

    public List<Map<String, Object>> search(String keyword) {
        userRole();
        if (keyword == null || keyword.trim().length() < 3 || keyword.trim().length() > 50)
            throw new BizException(ErrorCode.PARAM_ERROR);
        var response = contacts.search(keyword.trim());
        if (response == null || response.getCode() != 200 || response.getData() == null)
            throw new BizException(ErrorCode.PARAM_ERROR, "联系人查询失败");
        return response.getData().stream().filter(row -> !AccessGuard.userId().toString().equals(String.valueOf(row.get("id")))).toList();
    }

    public List<Map<String, Object>> friends() {
        userRole();
        var query = Query.query(Criteria.where("tenantId").is(AccessGuard.tenantId()).and("status").is("ACCEPTED")
                .orOperator(Criteria.where("firstId").is(AccessGuard.userId()), Criteria.where("secondId").is(AccessGuard.userId())));
        return mongo.find(query, ImFriendship.class).stream().map(row -> {
            Long other = row.getFirstId().equals(AccessGuard.userId()) ? row.getSecondId() : row.getFirstId();
            var person = person(other);
            person.put("sessionId", row.getId().substring(row.getId().indexOf(':') + 1));
            return person;
        }).toList();
    }

    public List<Map<String, Object>> requests() {
        userRole();
        var query = Query.query(Criteria.where("tenantId").is(AccessGuard.tenantId()).and("status").is("PENDING")
                .and("requesterId").ne(AccessGuard.userId())
                .orOperator(Criteria.where("firstId").is(AccessGuard.userId()), Criteria.where("secondId").is(AccessGuard.userId())))
                .with(Sort.by(Sort.Direction.DESC, "updatedAt"));
        return mongo.find(query, ImFriendship.class).stream().map(row -> {
            var person = person(row.getRequesterId());
            person.put("requestedAt", row.getUpdatedAt());
            return person;
        }).toList();
    }

    public String request(Long other) {
        userRole();
        String session = pair(other);
        var data = person(other);
        if (!Set.of("STUDENT", "WORKER").contains(String.valueOf(data.get("userType")))) throw new BizException(ErrorCode.FORBIDDEN);
        Query query = Query.query(Criteria.where("_id").is(id(session)));
        Update update = new Update().setOnInsert("tenantId", AccessGuard.tenantId())
                .setOnInsert("firstId", Math.min(AccessGuard.userId(), other)).setOnInsert("secondId", Math.max(AccessGuard.userId(), other))
                .setOnInsert("requesterId", AccessGuard.userId()).setOnInsert("status", "PENDING").setOnInsert("updatedAt", new Date());
        var row = mongo.findAndModify(query, update, FindAndModifyOptions.options().upsert(true).returnNew(true), ImFriendship.class);
        if ("REJECTED".equals(row.getStatus())) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(row.getId()).and("status").is("REJECTED")),
                    new Update().set("status", "PENDING").set("requesterId", AccessGuard.userId()).set("updatedAt", new Date()), ImFriendship.class);
        }
        return session;
    }

    public String decide(Long other, boolean accepted) {
        userRole();
        String session = pair(other);
        var query = Query.query(Criteria.where("_id").is(id(session)).and("requesterId").is(other).and("status").is("PENDING"));
        var changed = mongo.findAndModify(query, new Update().set("status", accepted ? "ACCEPTED" : "REJECTED").set("updatedAt", new Date()),
                FindAndModifyOptions.options().returnNew(true), ImFriendship.class);
        if (changed == null) {
            var existing = mongo.findById(id(session), ImFriendship.class);
            if (!accepted || existing == null || !"ACCEPTED".equals(existing.getStatus()))
                throw new BizException(ErrorCode.PARAM_ERROR, "好友申请已变化，请重新查看");
        }
        if (accepted) ensureDirect(session, other);
        return session;
    }

    private void ensureDirect(String session, Long other) {
        mongo.upsert(Query.query(Criteria.where("_id").is(id(session))), new Update()
                .setOnInsert("tenantId", AccessGuard.tenantId()).setOnInsert("sessionId", session).setOnInsert("type", "friend")
                .setOnInsert("memberIds", List.of(AccessGuard.userId(), other)).setOnInsert("updatedAt", new Date()), ImConversation.class);
    }

    public ImConversation require(String session) {
        userRole();
        if (!social(session)) throw new BizException(ErrorCode.FORBIDDEN);
        if (session.startsWith("friend-")) {
            var friendship = mongo.findById(id(session), ImFriendship.class);
            if (friendship == null || !"ACCEPTED".equals(friendship.getStatus())
                    || !Set.of(friendship.getFirstId(), friendship.getSecondId()).contains(AccessGuard.userId()))
                throw new BizException(ErrorCode.FORBIDDEN);
            ensureDirect(session, friendship.getFirstId().equals(AccessGuard.userId()) ? friendship.getSecondId() : friendship.getFirstId());
        }
        var row = mongo.findById(id(session), ImConversation.class);
        if (row == null || row.isDissolved() || row.getMemberIds() == null || !row.getMemberIds().contains(AccessGuard.userId()))
            throw new BizException(ErrorCode.FORBIDDEN);
        return row;
    }

    public Map<String, Object> info(String session) {
        var row = require(session);
        var result = new HashMap<String, Object>();
        result.put("type", row.getType());
        if ("friend".equals(row.getType())) {
            Long other = row.getMemberIds().stream().filter(user -> !user.equals(AccessGuard.userId())).findFirst().orElseThrow();
            var contact = person(other);
            result.put("contact", contact);
            result.put("title", contact.get("nickname"));
        } else {
            result.put("title", row.getTitle());
            result.put("ownerId", row.getOwnerId());
            result.put("members", row.getMemberIds().stream().map(this::person).toList());
            if (AccessGuard.userId().equals(row.getOwnerId()))
                result.put("joinRequests", row.getJoinRequests() == null ? List.of() : row.getJoinRequests().stream().map(this::person).toList());
        }
        return result;
    }

    public String createGroup(String name, List<Long> selected, String requestId) {
        userRole();
        validateName(name);
        if (requestId == null || !requestId.matches("[a-zA-Z0-9-]{1,64}") || selected == null || selected.isEmpty() || selected.size() > 49)
            throw new BizException(ErrorCode.PARAM_ERROR);
        var existing = mongo.findOne(Query.query(Criteria.where("tenantId").is(AccessGuard.tenantId())
                .and("ownerId").is(AccessGuard.userId()).and("sessionId").is("group-" + AccessGuard.userId() + "-" + requestId)), ImConversation.class);
        if (existing != null) {
            require(existing.getSessionId());
            return existing.getSessionId();
        }
        var friends = friends().stream().map(row -> Long.valueOf(row.get("id").toString())).toList();
        if (!friends.containsAll(selected)) throw new BizException(ErrorCode.FORBIDDEN, "请选择已添加的同校好友");
        var members = new LinkedHashSet<>(selected);
        members.add(AccessGuard.userId());
        String session = "group-" + AccessGuard.userId() + "-" + requestId;
        mongo.upsert(Query.query(Criteria.where("_id").is(id(session))), new Update()
                .setOnInsert("tenantId", AccessGuard.tenantId()).setOnInsert("sessionId", session).setOnInsert("type", "group")
                .setOnInsert("ownerId", AccessGuard.userId()).setOnInsert("title", name.trim()).setOnInsert("memberIds", members)
                .setOnInsert("joinRequests", List.of()).setOnInsert("version", 0L).setOnInsert("updatedAt", new Date()), ImConversation.class);
        return session;
    }

    private void validateName(String name) {
        if (name == null || name.isBlank() || name.trim().length() > 40) throw new BizException(ErrorCode.PARAM_ERROR, "群名称需为 1 至 40 字");
    }

    public void groupAction(String session, String action, Long target, String name) {
        var group = require(session);
        if (!"group".equals(group.getType())) throw new BizException(ErrorCode.FORBIDDEN);
        boolean owner = AccessGuard.userId().equals(group.getOwnerId());
        if (!"leave".equals(action) && !owner) throw new BizException(ErrorCode.FORBIDDEN);
        var update = new Update();
        switch (action) {
            case "rename" -> { validateName(name); update.set("title", name.trim()); }
            case "transfer" -> {
                if (target == null || target.equals(AccessGuard.userId()) || !group.getMemberIds().contains(target)) throw new BizException(ErrorCode.PARAM_ERROR);
                update.set("ownerId", target);
            }
            case "remove" -> {
                if (target == null || target.equals(group.getOwnerId()) || !group.getMemberIds().contains(target)) throw new BizException(ErrorCode.PARAM_ERROR);
                update.pull("memberIds", target);
            }
            case "leave" -> {
                if (owner) throw new BizException(ErrorCode.PARAM_ERROR, "请先转让群主或解散群聊");
                update.pull("memberIds", AccessGuard.userId());
            }
            case "dissolve" -> update.set("dissolved", true);
            case "add" -> {
                if (target == null || group.getMemberIds().size() >= 50) throw new BizException(ErrorCode.PARAM_ERROR, "群人数已满");
                var friendship = mongo.findById(id(pair(target)), ImFriendship.class);
                if (friendship == null || !"ACCEPTED".equals(friendship.getStatus()))
                    throw new BizException(ErrorCode.FORBIDDEN, "请选择已添加的同校好友");
                update.addToSet("memberIds", target).pull("joinRequests", target);
            }
            case "approve" -> {
                if (target == null || group.getJoinRequests() == null || !group.getJoinRequests().contains(target) || group.getMemberIds().size() >= 50)
                    throw new BizException(ErrorCode.PARAM_ERROR, "入群申请已变化或人数已满");
                person(target);
                update.addToSet("memberIds", target).pull("joinRequests", target);
            }
            case "reject" -> {
                if (target == null) throw new BizException(ErrorCode.PARAM_ERROR);
                update.pull("joinRequests", target);
            }
            default -> throw new BizException(ErrorCode.PARAM_ERROR);
        }
        update.inc("version", 1).set("updatedAt", new Date());
        if (mongo.updateFirst(Query.query(Criteria.where("_id").is(group.getId()).and("version").is(group.getVersion())
                .and("dissolved").ne(true)), update, ImConversation.class).getModifiedCount() != 1)
            throw new BizException(ErrorCode.PARAM_ERROR, "群信息已变化，请刷新后重试");
    }

    public Map<String, Object> invite(String session) {
        userRole();
        if (session != null && !session.isBlank()) {
            var group = require(session);
            if (!"group".equals(group.getType()) || !AccessGuard.userId().equals(group.getOwnerId())) throw new BizException(ErrorCode.FORBIDDEN);
        }
        String token = UUID.randomUUID().toString();
        var expiry = new Date(System.currentTimeMillis() + 7 * 86400000L);
        var row = new org.bson.Document("_id", token).append("tenantId", AccessGuard.tenantId()).append("ownerId", AccessGuard.userId())
                .append("sessionId", session == null ? "" : session).append("expiresAt", expiry);
        mongo.insert(row, "im_invite");
        return Map.of("token", token, "expiresAt", expiry);
    }

    private org.bson.Document invitation(String token) {
        userRole();
        if (token == null || !token.matches("[a-f0-9-]{36}")) throw new BizException(ErrorCode.PARAM_ERROR);
        var row = mongo.findOne(Query.query(Criteria.where("_id").is(token).and("tenantId").is(AccessGuard.tenantId())
                .and("expiresAt").gt(new Date())), org.bson.Document.class, "im_invite");
        if (row == null) throw new BizException(ErrorCode.NOT_FOUND, "二维码已失效或来自其他学校");
        return row;
    }

    public Map<String, Object> resolve(String token, boolean join) {
        var row = invitation(token);
        String session = row.getString("sessionId");
        Long owner = row.getLong("ownerId");
        if (session.isBlank()) return Map.of("type", "person", "person", person(owner));
        var group = mongo.findOne(Query.query(Criteria.where("_id").is(id(session)).and("dissolved").ne(true)
                .and("ownerId").is(owner)), ImConversation.class);
        if (group == null) throw new BizException(ErrorCode.NOT_FOUND, "群邀请已失效");
        boolean member = group.getMemberIds().contains(AccessGuard.userId());
        if (join && !member) {
            if (group.getMemberIds().size() >= 50) throw new BizException(ErrorCode.PARAM_ERROR, "群人数已满");
            var updated = mongo.updateFirst(Query.query(Criteria.where("_id").is(group.getId()).and("dissolved").ne(true)
                            .and("ownerId").is(owner).and("version").is(group.getVersion())),
                    new Update().addToSet("joinRequests", AccessGuard.userId()).inc("version", 1), ImConversation.class);
            if (updated.getMatchedCount() == 0) throw new BizException(ErrorCode.PARAM_ERROR, "群信息已变化，请重新扫码");
        }
        return Map.of("type", "group", "sessionId", session, "title", group.getTitle(), "member", member);
    }
}
