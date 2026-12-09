package com.sharecampus.review.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.review.entity.WorkerRating;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface WorkerRatingMapper extends BaseMapper<WorkerRating> {
    @org.apache.ibatis.annotations.Insert("INSERT INTO worker_rating (worker_id, tenant_id, total_score, review_count, avg_rating) VALUES (#{workerId}, #{tenantId}, 0, 0, 0) ON DUPLICATE KEY UPDATE worker_id = worker_rating.worker_id")
    int ensure(@org.apache.ibatis.annotations.Param("workerId") Long workerId, @org.apache.ibatis.annotations.Param("tenantId") Long tenantId);
    @org.apache.ibatis.annotations.Select("SELECT * FROM worker_rating WHERE worker_id = #{workerId} FOR UPDATE")
    WorkerRating lock(@org.apache.ibatis.annotations.Param("workerId") Long workerId);
}
