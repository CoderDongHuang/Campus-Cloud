package com.sharecampus.payment.controller;

import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/payment/bills")
public class BillingController {
    private final JdbcTemplate jdbc;
    private static final String ENTRIES = """
        (SELECT CONCAT('pay-',p.id) AS id,COALESCE(p.related_order_no,p.order_no) AS orderNo,p.order_id AS orderId,p.amount AS amount,
            'EXPENSE' AS direction,p.pay_time AS occurredAt,CASE WHEN p.business_type='TIP' THEN '服务打赏' ELSE '订单支付' END AS title
         FROM pay_order p WHERE p.tenant_id=? AND p.user_id=? AND p.is_deleted=0
            AND p.status='PAY_SUCCESS' AND p.pay_time>=? AND p.pay_time<?
         UNION ALL
         SELECT CONCAT('refund-',r.id) AS id,r.order_no AS orderNo,p.order_id AS orderId,r.refund_amount AS amount,
            'REFUND' AS direction,COALESCE(r.refund_time,r.update_time,r.create_time) AS occurredAt,'订单退款' AS title
         FROM pay_refund r JOIN pay_order p ON p.tenant_id=r.tenant_id AND p.pay_order_no=r.pay_order_no
         WHERE r.tenant_id=? AND p.user_id=? AND r.is_deleted=0 AND p.is_deleted=0
            AND r.status='REFUND_SUCCESS' AND COALESCE(r.refund_time,r.update_time,r.create_time)>=?
            AND COALESCE(r.refund_time,r.update_time,r.create_time)<?) entries
        """;

    @GetMapping
    public Result<Map<String, Object>> bills(@RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(defaultValue="ALL") String direction, @RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="30") int size) {
        AccessGuard.requireRole("STUDENT");
        if (to.isBefore(from) || page < 1 || page > 100000 || size < 1 || size > 100
                || !List.of("ALL", "EXPENSE", "REFUND").contains(direction)) throw new BizException(ErrorCode.PARAM_ERROR);
        Object[] values = { AccessGuard.tenantId(), AccessGuard.userId(), from.atStartOfDay(), to.plusDays(1).atStartOfDay(),
                AccessGuard.tenantId(), AccessGuard.userId(), from.atStartOfDay(), to.plusDays(1).atStartOfDay() };
        Map<String, Object> summary = jdbc.queryForMap("SELECT COALESCE(SUM(CASE WHEN direction='EXPENSE' THEN amount ELSE 0 END),0) AS expense,"
                + "COALESCE(SUM(CASE WHEN direction='REFUND' THEN amount ELSE 0 END),0) AS refund FROM " + ENTRIES, values);
        BigDecimal expense = new BigDecimal(summary.get("expense").toString());
        BigDecimal refund = new BigDecimal(summary.get("refund").toString());
        String filter = direction.equals("ALL") ? "" : " WHERE direction=?";
        List<Object> parameters = new ArrayList<>(Arrays.asList(values));
        if (!direction.equals("ALL")) parameters.add(direction);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + ENTRIES + filter, Long.class, parameters.toArray());
        parameters.add(size);
        parameters.add((long)(page - 1) * size);
        var entries = jdbc.queryForList("SELECT * FROM " + ENTRIES + filter + " ORDER BY occurredAt DESC,id DESC LIMIT ? OFFSET ?", parameters.toArray());
        return Result.success(Map.of("expense", expense, "refund", refund, "netExpense", expense.subtract(refund),
                "total", total == null ? 0 : total, "entries", entries, "from", from, "to", to));
    }
}
