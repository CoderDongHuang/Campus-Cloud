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

    @PostMapping("/withdraw")
    public Result<WithdrawApply> withdraw(@RequestBody Map<String, Object> body, @RequestHeader("X-User-Id") Long userId) {
        BigDecimal amount = new BigDecimal(body.get("amount").toString());
        return Result.success(settlementService.applyWithdraw(userId, amount));
    }

    @GetMapping("/ledger")
    public Result<List<com.sharecampus.settlement.entity.WalletLedger>> ledger(@RequestHeader("X-User-Id") Long userId) {
        return Result.success(settlementService.ledgerList(userId));
    }

    @GetMapping("/withdrawals")
    public Result<List<WithdrawApply>> withdrawals(@RequestHeader("X-User-Id") Long userId) {
        return Result.success(settlementService.withdrawals(userId));
    }

    @PutMapping("/admin/withdraws/{id}/reject")
    public Result<Void> reject(@PathVariable Long id, @RequestBody Map<String, String> body) {
        settlementService.rejectWithdraw(id, body.getOrDefault("reason", "审核驳回"));
        return Result.success();
    }

    // ===== 运营端：提现审核 =====
    @GetMapping("/admin/withdraws")
    public Result<List<WithdrawApply>> pendingWithdraws() {
        return Result.success(settlementService.pendingWithdraws());
    }

    @PutMapping("/admin/withdraws/{id}/approve")
    public Result<Void> approveWithdraw(@PathVariable Long id) {
        settlementService.approveWithdraw(id);
        return Result.success();
    }
}
