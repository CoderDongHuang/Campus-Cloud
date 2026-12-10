package com.sharecampus.notify.service;

import com.sharecampus.notify.entity.MessageRecord;

public interface NotificationChannel {
    String type();
    String send(MessageRecord record);
}
