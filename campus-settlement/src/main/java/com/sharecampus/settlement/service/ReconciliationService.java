package com.sharecampus.settlement.service;

import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.settlement.feign.PaymentReconciliationClient;
import com.sharecampus.settlement.mapper.SettlementOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 保存支付渠道、支付单与分账单差异，重复检查更新同一条处理记录。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReconciliationService {
    private final SettlementOrderMapper settlements;
    private final PaymentReconciliationClient payment;
    private final JdbcTemplate jdbc;
    private final com.sharecampus.settlement.feign.CompletedOrderClient orders;
    private final SettlementService settlementService;

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Shanghai")
    @com.xxl.job.core.handler.annotation.XxlJob("reconciliationCheck")
    public void reconciliationCheck() {
        var tenants = new java.util.HashSet<>(settlements.reconciliationTenants());
        var response = orders.tenants();
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new IllegalStateException("已完成订单租户查询失败");
        }
        tenants.addAll(response.getData());
        boolean tenantFailed = false;
        for (Long tenant : tenants) {
            MqMessage context = MqMessage.of("reconciliation", "");
            context.setTenantId(tenant);
            try { context.withTenant(this::checkCurrentTenant); }
            catch (RuntimeException failure) {
                tenantFailed = true;
                log.error("租户对账失败 tenant={}", tenant, failure);
            }
        }
        if (tenantFailed) throw new IllegalStateException("至少一个租户对账失败，等待后续重试");
    }

    public void checkCurrentTenant() {
        repairMissingSettlements();
        for (var settlement : settlements.selectList(null)) {
            String detail = "";
            try {
                var response = payment.evidence(settlement.getOrderNo());
                if (response.getCode() != 200 || response.getData() == null) throw new IllegalStateException("支付查询失败");
                var proof = response.getData();
                if (!"PAY_SUCCESS".equals(proof.get("status")) || !"SUCCESS".equals(proof.get("channelStatus"))) {
                    detail = "支付单或渠道状态异常";
                } else if (settlement.getTotalAmount().compareTo(new BigDecimal(proof.get("amount").toString())) != 0) {
                    detail = "支付与分账金额不一致";
                } else if (settlement.getPlatformCommission().add(settlement.getWorkerAmount()).compareTo(settlement.getTotalAmount()) != 0) {
                    detail = "佣金与师傅收入合计不等于订单金额";
                } else if ("WAIT_SETTLE".equals(settlement.getStatus()) && settlement.getCreateTime().isBefore(LocalDateTime.now().minusDays(1))) {
                    detail = "分账超过24小时待结算";
                }
            } catch (RuntimeException failure) {
                detail = "支付证据查询失败，等待重查";
            }
            saveIssue(settlement.getOrderNo(), detail.isEmpty() ? "RESOLVED" : "OPEN", detail);
        }
    }

    private void repairMissingSettlements() {
        long afterId = 0;
        while (true) {
            var response = orders.completed(afterId);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                throw new IllegalStateException("已完成订单扫描失败，等待重试");
            }
            var page = response.getData();
            if (page.isEmpty()) return;
            for (var order : page) {
                if (order.orderId() == null || order.orderId() <= afterId) throw new IllegalStateException("订单扫描游标无效");
                afterId = order.orderId();
                if (settlements.selectCount(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.sharecampus.settlement.entity.SettlementOrder>()
                        .eq(com.sharecampus.settlement.entity.SettlementOrder::getOrderId, order.orderId())) > 0) continue;
                saveIssue(order.orderNo(), "OPEN", "已完成订单缺失分账单");
                try {
                    var evidence = payment.evidence(order.orderNo());
                    if (evidence == null || evidence.getCode() != 200 || evidence.getData() == null) continue;
                    var proof = evidence.getData();
                    if (!"PAY_SUCCESS".equals(proof.get("status")) || !"SUCCESS".equals(proof.get("channelStatus"))
                            || order.actualAmount() == null || proof.get("amount") == null
                            || order.actualAmount().compareTo(new BigDecimal(proof.get("amount").toString())) != 0
                            || order.workerId() == null || order.workerId() <= 0) continue;
                    settlementService.createSettlement(order.orderId(), order.orderNo(), order.workerId(),
                            order.actualAmount(), order.categoryId());
                } catch (RuntimeException failure) {
                    log.warn("缺失分账单等待补建 orderNo={}", order.orderNo(), failure);
                }
            }
        }
    }

    private void saveIssue(String orderNo, String status, String detail) {
        jdbc.update("INSERT INTO reconciliation_issue (tenant_id, order_no, status, detail) VALUES (?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE status = VALUES(status), detail = VALUES(detail), checked_at = CURRENT_TIMESTAMP",
                AccessGuard.tenantId(), orderNo, status, detail);
    }

    public List<Map<String, Object>> issues() {
        return jdbc.queryForList("SELECT order_no, status, detail, checked_at FROM reconciliation_issue WHERE tenant_id = ? ORDER BY checked_at DESC LIMIT 200", AccessGuard.tenantId());
    }
}
