package com.sharecampus.settlement.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.settlement.entity.*;
import com.sharecampus.settlement.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SettlementService {

    private final SettlementOrderMapper settlementOrderMapper;
    private final WorkerWalletMapper walletMapper;
    private final WithdrawApplyMapper withdrawMapper;
    private final SettlementConfigMapper configMapper;
    private final WalletLedgerMapper ledgerMapper;
    private final PayoutChannel payoutChannel;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public String payoutProvider() { return payoutChannel.name(); }

    public java.util.Map<String, Object> incomeBills(java.time.LocalDate from, java.time.LocalDate to, int page, int size) {
        com.sharecampus.common.security.AccessGuard.requireRole("WORKER");
        if (from == null || to == null || to.isBefore(from) || page < 1 || page > 100000 || size < 1 || size > 100)
            throw new BizException(ErrorCode.PARAM_ERROR);
        Long tenantId = com.sharecampus.common.security.AccessGuard.tenantId();
        Long userId = com.sharecampus.common.security.AccessGuard.userId();
        String filter = " WHERE l.tenant_id=? AND l.user_id=? AND l.is_deleted=0 AND l.type='AVAILABLE'"
                + " AND l.create_time>=? AND l.create_time<?";
        Object[] parameters = {tenantId, userId, from.atStartOfDay(), to.plusDays(1).atStartOfDay()};
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM wallet_ledger l" + filter, Long.class, parameters);
        var entries = jdbc.queryForList("""
                SELECT CONCAT('service-',l.id) AS id,s.order_no AS orderNo,l.amount AS amount,
                       l.create_time AS occurredAt,'服务收入' AS title
                FROM wallet_ledger l LEFT JOIN settlement_order s
                  ON s.tenant_id=l.tenant_id AND s.user_id=l.user_id AND s.is_deleted=0
                     AND l.event_key=CONCAT('SETTLE:',s.order_id)
                """ + filter + " ORDER BY l.create_time DESC,l.id DESC LIMIT ? OFFSET ?",
                tenantId, userId, from.atStartOfDay(), to.plusDays(1).atStartOfDay(), size, (long) (page - 1) * size);
        var summary = incomeSummary("day", from, to);
        return java.util.Map.of("serviceAmount", summary.get("serviceAmount"), "tipAmount", summary.get("tipAmount"),
                "totalAmount", summary.get("totalAmount"), "total", total == null ? 0 : total, "entries", entries,
                "from", from, "to", to);
    }

    public java.util.Map<String, Object> incomeSummary(String period, java.time.LocalDate from, java.time.LocalDate until) {
        com.sharecampus.common.security.AccessGuard.requireRole("WORKER");
        if (!List.of("day", "week", "month", "year").contains(period)
                || from != null && until != null && from.isAfter(until)) throw new BizException(ErrorCode.PARAM_ERROR);
        var groups = new java.util.TreeMap<java.time.LocalDate, BigDecimal[]>(java.util.Comparator.reverseOrder());
        BigDecimal lifetimeService = BigDecimal.ZERO;
        BigDecimal lifetimeTips = BigDecimal.ZERO;
        for (var row : ledgerMapper.dailyIncome(com.sharecampus.common.security.AccessGuard.tenantId(),
                com.sharecampus.common.security.AccessGuard.userId())) {
            java.time.LocalDate date = row.incomeDate();
            BigDecimal service = row.serviceAmount();
            BigDecimal tips = row.tipAmount();
            lifetimeService = lifetimeService.add(service);
            lifetimeTips = lifetimeTips.add(tips);
            if (from != null && date.isBefore(from) || until != null && date.isAfter(until)) continue;
            java.time.LocalDate key = switch (period) {
                case "week" -> date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
                case "month" -> date.withDayOfMonth(1);
                case "year" -> date.withDayOfYear(1);
                default -> date;
            };
            BigDecimal[] amounts = groups.computeIfAbsent(key, ignored -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            amounts[0] = amounts[0].add(service);
            amounts[1] = amounts[1].add(tips);
        }
        var rows = new java.util.ArrayList<java.util.Map<String, Object>>();
        BigDecimal serviceTotal = BigDecimal.ZERO;
        BigDecimal tipTotal = BigDecimal.ZERO;
        for (var group : groups.entrySet()) {
            BigDecimal service = group.getValue()[0];
            BigDecimal tips = group.getValue()[1];
            rows.add(java.util.Map.of("periodStart", group.getKey(), "serviceAmount", service,
                    "tipAmount", tips, "totalAmount", service.add(tips)));
            serviceTotal = serviceTotal.add(service);
            tipTotal = tipTotal.add(tips);
        }
        return java.util.Map.of("rows", rows, "serviceAmount", serviceTotal, "tipAmount", tipTotal,
                "totalAmount", serviceTotal.add(tipTotal), "lifetimeServiceAmount", lifetimeService,
                "lifetimeTipAmount", lifetimeTips, "lifetimeTotalAmount", lifetimeService.add(lifetimeTips));
    }

    @Transactional
    public void creditTip(String paymentNo, Long workerId, BigDecimal amount) {
        if (paymentNo == null || !paymentNo.matches("PAY[0-9]+") || workerId == null || workerId <= 0
                || amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2)
            throw new BizException(ErrorCode.PARAM_ERROR);
        WorkerWallet wallet = lockedWallet(workerId);
        String eventKey = "TIP:" + paymentNo;
        if (ledgerMapper.selectCount(new LambdaQueryWrapper<WalletLedger>().eq(WalletLedger::getEventKey, eventKey)) > 0) return;
        wallet.setAvailableAmount(wallet.getAvailableAmount().add(amount));
        wallet.setTotalEarned(wallet.getTotalEarned().add(amount));
        walletMapper.updateById(wallet);
        ledger(wallet, eventKey, "TIP", amount);
    }

    /** 验收通过 → 创建分账单 */
    @Transactional
    public void createSettlement(Long orderId, String orderNo, Long workerId, BigDecimal amount, Long categoryId) {
        if (workerId == null || workerId <= 0 || amount == null || amount.signum() < 0) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        WorkerWallet wallet = lockedWallet(workerId);
        if (settlementOrderMapper.selectCount(new LambdaQueryWrapper<SettlementOrder>()
                .eq(SettlementOrder::getOrderId, orderId)) > 0) return;
        // 查分账规则
        SettlementConfig config = configMapper.selectOne(
                new LambdaQueryWrapper<SettlementConfig>().eq(SettlementConfig::getCategoryId, categoryId));
        BigDecimal platformRate = config != null ? config.getPlatformRate() : new BigDecimal("0.15");
        if (platformRate == null || platformRate.signum() < 0 || platformRate.compareTo(BigDecimal.ONE) > 0) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }

        SettlementOrder settlement = new SettlementOrder();
        settlement.setOrderId(orderId);
        settlement.setOrderNo(orderNo);
        settlement.setUserId(workerId);
        settlement.setTotalAmount(amount);
        settlement.setCommissionRate(platformRate);
        settlement.setPlatformCommission(amount.multiply(platformRate).setScale(2, RoundingMode.HALF_UP));
        settlement.setWorkerAmount(amount.subtract(settlement.getPlatformCommission()));
        settlement.setStatus("WAIT_SETTLE");
        settlementOrderMapper.insert(settlement);

        // 增加待结算余额
        wallet.setPendingAmount(wallet.getPendingAmount().add(settlement.getWorkerAmount()));
        walletMapper.updateById(wallet);
        ledger(wallet, "ORDER:" + orderId, "PENDING", settlement.getWorkerAmount());
    }

    /** T+1 定时结算 — 待结算 → 可提现 （每天凌晨 2 点执行） */
    @Transactional
    public void dailySettlement() {
        List<SettlementOrder> pendingList = settlementOrderMapper.selectList(
                new LambdaQueryWrapper<SettlementOrder>()
                        .eq(SettlementOrder::getStatus, "WAIT_SETTLE")
                        .le(SettlementOrder::getCreateTime, LocalDateTime.now().toLocalDate()));

        for (SettlementOrder s : pendingList) {
            WorkerWallet wallet = lockedWallet(s.getUserId());
            int changed = settlementOrderMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SettlementOrder>()
                    .eq(SettlementOrder::getId, s.getId()).eq(SettlementOrder::getStatus, "WAIT_SETTLE")
                    .set(SettlementOrder::getStatus, "SETTLED").set(SettlementOrder::getSettledTime, LocalDateTime.now()));
            if (changed == 0) continue;
            if (wallet.getPendingAmount().compareTo(s.getWorkerAmount()) < 0) throw new BizException(ErrorCode.SETTLE_BALANCE_NOT_ENOUGH);
            wallet.setPendingAmount(wallet.getPendingAmount().subtract(s.getWorkerAmount()));
            wallet.setAvailableAmount(wallet.getAvailableAmount().add(s.getWorkerAmount()));
            wallet.setTotalEarned(wallet.getTotalEarned().add(s.getWorkerAmount()));
            walletMapper.updateById(wallet);
            ledger(wallet, "SETTLE:" + s.getOrderId(), "AVAILABLE", s.getWorkerAmount());
        }
        log.info("T+1结算完成: {} 笔", pendingList.size());
    }

    /** 师傅申请提现，钱包行锁保护冻结和流水。 */
    @Transactional
    public WithdrawApply applyWithdraw(Long userId, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.compareTo(new BigDecimal("99999999.99")) > 0
                || amount.stripTrailingZeros().scale() > 2) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        WorkerWallet wallet = lockedWallet(userId);
        if (wallet == null || wallet.getAvailableAmount().compareTo(amount) < 0) {
            throw new BizException(ErrorCode.SETTLE_BALANCE_NOT_ENOUGH);
        }
        wallet.setAvailableAmount(wallet.getAvailableAmount().subtract(amount));
        wallet.setFrozenAmount(wallet.getFrozenAmount().add(amount));
        int rows = walletMapper.updateById(wallet);
        if (rows == 0) throw new BizException(ErrorCode.SETTLE_BALANCE_NOT_ENOUGH);

        WithdrawApply apply = new WithdrawApply();
        apply.setWithdrawNo("WD" + IdUtil.getSnowflake().nextIdStr());
        apply.setUserId(userId);
        apply.setAmount(amount);
        apply.setChannel(payoutChannel.name());
        apply.setStatus("PENDING");
        apply.setApplyTime(LocalDateTime.now());
        withdrawMapper.insert(apply);
        ledger(wallet, "FREEZE:" + apply.getWithdrawNo(), "FREEZE", amount);
        return apply;
    }

    /** 我的钱包 */
    public WorkerWallet myWallet(Long userId) {
        return getOrCreateWallet(userId);
    }

    /** 待审核提现列表 */
    public List<WithdrawApply> pendingWithdraws() {
        return withdrawMapper.selectList(
                new LambdaQueryWrapper<WithdrawApply>()
                        .in(WithdrawApply::getStatus, "PENDING", "APPROVED", "FAILED")
                        .orderByDesc(WithdrawApply::getApplyTime));
    }

    /** 审核通过提现 */
    @Transactional
    public void approveWithdraw(Long id) {
        WithdrawApply apply = lockWithdraw(id);
        if ("PAID".equals(apply.getStatus()) || "APPROVED".equals(apply.getStatus())) return;
        if (!List.of("PENDING", "FAILED").contains(apply.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        WorkerWallet wallet = lockedWallet(apply.getUserId());
        if (wallet.getFrozenAmount().compareTo(apply.getAmount()) < 0) throw new BizException(ErrorCode.SETTLE_BALANCE_NOT_ENOUGH);
        apply.setAuditTime(LocalDateTime.now());
        if (apply.getPayoutMethod() != null) {
            apply.setStatus("APPROVED");
            withdrawMapper.updateById(apply);
            return;
        }
        try {
            apply.setChannelTradeNo(payoutChannel.transfer(apply.getWithdrawNo(), apply.getUserId(), apply.getAmount()));
        } catch (RuntimeException exception) {
            apply.setStatus("FAILED");
            withdrawMapper.updateById(apply);
            return;
        }
        apply.setStatus("PAID");
        apply.setCompleteTime(LocalDateTime.now());
        wallet.setFrozenAmount(wallet.getFrozenAmount().subtract(apply.getAmount()));
        wallet.setWithdrawnAmount(wallet.getWithdrawnAmount().add(apply.getAmount()));
        walletMapper.updateById(wallet);
        withdrawMapper.updateById(apply);
        ledger(wallet, "PAYOUT:" + apply.getWithdrawNo(), "PAYOUT", apply.getAmount());
    }

    @Transactional
    public void rejectWithdraw(Long id, String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new BizException(ErrorCode.PARAM_ERROR);
        WithdrawApply apply = lockWithdraw(id);
        if ("REJECTED".equals(apply.getStatus())) return;
        if (!List.of("PENDING", "APPROVED", "FAILED").contains(apply.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        WorkerWallet wallet = lockedWallet(apply.getUserId());
        if (wallet.getFrozenAmount().compareTo(apply.getAmount()) < 0) throw new BizException(ErrorCode.SETTLE_BALANCE_NOT_ENOUGH);
        wallet.setFrozenAmount(wallet.getFrozenAmount().subtract(apply.getAmount()));
        wallet.setAvailableAmount(wallet.getAvailableAmount().add(apply.getAmount()));
        walletMapper.updateById(wallet);
        apply.setStatus("REJECTED");
        apply.setAuditRemark(reason);
        apply.setAuditTime(LocalDateTime.now());
        withdrawMapper.updateById(apply);
        ledger(wallet, "UNFREEZE:" + apply.getWithdrawNo(), "UNFREEZE", apply.getAmount());
    }

    private WithdrawApply lockWithdraw(Long id) {
        WithdrawApply apply = withdrawMapper.selectOne(new LambdaQueryWrapper<WithdrawApply>()
                .eq(WithdrawApply::getId, id).last("FOR UPDATE"));
        if (apply == null) throw new BizException(ErrorCode.NOT_FOUND);
        return apply;
    }

    public List<WalletLedger> ledgerList(Long userId) {
        return ledgerMapper.selectList(new LambdaQueryWrapper<WalletLedger>().eq(WalletLedger::getUserId, userId)
                .ne("WORKER".equals(UserContext.get().getUserType()), WalletLedger::getType, "TIP")
                .orderByDesc(WalletLedger::getCreateTime).last("LIMIT 100"));
    }

    public List<WithdrawApply> withdrawals(Long userId) {
        return withdrawMapper.selectList(new LambdaQueryWrapper<WithdrawApply>().eq(WithdrawApply::getUserId, userId)
                .orderByDesc(WithdrawApply::getCreateTime).last("LIMIT 100"));
    }

    private void ledger(WorkerWallet wallet, String eventKey, String type, BigDecimal amount) {
        WalletLedger row = new WalletLedger();
        row.setUserId(wallet.getUserId());
        row.setEventKey(eventKey);
        row.setType(type);
        row.setAmount(amount);
        row.setAvailableAfter(wallet.getAvailableAmount());
        row.setFrozenAfter(wallet.getFrozenAmount());
        row.setPendingAfter(wallet.getPendingAmount());
        ledgerMapper.insert(row);
    }

    private WorkerWallet lockedWallet(Long userId) {
        walletMapper.ensureWallet(userId, com.sharecampus.common.security.AccessGuard.tenantId());
        return walletMapper.lock(userId);
    }

    /** 收入明细 */
    public List<SettlementOrder> incomeList(Long userId) {
        return settlementOrderMapper.selectList(
                new LambdaQueryWrapper<SettlementOrder>()
                        .eq(SettlementOrder::getUserId, userId)
                        .orderByDesc(SettlementOrder::getCreateTime));
    }

    private WorkerWallet getOrCreateWallet(Long userId) {
        walletMapper.ensureWallet(userId, com.sharecampus.common.security.AccessGuard.tenantId());
        return walletMapper.selectById(userId);
    }
}
