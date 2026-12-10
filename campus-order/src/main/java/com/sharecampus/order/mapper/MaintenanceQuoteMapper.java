package com.sharecampus.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.order.dto.QuoteComparison;
import com.sharecampus.order.entity.MaintenanceQuote;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

public interface MaintenanceQuoteMapper extends BaseMapper<MaintenanceQuote> {
    @Select("""
            SELECT q.*, s.name AS supplier_name, m.name AS material_name, m.unit,
                q.unit_price * #{quantity} AS total_amount
            FROM maintenance_quote q
            JOIN maintenance_supplier s ON s.id = q.supplier_id AND s.tenant_id = q.tenant_id
            JOIN maintenance_material m ON m.id = q.material_id AND m.tenant_id = q.tenant_id
            WHERE q.tenant_id = #{tenantId} AND q.material_id = #{materialId}
                AND q.is_deleted = 0 AND s.is_deleted = 0 AND m.is_deleted = 0
                AND q.status = 'ACTIVE' AND s.status = 'ACTIVE' AND m.status = 'ACTIVE'
                AND q.valid_from <= #{today} AND q.valid_until >= #{today} AND q.min_quantity <= #{quantity}
            ORDER BY q.unit_price ASC, q.lead_days ASC, q.id DESC
            """)
    Page<QuoteComparison> compare(Page<QuoteComparison> page, @Param("tenantId") long tenantId,
                                  @Param("materialId") Long materialId, @Param("quantity") int quantity,
                                  @Param("today") LocalDate today);
}
