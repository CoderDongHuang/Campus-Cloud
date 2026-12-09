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

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Shanghai")
    @com.xxl.job.core.handler.annotation.XxlJob("reconciliationCheck")
    public void reconciliationCheck() {
        for (Long tenant : settlements.reconciliationTenants()) {
            MqMessage context = MqMessage.of("reconciliation", "");
            context.setTenantId(tenant);
            try { context.withTenant(this::checkCurrentTenant); }
            catch (RuntimeException failure) { log.error("租户对账失败 tenant={}", tenant, failure); }
        }
    }

    public void checkCurrentTenant() {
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
            jdbc.update("INSERT INTO reconciliation_issue (tenant_id, order_no, status, detail) VALUES (?, ?, ?, ?) "
                            + "ON DUPLICATE KEY UPDATE status = VALUES(status), detail = VALUES(detail), checked_at = CURRENT_TIMESTAMP",
                    AccessGuard.tenantId(), settlement.getOrderNo(), detail.isEmpty() ? "RESOLVED" : "OPEN", detail);
        }
    }

    public List<Map<String, Object>> issues() {
        return jdbc.queryForList("SELECT order_no, status, detail, checked_at FROM reconciliation_issue WHERE tenant_id = ? ORDER BY checked_at DESC LIMIT 200", AccessGuard.tenantId());
    }
}
