package com.sharecampus.settlement.entity;
import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data; import lombok.EqualsAndHashCode;
import java.math.BigDecimal; import java.time.LocalDateTime;
@Data @EqualsAndHashCode(callSuper=true) @TableName("withdraw_apply")
public class WithdrawApply extends BaseEntity {
    private String withdrawNo; private Long userId; private BigDecimal amount;
    private String channelTradeNo;
    private String auditRemark;
    private String applyRemark;
    private String payoutMethod;
    private Long payoutAccountId;
    private String recipientName;
    private String recipientAccount;
    private String bankName;
    private String requestId;
    private String channel; private String status;
    private LocalDateTime applyTime; private LocalDateTime auditTime; private LocalDateTime completeTime;
}
