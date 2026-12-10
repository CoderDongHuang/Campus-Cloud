package com.sharecampus.notify.service;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.mq.*;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.notify.entity.*;
import com.sharecampus.notify.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
@Service
@RequiredArgsConstructor
public class NotifyService {
    private final MessageRecordMapper recordMapper;
    private final UserMessageMapper userMessageMapper;
    private final NotificationChannel channel;

    @Transactional
    @RabbitListener(queues = MqConstants.NOTIFY_INBOX_QUEUE)
    public void handleInbox(MqMessage message) {
        message.withTenant(() -> persist(message, false));
    }

    @Transactional
    @RabbitListener(queues = MqConstants.NOTIFY_SMS_QUEUE)
    public void handleSms(MqMessage message) {
        message.withTenant(() -> persist(message, true));
    }

    private void persist(MqMessage message, boolean sms) {
        String[] parts = message.getData().split(":", 2);
        if (parts.length != 2) throw new IllegalArgumentException("通知缺少收件用户");
        Long userId = Long.valueOf(parts[1]);
        String eventKey = message.getMessageId() + (sms ? ":SMS" : ":INBOX");
        String title = message.getType().contains("paid") ? "订单支付成功"
                : message.getType().contains("completed") ? "服务已完成"
                : message.getType().startsWith("maintenance.sla") ? "校园维修时限提醒"
                : "订单通知";
        MessageRecord record = new MessageRecord();
        record.setId(cn.hutool.core.util.IdUtil.getSnowflake().nextId());
        record.setEventKey(eventKey);
        record.setTenantId(AccessGuard.tenantId());
        record.setUserId(userId);
        record.setType(sms ? channel.type() : "INBOX");
        record.setTitle(title);
        record.setContent(parts[0]);
        record.setStatus(sms && !"SMS_MOCK".equals(channel.type()) ? 0 : 1);
        record.setAttempts(0);
        if (sms && "SMS_MOCK".equals(channel.type())) record.setProviderReceipt(channel.send(record));
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        record.setIsDeleted(0);
        if (recordMapper.insertOnce(record) == 0) return;
        if (sms) return;
        UserMessage inbox = new UserMessage();
        inbox.setTenantId(AccessGuard.tenantId());
        inbox.setUserId(userId);
        inbox.setTitle(title);
        inbox.setContent(message.getType().startsWith("maintenance.sla")
                ? "校园维修工单 " + parts[0] + " 已超出服务时限，请查看处理进度"
                : "订单 " + parts[0] + " " + title);
        inbox.setMsgType("INBOX");
        inbox.setIsRead(0);
        inbox.setCreateTime(LocalDateTime.now());
        inbox.setIsDeleted(0);
        userMessageMapper.insert(inbox);
    }

    public List<MessageRecord> myMessages(Long userId) {
        return recordMapper.selectList(new LambdaQueryWrapper<MessageRecord>().eq(MessageRecord::getUserId, userId).orderByDesc(MessageRecord::getCreateTime));
    }
    public List<UserMessage> myInbox(Long userId, int page, int size) {
        if (page < 1 || size < 1 || size > 100) throw new IllegalArgumentException("分页参数无效");
        return userMessageMapper.selectList(new LambdaQueryWrapper<UserMessage>().eq(UserMessage::getUserId, userId)
                .orderByDesc(UserMessage::getCreateTime).last("LIMIT " + ((long)(page - 1) * size) + "," + size));
    }
}
