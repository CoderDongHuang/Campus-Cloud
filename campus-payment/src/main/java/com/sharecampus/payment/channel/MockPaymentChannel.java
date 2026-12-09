package com.sharecampus.payment.channel;

import cn.hutool.core.util.IdUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/** Mock 支付渠道 — 开发环境用 (@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "campus.payment.provider", havingValue = "mock", matchIfMissing = true))，生产替换为微信/支付宝 */
@Slf4j
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "campus.payment.provider", havingValue = "mock", matchIfMissing = true)
public class MockPaymentChannel implements PaymentChannel {

    @Override public String channelName() { return "mock"; }

    @Override
    public String pay(String payOrderNo, BigDecimal amount, String desc) {
        String tradeNo = "MOCK" + payOrderNo;
        log.info("Mock支付: payOrderNo={}, amount={}, tradeNo={}", payOrderNo, amount, tradeNo);
        return tradeNo;
    }

    @Override
    public String query(String channelTradeNo) {
        return "SUCCESS";
    }

    @Override
    public String refund(String channelTradeNo, BigDecimal amount, BigDecimal totalAmount, String reason) {
        String refundNo = "REF" + IdUtil.getSnowflake().nextIdStr();
        log.info("Mock退款: tradeNo={}, amount={}, refundNo={}", channelTradeNo, amount, refundNo);
        return refundNo;
    }

    @Override
    public String refundWithId(String refundNo, String tradeNo, BigDecimal amount, BigDecimal total, String reason) {
        return "MOCK" + refundNo;
    }

    @Override
    public String queryRefund(String channelRefundNo) { return "SUCCESS"; }

    @Override
    public boolean verifyCallback(Map<String, String> params) {
        return false; // 模拟成功由服务内部生成
    }
}
