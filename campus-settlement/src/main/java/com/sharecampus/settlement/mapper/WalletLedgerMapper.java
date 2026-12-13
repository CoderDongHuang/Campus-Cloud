package com.sharecampus.settlement.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.settlement.entity.WalletLedger;
import org.apache.ibatis.annotations.Mapper;
@Mapper
public interface WalletLedgerMapper extends BaseMapper<WalletLedger> {
    record DailyIncome(java.time.LocalDate incomeDate, java.math.BigDecimal serviceAmount, java.math.BigDecimal tipAmount) {}
    @org.apache.ibatis.annotations.ConstructorArgs({
            @org.apache.ibatis.annotations.Arg(column = "incomeDate", javaType = java.time.LocalDate.class),
            @org.apache.ibatis.annotations.Arg(column = "serviceAmount", javaType = java.math.BigDecimal.class),
            @org.apache.ibatis.annotations.Arg(column = "tipAmount", javaType = java.math.BigDecimal.class)
    })
    @org.apache.ibatis.annotations.Select("""
            SELECT CAST(create_time AS DATE) AS incomeDate,
                   SUM(CASE WHEN type='AVAILABLE' THEN amount ELSE 0 END) AS serviceAmount,
                   SUM(CASE WHEN type='TIP' THEN amount ELSE 0 END) AS tipAmount
            FROM wallet_ledger
            WHERE tenant_id=#{tenantId} AND user_id=#{userId} AND is_deleted=0
                  AND type IN ('AVAILABLE','TIP')
            GROUP BY CAST(create_time AS DATE) ORDER BY incomeDate DESC
            """)
    java.util.List<DailyIncome> dailyIncome(@org.apache.ibatis.annotations.Param("tenantId") Long tenantId,
                                                           @org.apache.ibatis.annotations.Param("userId") Long userId);
}
