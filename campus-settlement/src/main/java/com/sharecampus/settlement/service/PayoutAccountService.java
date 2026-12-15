package com.sharecampus.settlement.service;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.settlement.entity.WithdrawApply;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PayoutAccountService {
    private final JdbcTemplate jdbc;
    private final SettlementService settlements;
    private final com.sharecampus.settlement.mapper.WorkerWalletMapper wallets;
    private final com.sharecampus.settlement.mapper.WithdrawApplyMapper withdrawals;

    public record AccountInput(String method, String recipientName, String account, String bankName) {}

    public List<Map<String, Object>> accounts() {
        AccessGuard.requireRole("WORKER");
        var accounts = jdbc.queryForList("SELECT id,method,recipient_name AS recipientName,account,bank_name AS bankName "
                + "FROM payout_account WHERE tenant_id=? AND user_id=? ORDER BY update_time DESC",
                AccessGuard.tenantId(), AccessGuard.userId());
        accounts.forEach(account -> account.put("account", masked(account.get("account").toString())));
        return accounts;
    }

    @Transactional
    public void bind(AccountInput input) {
        AccessGuard.requireRole("WORKER");
        if (input == null || !List.of("BANK", "ALIPAY", "WECHAT").contains(input.method())
                || input.recipientName() == null || input.recipientName().isBlank() || input.recipientName().length() > 50
                || input.account() == null || input.account().isBlank() || input.account().length() > 100)
            throw new BizException(ErrorCode.PARAM_ERROR);
        String account = input.account().trim();
        String bankName = input.bankName() == null ? "" : input.bankName().trim();
        if ("BANK".equals(input.method()) && (!account.matches("[0-9]{12,19}") || bankName.isBlank() || bankName.length() > 100)
                || "ALIPAY".equals(input.method()) && !account.matches("1[3-9][0-9]{9}|[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                || "WECHAT".equals(input.method()) && !account.matches("[A-Za-z0-9_-]{6,64}"))
            throw new BizException(ErrorCode.PARAM_ERROR, "请填写有效的收款账号，银行卡需填写开户银行");
        jdbc.update("INSERT INTO payout_account(id,tenant_id,user_id,method,recipient_name,account,bank_name) VALUES(?,?,?,?,?,?,?) "
                        + "ON DUPLICATE KEY UPDATE recipient_name=VALUES(recipient_name),account=VALUES(account),bank_name=VALUES(bank_name),update_time=CURRENT_TIMESTAMP",
                cn.hutool.core.util.IdUtil.getSnowflakeNextId(), AccessGuard.tenantId(), AccessGuard.userId(),
                input.method(), input.recipientName().trim(), account, bankName);
    }

    @Transactional
    public WithdrawApply withdraw(BigDecimal amount, Long accountId, String requestId) {
        return withdraw(amount, accountId, requestId, null);
    }

    @Transactional
    public WithdrawApply withdraw(BigDecimal amount, Long accountId, String requestId, String remark) {
        AccessGuard.requireRole("WORKER");
        String normalizedRemark = remark == null ? "" : remark.trim();
        if (normalizedRemark.length() > 200)
            throw new BizException(ErrorCode.PARAM_ERROR, "提现备注最多 200 个字符");
        if (accountId == null || requestId == null || !requestId.matches("[a-zA-Z0-9-]{16,64}"))
            throw new BizException(ErrorCode.PARAM_ERROR, "请选择收款账户");
        wallets.ensureWallet(AccessGuard.userId(), AccessGuard.tenantId());
        wallets.lock(AccessGuard.userId());
        var accounts = jdbc.queryForList("SELECT method,recipient_name,account,bank_name FROM payout_account "
                        + "WHERE id=? AND tenant_id=? AND user_id=? FOR UPDATE",
                accountId, AccessGuard.tenantId(), AccessGuard.userId());
        if (accounts.isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "收款账户不存在，请重新绑定");
        var account = accounts.get(0);
        var previous = jdbc.queryForList("SELECT id,amount FROM withdraw_apply WHERE tenant_id=? AND user_id=? AND request_id=?",
                AccessGuard.tenantId(), AccessGuard.userId(), requestId);
        if (!previous.isEmpty()) {
            if (amount == null || amount.compareTo(new BigDecimal(previous.get(0).get("amount").toString())) != 0)
                throw new BizException(ErrorCode.PARAM_ERROR, "重复请求的提现金额不一致");
            WithdrawApply existing = withdrawals.selectById(Long.valueOf(previous.get(0).get("id").toString()));
            if (!accountId.equals(existing.getPayoutAccountId()))
                throw new BizException(ErrorCode.PARAM_ERROR, "重复请求的收款账户不一致");
            if (!normalizedRemark.equals(existing.getApplyRemark() == null ? "" : existing.getApplyRemark()))
                throw new BizException(ErrorCode.PARAM_ERROR, "重复请求的提现备注不一致");
            existing.setRecipientAccount(masked(existing.getRecipientAccount()));
            return existing;
        }
        WithdrawApply apply = settlements.applyWithdraw(AccessGuard.userId(), amount);
        jdbc.update("UPDATE withdraw_apply SET payout_method=?,recipient_name=?,recipient_account=?,bank_name=?,request_id=?,payout_account_id=?,apply_remark=? WHERE id=? AND tenant_id=?",
                account.get("method"), account.get("recipient_name"), account.get("account"), account.get("bank_name"),
                requestId, accountId, normalizedRemark, apply.getId(), AccessGuard.tenantId());
        apply.setApplyRemark(normalizedRemark);
        apply.setPayoutMethod(account.get("method").toString());
        apply.setRecipientName(account.get("recipient_name").toString());
        apply.setRecipientAccount(masked(account.get("account").toString()));
        apply.setBankName(account.get("bank_name").toString());
        return apply;
    }

    public static String masked(String account) {
        if (account == null || account.isEmpty()) return "";
        return "**** " + account.substring(Math.max(0, account.length() - 4));
    }
}
