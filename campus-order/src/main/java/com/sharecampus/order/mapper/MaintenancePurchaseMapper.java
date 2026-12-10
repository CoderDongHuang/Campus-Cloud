package com.sharecampus.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.order.dto.PurchaseReconciliation;
import com.sharecampus.order.dto.SupplierReconciliationSummary;
import com.sharecampus.order.dto.SupplierPerformanceSummary;
import com.sharecampus.order.entity.MaintenancePurchase;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

public interface MaintenancePurchaseMapper extends BaseMapper<MaintenancePurchase> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT p.* FROM maintenance_purchase p WHERE p.is_deleted=0 AND p.status='RECEIVED' AND p.payment_due_on < #{today} AND p.paid_amount < p.total_amount AND NOT EXISTS (SELECT 1 FROM maintenance_payment_reminder r WHERE r.tenant_id=p.tenant_id AND r.purchase_id=p.id AND r.reminder_date=#{today} AND r.is_deleted=0) ORDER BY p.id LIMIT 500")
    java.util.List<MaintenancePurchase> overduePaymentsAcrossTenants(@org.apache.ibatis.annotations.Param("today") java.time.LocalDate today);
    @Select("""
            SELECT COUNT(*) AS purchase_count,
                COALESCE(SUM(CASE WHEN p.status = 'OPEN' THEN 1 ELSE 0 END), 0) AS open_count,
                COALESCE(SUM(CASE WHEN p.status = 'PARTIAL' THEN 1 ELSE 0 END), 0) AS partial_count,
                COALESCE(SUM(CASE WHEN p.status = 'RECEIVED' THEN 1 ELSE 0 END), 0) AS received_count,
                COALESCE(SUM(CASE WHEN p.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_count,
                COALESCE(SUM(CASE WHEN p.status <> 'CANCELLED' THEN p.total_amount ELSE 0 END), 0) AS ordered_amount,
                COALESCE(SUM(detail.accepted_quantity), 0) AS accepted_quantity,
                COALESCE(SUM(detail.rejected_quantity), 0) AS rejected_quantity,
                COALESCE(SUM(CASE WHEN p.status = 'RECEIVED' AND p.expected_delivery_on IS NOT NULL
                    AND p.received_at IS NOT NULL THEN 1 ELSE 0 END), 0) AS on_time_eligible_count,
                COALESCE(SUM(CASE WHEN p.status = 'RECEIVED' AND CAST(p.received_at AS DATE) <= p.expected_delivery_on
                    THEN 1 ELSE 0 END), 0) AS on_time_count,
                COALESCE(SUM(CASE WHEN p.status IN ('OPEN','PARTIAL') AND p.expected_delivery_on < #{today}
                    THEN 1 ELSE 0 END), 0) AS overdue_purchase_count
            FROM maintenance_purchase p
            LEFT JOIN (
                SELECT tenant_id, purchase_id, SUM(received_quantity) AS accepted_quantity,
                    SUM(rejected_quantity) AS rejected_quantity
                FROM maintenance_purchase_item WHERE tenant_id = #{tenantId} AND is_deleted = 0
                GROUP BY tenant_id, purchase_id
            ) detail ON detail.purchase_id = p.id AND detail.tenant_id = p.tenant_id
            WHERE p.tenant_id = #{tenantId} AND p.supplier_id = #{supplierId} AND p.is_deleted = 0
            """)
    SupplierPerformanceSummary performance(@Param("tenantId") long tenantId, @Param("supplierId") Long supplierId,
                                             @Param("today") LocalDate today);

    // 按采购单计算付款净额，已批准冲正从原付款流水中扣除。
    String RECONCILIATION_FROM = """
            FROM maintenance_purchase p
            LEFT JOIN (
                SELECT payment.tenant_id, payment.purchase_id,
                    SUM(payment.amount - COALESCE(reversal.reversed_amount, 0)) AS ledger_amount
                FROM maintenance_purchase_payment payment
                LEFT JOIN (
                    SELECT tenant_id, payment_id, SUM(amount) AS reversed_amount
                    FROM maintenance_payment_reversal
                    WHERE tenant_id = #{tenantId} AND status = 'APPROVED' AND is_deleted = 0
                    GROUP BY tenant_id, payment_id
                ) reversal ON reversal.payment_id = payment.id AND reversal.tenant_id = payment.tenant_id
                WHERE payment.tenant_id = #{tenantId} AND payment.is_deleted = 0
                GROUP BY payment.tenant_id, payment.purchase_id
            ) ledger ON ledger.purchase_id = p.id AND ledger.tenant_id = p.tenant_id
            WHERE p.tenant_id = #{tenantId} AND p.supplier_id = #{supplierId}
                AND p.status = 'RECEIVED' AND p.is_deleted = 0
            """;

    @Select("""
            SELECT COUNT(*) AS purchase_count,
                COALESCE(SUM(p.total_amount), 0) AS total_amount,
                COALESCE(SUM(p.paid_amount), 0) AS paid_amount,
                COALESCE(SUM(p.total_amount - p.paid_amount), 0) AS remaining_amount,
                COALESCE(SUM(COALESCE(ledger.ledger_amount, 0)), 0) AS ledger_amount,
                COALESCE(SUM(CASE WHEN p.payment_due_on < #{asOfDate} AND p.total_amount > p.paid_amount
                    THEN 1 ELSE 0 END), 0) AS overdue_count,
                COALESCE(SUM(CASE WHEN p.payment_due_on < #{asOfDate} AND p.total_amount > p.paid_amount
                    THEN p.total_amount - p.paid_amount ELSE 0 END), 0) AS overdue_amount,
                COALESCE(SUM(CASE WHEN p.paid_amount <> COALESCE(ledger.ledger_amount, 0)
                    THEN 1 ELSE 0 END), 0) AS difference_count,
                COALESCE(SUM(ABS(p.paid_amount - COALESCE(ledger.ledger_amount, 0))), 0) AS difference_amount
            """ + RECONCILIATION_FROM)
    SupplierReconciliationSummary reconciliationSummary(@Param("tenantId") long tenantId,
                                                        @Param("supplierId") Long supplierId,
                                                        @Param("asOfDate") LocalDate asOfDate);

    @Select("<script>" + """
            SELECT p.*, COALESCE(ledger.ledger_amount, 0) AS ledger_amount,
                CASE WHEN p.payment_due_on &lt; #{asOfDate} AND p.total_amount > p.paid_amount
                    THEN TRUE ELSE FALSE END AS overdue
            """ + RECONCILIATION_FROM + """
            <if test="view == 'UNPAID'">AND p.total_amount > p.paid_amount</if>
            <if test="view == 'OVERDUE'">AND p.payment_due_on &lt; #{asOfDate} AND p.total_amount > p.paid_amount</if>
            <if test="view == 'DIFFERENCE'">AND p.paid_amount != COALESCE(ledger.ledger_amount, 0)</if>
            ORDER BY p.id DESC
            </script>
            """)
    Page<PurchaseReconciliation> reconciliationPurchases(Page<PurchaseReconciliation> page,
                                                        @Param("tenantId") long tenantId,
                                                        @Param("supplierId") Long supplierId,
                                                        @Param("asOfDate") LocalDate asOfDate,
                                                        @Param("view") String view);
}
