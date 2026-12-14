package com.sharecampus.settlement.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.settlement.entity.SettlementOrder;
import com.sharecampus.settlement.entity.WorkerWallet;
import com.sharecampus.settlement.entity.WithdrawApply;
import com.sharecampus.settlement.service.SettlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/settlement")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;
    private final com.sharecampus.settlement.service.ReconciliationService reconciliationService;
    private final com.sharecampus.settlement.service.PayoutAccountService payoutAccounts;

    @GetMapping("/payout-accounts")
    public Result<List<Map<String, Object>>> payoutAccounts() {
        return Result.success(payoutAccounts.accounts());
    }

    @PutMapping("/payout-accounts")
    public Result<Void> bindPayoutAccount(@RequestBody com.sharecampus.settlement.service.PayoutAccountService.AccountInput input) {
        payoutAccounts.bind(input);
        return Result.success();
    }

    @GetMapping("/payout-options")
    public Result<Map<String, Object>> payoutOptions() {
        return Result.success(Map.of("provider", settlementService.payoutProvider(),
                "methods", List.of("BANK", "ALIPAY", "WECHAT")));
    }

    @PostMapping("/admin/reconciliation")
    public Result<Void> reconcile() {
        reconciliationService.checkCurrentTenant();
        return Result.success();
    }

    @GetMapping("/admin/reconciliation")
    public Result<List<Map<String, Object>>> reconciliation() {
        return Result.success(reconciliationService.issues());
    }

    @GetMapping("/wallet")
    public Result<WorkerWallet> myWallet(@RequestHeader("X-User-Id") Long userId) {
        return Result.success(settlementService.myWallet(userId));
    }

    @GetMapping("/orders")
    public Result<List<SettlementOrder>> incomeList(@RequestHeader("X-User-Id") Long userId) {
        return Result.success(settlementService.incomeList(userId));
    }

    @GetMapping("/income-bills")
    public Result<Map<String, Object>> incomeBills(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "30") int size) {
        return Result.success(settlementService.incomeBills(from, to, page, size));
    }

    @GetMapping("/income-summary")
    public Result<Map<String, Object>> incomeSummary(@RequestParam(defaultValue = "month") String period,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate until) {
        return Result.success(settlementService.incomeSummary(period, from, until));
    }

    @PostMapping("/withdraw")
    public Result<WithdrawApply> withdraw(@RequestBody Map<String, Object> body, @RequestHeader("X-User-Id") Long userId) {
        try {
            BigDecimal amount = new BigDecimal(body.get("amount").toString());
            Long accountId = Long.valueOf(body.get("accountId").toString());
            return Result.success(payoutAccounts.withdraw(amount, accountId, (String) body.get("requestId")));
        } catch (NullPointerException | NumberFormatException failure) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.PARAM_ERROR,
                    "请填写提现金额并选择收款账户");
        }
    }

    @GetMapping("/ledger")
    public Result<List<com.sharecampus.settlement.entity.WalletLedger>> ledger(@RequestHeader("X-User-Id") Long userId) {
        return Result.success(settlementService.ledgerList(userId));
    }

    @GetMapping("/withdrawals")
    public Result<List<WithdrawApply>> withdrawals(@RequestHeader("X-User-Id") Long userId) {
        var rows = settlementService.withdrawals(userId);
        rows.forEach(row -> row.setRecipientAccount(com.sharecampus.settlement.service.PayoutAccountService.masked(row.getRecipientAccount())));
        return Result.success(rows);
    }

    @PutMapping("/admin/withdraws/{id}/reject")
    public Result<Void> reject(@PathVariable Long id, @RequestBody Map<String, String> body) {
        settlementService.rejectWithdraw(id, body.getOrDefault("reason", "审核驳回"));
        return Result.success();
    }

    // ===== 运营端：提现审核 =====
    @GetMapping("/admin/withdraws")
    public Result<List<WithdrawApply>> pendingWithdraws() {
        var rows = settlementService.pendingWithdraws();
        rows.forEach(row -> row.setRecipientAccount(com.sharecampus.settlement.service.PayoutAccountService.masked(row.getRecipientAccount())));
        return Result.success(rows);
    }

    @PutMapping("/admin/withdraws/{id}/approve")
    public Result<Void> approveWithdraw(@PathVariable Long id) {
        settlementService.approveWithdraw(id);
        return Result.success();
    }
}
