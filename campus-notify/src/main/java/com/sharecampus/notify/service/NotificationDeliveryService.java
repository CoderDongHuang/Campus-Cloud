package com.sharecampus.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.notify.entity.MessageRecord;
import com.sharecampus.notify.mapper.MessageRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationDeliveryService {
    private final MessageRecordMapper records;
    private final NotificationChannel channel;

    public List<MessageRecord> list(int page, int size) {
        AccessGuard.requireRole("ADMIN");
        if (page < 1 || size < 1 || size > 100) throw new IllegalArgumentException("分页参数无效");
        return records.selectList(new LambdaQueryWrapper<MessageRecord>().eq(MessageRecord::getType, channel.type())
                .orderByDesc(MessageRecord::getCreateTime).orderByDesc(MessageRecord::getId)
                .last("LIMIT " + ((long) (page - 1) * size) + "," + size));
    }

    @Transactional
    public void retry(long id) {
        AccessGuard.requireRole("ADMIN");
        MessageRecord record = lock(id);
        if (Integer.valueOf(1).equals(record.getStatus())) return;
        record.setAttempts(0);
        send(record);
    }

    @Transactional
    public void deliver(long id) {
        MessageRecord record = lock(id);
        if (Integer.valueOf(1).equals(record.getStatus()) || record.getAttempts() >= 5) return;
        send(record);
    }

    private MessageRecord lock(long id) {
        MessageRecord record = records.selectOne(new LambdaQueryWrapper<MessageRecord>().eq(MessageRecord::getId, id).last("FOR UPDATE"));
        if (record == null) throw new BizException(ErrorCode.NOT_FOUND);
        if (!channel.type().equals(record.getType())) throw new BizException(ErrorCode.PARAM_ERROR);
        return record;
    }

    private void send(MessageRecord record) {
        record.setAttempts(record.getAttempts() + 1);
        record.setUpdateTime(LocalDateTime.now());
        try {
            record.setProviderReceipt(channel.send(record));
            record.setStatus(1);
            record.setLastError("");
        } catch (RuntimeException e) {
            record.setStatus(2);
            record.setLastError(e.getClass().getSimpleName());
        }
        records.updateById(record);
    }
}
