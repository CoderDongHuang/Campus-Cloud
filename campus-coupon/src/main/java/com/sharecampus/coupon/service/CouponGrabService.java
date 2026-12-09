package com.sharecampus.coupon.service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
/** Transactional grants serialize on the template row and persist before reporting success. */
@Service
@RequiredArgsConstructor
public class CouponGrabService {
    private final CouponService couponService;
    public int grab(Long templateId, Long userId) {
        couponService.handleGrabSuccess(templateId, userId);
        return 1;
    }
}
