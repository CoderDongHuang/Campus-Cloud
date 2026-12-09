package com.sharecampus.settlement.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.settlement.entity.WorkerWallet;
import org.apache.ibatis.annotations.*;
@Mapper
public interface WorkerWalletMapper extends BaseMapper<WorkerWallet> {
    @Insert("INSERT INTO worker_wallet (user_id, tenant_id) VALUES (#{userId}, #{tenantId}) ON DUPLICATE KEY UPDATE user_id = worker_wallet.user_id")
    int ensureWallet(@Param("userId") Long userId, @Param("tenantId") Long tenantId);
    @Select("SELECT * FROM worker_wallet WHERE user_id = #{userId} FOR UPDATE")
    WorkerWallet lock(@Param("userId") Long userId);
}
