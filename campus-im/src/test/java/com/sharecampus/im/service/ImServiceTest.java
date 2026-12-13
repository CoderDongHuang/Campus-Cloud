package com.sharecampus.im.service;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.im.entity.ImMessage;
import com.sharecampus.im.feign.OrderAccessClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImServiceTest {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final OrderAccessClient orders = mock(OrderAccessClient.class);
    private final com.sharecampus.im.feign.ContactClient contacts = mock(com.sharecampus.im.feign.ContactClient.class);
    private final ImService service = new ImService(mongo, mock(StringRedisTemplate.class), orders, contacts);

    @BeforeEach void identity() {
        UserContext context = new UserContext();
        context.setTenantId(3L);
        context.setUserId(7L);
        context.setUserType("STUDENT");
        UserContext.set(context);
        when(contacts.contact(7L)).thenReturn(Result.success(Map.of("userType","STUDENT","nickname","测试学生")));
    }
    @AfterEach void clear() { UserContext.clear(); }
    private void order() {
        when(orders.detail("ORD-1")).thenReturn(Result.success(Map.of("order", Map.of("userId", "7", "workerId", "9"))));
    }

    @Test void senderAndRecipientAreDerivedFromAuthorizedOrder() {
        order();
        ImMessage input = new ImMessage();
        input.setId("client-uuid");
        input.setSessionId("ORD-1");
        input.setSenderId(666L);
        input.setReceiverId(888L);
        input.setContent(" hello ");
        service.saveMessage(input);
        service.saveMessage(input);
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo, times(2)).findAndModify(query.capture(), update.capture(), any(FindAndModifyOptions.class), eq(ImMessage.class));
        assertEquals("3:7:client-uuid", query.getValue().getQueryObject().get("_id"));
        var fields = (org.bson.Document) update.getValue().getUpdateObject().get("$setOnInsert");
        assertEquals(7L, fields.get("senderId"));
        assertEquals(9L, fields.get("receiverId"));
        assertEquals(3L, fields.get("tenantId"));
        assertEquals("hello", fields.get("content"));
    }

    @Test void deniedSessionNeverReadsOrWritesMessages() {
        when(orders.detail("ORD-1")).thenReturn(Result.fail(403, "forbidden"));
        assertThrows(BizException.class, () -> service.getMessages("ORD-1", 1, 20));
        verifyNoInteractions(mongo);
    }

    @Test void historyUsesTenantAndStablePagination() {
        order();
        service.getMessages("ORD-1", 2, 20);
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(query.capture(), eq(ImMessage.class));
        assertEquals(3L, query.getValue().getQueryObject().get("tenantId"));
        assertEquals(20L, query.getValue().getSkip());
        assertEquals(-1, query.getValue().getSortObject().get("_id"));
    }

    @Test void readAcknowledgmentOnlyChangesCurrentRecipient() {
        order();
        service.acknowledge("ORD-1");
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).updateMulti(query.capture(), any(Update.class), eq(ImMessage.class));
        assertEquals(7L, query.getValue().getQueryObject().get("receiverId"));
        assertEquals(3L, query.getValue().getQueryObject().get("tenantId"));
    }

    @Test void supportReceiverIsSchoolQueueAndReadOnlyAssistantsRejectSending() {
        ImMessage input = new ImMessage();
        input.setId("support-uuid"); input.setContent("咨询"); input.setSessionId("support-7");
        service.saveMessage(input);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).findAndModify(any(Query.class), update.capture(), any(FindAndModifyOptions.class), eq(ImMessage.class));
        var fields = (org.bson.Document) update.getValue().getUpdateObject().get("$setOnInsert");
        assertEquals(0L, fields.get("receiverId"));
        input.setSessionId("orders-7");
        assertThrows(BizException.class, () -> service.saveMessage(input));
        assertThrows(BizException.class, () -> service.getMessages("school-8",1,20));
    }

    @Test void adminRequiresExistingSameTenantConversation() {
        UserContext.get().setUserType("ADMIN");
        UserContext.get().setUserId(10L);
        assertThrows(BizException.class, () -> service.getMessages("support-7",1,20));
        var conversation = new com.sharecampus.im.entity.ImConversation();
        conversation.setTenantId(3L); conversation.setStudentId(7L);
        when(mongo.findById("3:support-7",com.sharecampus.im.entity.ImConversation.class)).thenReturn(conversation);
        ImMessage input = new ImMessage();
        input.setId("reply-uuid"); input.setContent("本校回复"); input.setSessionId("support-7");
        service.saveMessage(input);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).findAndModify(any(Query.class),update.capture(),any(FindAndModifyOptions.class),eq(ImMessage.class));
        var fields = (org.bson.Document)update.getValue().getUpdateObject().get("$setOnInsert");
        assertEquals(7L,fields.get("receiverId"));
        assertEquals(10L,fields.get("senderId"));
    }

    @Test void workerCanReachBothSupportQueuesAndReceiveAdministratorReplies() {
        UserContext.get().setUserType("WORKER");
        when(contacts.contact(7L)).thenReturn(Result.success(Map.of("userType", "WORKER", "nickname", "测试师傅")));
        for (String type : java.util.List.of("support", "school")) {
            ImMessage input = new ImMessage();
            input.setId(type + "-worker-message");
            input.setContent("服务咨询");
            input.setSessionId(type + "-7");
            service.saveMessage(input);
        }
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo, times(2)).findAndModify(any(Query.class), update.capture(), any(FindAndModifyOptions.class), eq(ImMessage.class));
        for (Update captured : update.getAllValues()) {
            var fields = (org.bson.Document) captured.getUpdateObject().get("$setOnInsert");
            assertEquals(7L, fields.get("senderId"));
            assertEquals(0L, fields.get("receiverId"));
            assertEquals("WORKER", fields.get("senderType"));
        }
        assertThrows(BizException.class, () -> service.getMessages("support-8", 1, 20));
        UserContext.get().setUserType("ADMIN");
        UserContext.get().setUserId(10L);
        clearInvocations(mongo);
        for (String type : java.util.List.of("support", "school")) {
            var conversation = new com.sharecampus.im.entity.ImConversation();
            conversation.setTenantId(3L);
            conversation.setStudentId(7L);
            when(mongo.findById("3:" + type + "-7", com.sharecampus.im.entity.ImConversation.class)).thenReturn(conversation);
            ImMessage reply = new ImMessage();
            reply.setId(type + "-admin-reply");
            reply.setContent("已收到师傅咨询");
            reply.setSessionId(type + "-7");
            service.saveMessage(reply);
        }
        ArgumentCaptor<Update> replies = ArgumentCaptor.forClass(Update.class);
        verify(mongo, times(2)).findAndModify(any(Query.class), replies.capture(), any(FindAndModifyOptions.class), eq(ImMessage.class));
        for (Update captured : replies.getAllValues()) {
            var fields = (org.bson.Document) captured.getUpdateObject().get("$setOnInsert");
            assertEquals(10L, fields.get("senderId"));
            assertEquals(7L, fields.get("receiverId"));
        }
    }
}
