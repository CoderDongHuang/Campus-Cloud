package com.sharecampus.auth.service;
import java.util.Map;
public interface SmsCodeChannel {
    Map<String, String> send(String phone, String code);
}
