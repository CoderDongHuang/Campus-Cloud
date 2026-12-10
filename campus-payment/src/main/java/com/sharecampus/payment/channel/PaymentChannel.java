package com.sharecampus.payment.channel;

import java.math.BigDecimal;
import java.util.Map;

/** 支付渠道接口（策略模式） */
public interface PaymentChannel {
    String channelName();
    /** 支付下单，返回渠道交易号 */
    String pay(String payOrderNo, BigDecimal amount, String desc);
    /** 查询支付状态 */
    String query(String channelTradeNo);
    /** 退款 */
    String refund(String channelTradeNo, BigDecimal amount, BigDecimal totalAmount, String reason);
    default String refundWithId(String refundNo, String tradeNo, BigDecimal amount, BigDecimal total, String reason) {
        return refund(tradeNo, amount, total, reason);
    }
    default String queryRefund(String channelRefundNo) { return "PROCESSING"; }
    default Map<String, String> launch(String tradeNo) { return Map.of(); }
    default Map<String, String> parseCallback(String body, String timestamp, String nonce, String signature) {
        throw new IllegalStateException("当前渠道不支持校园签名回调");
    }
    /** 回调验签 */
    boolean verifyCallback(Map<String, String> params);
}
