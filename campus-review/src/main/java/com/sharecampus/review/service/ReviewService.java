package com.sharecampus.review.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.review.entity.OrderReview;
import com.sharecampus.review.entity.WorkerRating;
import com.sharecampus.review.mapper.OrderReviewMapper;
import com.sharecampus.review.mapper.WorkerRatingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ReviewService {
    private final OrderReviewMapper reviewMapper;
    private final WorkerRatingMapper ratingMapper;
    private final com.sharecampus.review.feign.OrderAccessClient orderClient;
    private final com.sharecampus.review.feign.ReviewFileClient fileClient;

    public List<OrderReview> pendingReviews() {
        return reviewMapper.selectList(new LambdaQueryWrapper<OrderReview>().eq(OrderReview::getStatus, "PENDING"));
    }

    @Transactional
    public void approveReview(Long id) {
        OrderReview review = reviewMapper.selectOne(new LambdaQueryWrapper<OrderReview>()
                .eq(OrderReview::getId, id).last("FOR UPDATE"));
        if (review == null) throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.NOT_FOUND);
        if ("APPROVED".equals(review.getStatus())) return;
        review.setStatus("APPROVED");
        reviewMapper.updateById(review);
        updateWorkerRating(review.getWorkerId(), review.getRating());
    }

    @Transactional
    public void submit(OrderReview review) {
        com.sharecampus.common.security.AccessGuard.requireRole("STUDENT");
        if (review.getOrderId() == null || review.getRating() == null || review.getRating() < 1 || review.getRating() > 5
                || review.getContent() != null && review.getContent().length() > 500) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.PARAM_ERROR);
        }
        var response = orderClient.reviewInfo(review.getOrderId());
        var order = response == null ? null : response.getData();
        if (response == null || response.getCode() != 200 || order == null || !"COMPLETED".equals(order.get("status"))
                || !com.sharecampus.common.security.AccessGuard.userId().toString().equals(String.valueOf(order.get("userId")))
                || order.get("workerId") == null) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.FORBIDDEN);
        }
        if (reviewMapper.selectCount(new LambdaQueryWrapper<OrderReview>().eq(OrderReview::getOrderId, review.getOrderId())) > 0) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        review.setId(null);
        review.setUserId(com.sharecampus.common.security.AccessGuard.userId());
        review.setTenantId(com.sharecampus.common.security.AccessGuard.tenantId());
        review.setWorkerId(Long.valueOf(order.get("workerId").toString()));
        review.setStatus("PENDING");
        review.setImages(null);
        review.setIsDeleted(0);
        reviewMapper.insert(review);
    }

    public OrderReview getByOrderId(Long orderId) {
        var context = com.sharecampus.common.security.UserContext.get();
        if (context != null && "WORKER".equals(context.getUserType()))
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.FORBIDDEN);
        OrderReview review = reviewMapper.selectOne(new LambdaQueryWrapper<OrderReview>().eq(OrderReview::getOrderId, orderId));
        if (review == null) return null;
        boolean admin = context != null && "ADMIN".equals(context.getUserType());
        boolean owner = com.sharecampus.common.security.AccessGuard.userId().equals(review.getUserId());
        if (!admin && !owner) return null;
        return review;
    }

    public List<OrderReview> listByWorker(Long workerId) {
        com.sharecampus.common.security.AccessGuard.requireRole("ADMIN");
        return reviewMapper.selectList(new LambdaQueryWrapper<OrderReview>().eq(OrderReview::getWorkerId, workerId).eq(OrderReview::getStatus, "APPROVED"));
    }

    public List<OrderReview> adminReviews() {
        com.sharecampus.common.security.AccessGuard.requireRole("ADMIN");
        return reviewMapper.selectList(new LambdaQueryWrapper<OrderReview>().orderByDesc(OrderReview::getCreateTime));
    }

    public WorkerRating getWorkerRating(Long workerId) {
        WorkerRating rating = ratingMapper.selectById(workerId);
        if (rating == null) {
            rating = new WorkerRating();
            rating.setWorkerId(workerId);
            rating.setTotalScore(0);
            rating.setReviewCount(0);
            rating.setAvgRating(BigDecimal.ZERO);
        }
        return rating;
    }

    @Transactional
    public List<String> saveImages(Long reviewId, List<org.springframework.web.multipart.MultipartFile> files) {
        OrderReview review = reviewMapper.selectOne(new LambdaQueryWrapper<OrderReview>()
                .eq(OrderReview::getId, reviewId).last("FOR UPDATE"));
        if (review == null || !com.sharecampus.common.security.AccessGuard.userId().equals(review.getUserId())) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.FORBIDDEN);
        }
        if (files == null || files.isEmpty() || files.size() > 9 || !"PENDING".equals(review.getStatus())) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.PARAM_ERROR);
        }
        List<String> urls = new ArrayList<>();
        for (org.springframework.web.multipart.MultipartFile file : files) {
            if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024 || !java.util.Set.of("image/jpeg", "image/png", "image/webp").contains(file.getContentType())) {
                throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.PARAM_ERROR);
            }
            var response = fileClient.upload(file);
            if (response.getCode() != 200 || response.getData() == null) throw new com.sharecampus.common.core.exception.BizException(
                    com.sharecampus.common.core.exception.ErrorCode.INTERNAL_ERROR);
            urls.add(response.getData());
        }
        review.setImages(String.join(",", urls));
        reviewMapper.updateById(review);
        return urls;
    }

    private void updateWorkerRating(Long workerId, Integer score) {
        if (workerId == null || score == null) return;
        ratingMapper.ensure(workerId, com.sharecampus.common.security.AccessGuard.tenantId());
        WorkerRating rating = ratingMapper.lock(workerId);
        rating.setTotalScore(rating.getTotalScore() + score);
        rating.setReviewCount(rating.getReviewCount() + 1);
        rating.setAvgRating(new BigDecimal(rating.getTotalScore()).divide(new BigDecimal(rating.getReviewCount()), 1, RoundingMode.HALF_UP));
        ratingMapper.updateById(rating);
    }
}
