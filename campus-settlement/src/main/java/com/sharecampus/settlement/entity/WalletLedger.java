package com.sharecampus.settlement.entity;
import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wallet_ledger")
public class WalletLedger extends BaseEntity {
    private Long userId;
    private String eventKey;
    private String type;
    private BigDecimal amount;
    private BigDecimal availableAfter;
    private BigDecimal frozenAfter;
    private BigDecimal pendingAfter;
}
