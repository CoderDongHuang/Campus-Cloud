package com.sharecampus.settlement.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.settlement.entity.SettlementOrder;
import org.apache.ibatis.annotations.Mapper;
@Mapper
public interface SettlementOrderMapper extends BaseMapper<SettlementOrder> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT DISTINCT tenant_id FROM settlement_order WHERE is_deleted = 0")
    java.util.List<Long> reconciliationTenants();
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT DISTINCT tenant_id FROM settlement_order WHERE status = 'WAIT_SETTLE' AND create_time < CURRENT_DATE AND is_deleted = 0")
    java.util.List<Long> tenantsWithPending();}
