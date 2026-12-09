package com.sharecampus.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.order.entity.AftercareCase;
import com.sharecampus.order.entity.AftercareLog;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.feign.UserOrderClient;
import com.sharecampus.order.mapper.AftercareCaseMapper;
import com.sharecampus.order.mapper.AftercareLogMapper;
import com.sharecampus.order.mapper.OrderMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AftercareService {
    private final AftercareCaseMapper cases;
    private final AftercareLogMapper logs;
    private final OrderMapper orders;
    private final UserOrderClient users;

    @Transactional
    public AftercareCase create(String orderNo, String type, String reason, String requestId) {
        AccessGuard.requireRole("STUDENT");
        requireText(reason);
        if (!List.of("COMPLAINT", "REWORK").contains(type == null ? "" : type)
                || requestId == null || !requestId.matches("[a-zA-Z0-9-]{16,64}")) throw new BizException(ErrorCode.PARAM_ERROR);
        Order found = orders.selectOne(new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (found == null) throw new BizException(ErrorCode.NOT_FOUND);
        Order order = orders.selectOne(new LambdaQueryWrapper<Order>().eq(Order::getOrderId, found.getOrderId())
                .eq(Order::getOrderNo, orderNo).last("FOR UPDATE"));
        if (!Objects.equals(order.getUserId(), AccessGuard.userId())) throw new BizException(ErrorCode.FORBIDDEN);
        var duplicate = cases.selectOne(new LambdaQueryWrapper<AftercareCase>().eq(AftercareCase::getRequestId, requestId)
                .eq(AftercareCase::getUserId, AccessGuard.userId()));
        if (duplicate != null) {
            if (!orderNo.equals(duplicate.getOrderNo()) || !type.equals(duplicate.getType()) || !reason.equals(duplicate.getReason())) {
                throw new BizException(ErrorCode.PARAM_ERROR);
            }
            return duplicate;
        }
        if (!"COMPLETED".equals(order.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        if (cases.selectCount(new LambdaQueryWrapper<AftercareCase>().eq(AftercareCase::getOrderId, order.getOrderId())
                .notIn(AftercareCase::getStatus, "RESOLVED", "REJECTED")) > 0) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "该订单已有处理中售后");
        }
        AftercareCase row = new AftercareCase();
        row.setOrderId(order.getOrderId());
        row.setActiveOrderId(order.getOrderId());
        row.setOrderNo(orderNo);
        row.setUserId(AccessGuard.userId());
        row.setWorkerId(order.getWorkerId());
        row.setRequestId(requestId);
        row.setType(type);
        row.setReason(reason);
        row.setStatus("OPEN");
        row.setAppealCount(0);
        try {
            cases.insert(row);
        } catch (org.springframework.dao.DuplicateKeyException keyViolation) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "该订单已有处理中售后");
        }
        log(row, "学生提交" + ("REWORK".equals(type) ? "返修" : "投诉") + "申请");
        return row;
    }

    public List<AftercareCase> list(String orderNo, int page) {
        if (page < 1) throw new BizException(ErrorCode.PARAM_ERROR);
        var query = new LambdaQueryWrapper<AftercareCase>()
                .eq(orderNo != null && !orderNo.isBlank(), AftercareCase::getOrderNo, orderNo);
        String role = UserContext.get() == null ? "" : UserContext.get().getUserType();
        switch (role) {
            case "ADMIN" -> AccessGuard.userId();
            case "WORKER" -> query.eq(AftercareCase::getWorkerId, AccessGuard.userId());
            default -> query.eq(AftercareCase::getUserId, AccessGuard.userId());
        }
        return cases.selectPage(new Page<>(page, 20), query.orderByDesc(AftercareCase::getId)).getRecords();
    }

    public Map<String, Object> detail(Long id) {
        var row = cases.selectById(id);
        if (row == null) throw new BizException(ErrorCode.NOT_FOUND);
        requireParticipant(row);
        return Map.of("case", row, "logs", logs.selectList(new LambdaQueryWrapper<AftercareLog>()
                .eq(AftercareLog::getCaseId, id).orderByAsc(AftercareLog::getId)));
    }

    @Transactional
    public void handle(Long id, String action, String remark, Long workerId) {
        requireText(remark);
        // 与创建请求采用相同的订单锁顺序，防止结案重开与新申请并发。
        var found = cases.selectById(id);
        if (found == null) throw new BizException(ErrorCode.NOT_FOUND);
        orders.selectOne(new LambdaQueryWrapper<Order>().eq(Order::getOrderId, found.getOrderId())
                .eq(Order::getOrderNo, found.getOrderNo()).last("FOR UPDATE"));
        var row = cases.selectOne(new LambdaQueryWrapper<AftercareCase>().eq(AftercareCase::getId, id).last("FOR UPDATE"));
        requireParticipant(row);
        switch (action == null ? "" : action) {
            case "ACCEPT" -> {
                AccessGuard.requireRole("ADMIN");
                requireStatus(row, "OPEN", "APPEALED");
                if (workerId == null || users.workerEligible(workerId).getCode() != 200) throw new BizException(ErrorCode.FORBIDDEN);
                row.setWorkerId(workerId);
                row.setStatus("IN_PROGRESS");
            }
            case "REJECT" -> {
                AccessGuard.requireRole("ADMIN");
                requireStatus(row, "OPEN", "APPEALED");
                row.setStatus("REJECTED");
                row.setActiveOrderId(null);
            }
            case "SUBMIT" -> {
                AccessGuard.requireRole("WORKER");
                if (!Objects.equals(row.getWorkerId(), AccessGuard.userId())) throw new BizException(ErrorCode.FORBIDDEN);
                requireStatus(row, "IN_PROGRESS");
                row.setStatus("WAIT_CONFIRM");
            }
            case "CONFIRM" -> {
                requireOwner(row);
                requireStatus(row, "WAIT_CONFIRM");
                row.setStatus("RESOLVED");
                row.setActiveOrderId(null);
            }
            case "APPEAL" -> {
                requireOwner(row);
                requireStatus(row, "REJECTED", "WAIT_CONFIRM", "RESOLVED");
                if (cases.selectCount(new LambdaQueryWrapper<AftercareCase>().eq(AftercareCase::getOrderId, row.getOrderId())
                        .ne(AftercareCase::getId, id).notIn(AftercareCase::getStatus, "REJECTED", "RESOLVED")) > 0) {
                    throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "订单已有另一项处理中售后");
                }
                row.setAppealCount(row.getAppealCount() + 1);
                row.setStatus("APPEALED");
                row.setActiveOrderId(row.getOrderId());
            }
            default -> throw new BizException(ErrorCode.PARAM_ERROR);
        }
        row.setResolution(remark);
        cases.updateById(row);
        log(row, remark);
    }

    private void requireOwner(AftercareCase row) {
        if (!Objects.equals(row.getUserId(), AccessGuard.userId())) throw new BizException(ErrorCode.FORBIDDEN);
    }

    private void requireParticipant(AftercareCase row) {
        long user = AccessGuard.userId();
        if (!"ADMIN".equals(UserContext.get().getUserType()) && !Objects.equals(row.getUserId(), user)
                && !Objects.equals(row.getWorkerId(), user)) throw new BizException(ErrorCode.FORBIDDEN);
    }

    private void requireStatus(AftercareCase row, String... statuses) {
        if (!List.of(statuses).contains(row.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
    }

    private void requireText(String text) {
        if (text == null || text.isBlank() || text.length() > 500) throw new BizException(ErrorCode.PARAM_ERROR);
    }

    private void log(AftercareCase row, String remark) {
        AftercareLog entry = new AftercareLog();
        entry.setCaseId(row.getId());
        entry.setOperatorId(AccessGuard.userId());
        entry.setStatus(row.getStatus());
        entry.setRemark(remark);
        logs.insert(entry);
    }
}
