package com.sharecampus.order.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.order.OrderIdGenerator;
import com.sharecampus.order.entity.CampusAsset;
import com.sharecampus.order.entity.MaintenanceInspectionPlan;
import com.sharecampus.order.entity.MaintenanceInspectionTask;
import com.sharecampus.order.entity.MaintenanceReminder;
import com.sharecampus.order.feign.UserOrderClient;
import com.sharecampus.order.mapper.CampusAssetMapper;
import com.sharecampus.order.mapper.MaintenanceInspectionPlanMapper;
import com.sharecampus.order.mapper.MaintenanceInspectionTaskMapper;
import com.sharecampus.order.mapper.MaintenanceReminderMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MaintenanceInspectionService {
    private static final int REMINDER_LEAD_DAYS = 30;
    private final MaintenanceInspectionPlanMapper plans;
    private final MaintenanceInspectionTaskMapper tasks;
    private final MaintenanceReminderMapper reminders;
    private final CampusAssetMapper assets;
    private final UserOrderClient users;
    private final MaintenanceService maintenance;
    private final OrderIdGenerator ids;

    public record PlanInput(Long id, Long assetId, Long workerId, String title, Integer inspectionIntervalDays,
                            LocalDate nextInspectionOn, String checklist, Integer maintenanceIntervalDays,
                            LocalDate nextMaintenanceOn, boolean enabled) {}
    public record CheckAnswer(String item, Boolean passed, String note) {}
    public record SubmitInput(List<CheckAnswer> checks, String note) {}
    public record ReminderDecision(LocalDate completedOn, String note) {}
    public record TaskView(MaintenanceInspectionTask task, String assetCode, String assetName, String checklist) {}

    public List<MaintenanceInspectionPlan> plans() {
        AccessGuard.requireRole("ADMIN");
        return plans.selectList(new LambdaQueryWrapper<MaintenanceInspectionPlan>().orderByDesc(MaintenanceInspectionPlan::getId));
    }

    @Transactional
    public MaintenanceInspectionPlan savePlan(PlanInput input) {
        AccessGuard.requireRole("ADMIN");
        validatePlan(input);
        CampusAsset asset = assets.selectById(input.assetId());
        if (asset == null || !"ACTIVE".equals(asset.getStatus())) throw new BizException(ErrorCode.NOT_FOUND);
        requireEligibleWorker(input.workerId());
        MaintenanceInspectionPlan plan = input.id() == null
                ? plans.selectOne(new LambdaQueryWrapper<MaintenanceInspectionPlan>().eq(MaintenanceInspectionPlan::getAssetId, input.assetId()).last("FOR UPDATE"))
                : plans.selectOne(new LambdaQueryWrapper<MaintenanceInspectionPlan>().eq(MaintenanceInspectionPlan::getId, input.id()).last("FOR UPDATE"));
        if (input.id() != null && plan == null) throw new BizException(ErrorCode.NOT_FOUND);
        if (plan == null) {
            plan = new MaintenanceInspectionPlan();
            plan.setId(ids.nextId());
        } else if (!Objects.equals(plan.getAssetId(), input.assetId())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "巡检计划不能更换设备");
        }
        plan.setAssetId(input.assetId());
        plan.setWorkerId(input.workerId());
        plan.setTitle(input.title().trim());
        plan.setInspectionIntervalDays(input.inspectionIntervalDays());
        plan.setNextInspectionOn(input.nextInspectionOn());
        plan.setChecklist(normalizeChecklist(input.checklist()));
        plan.setMaintenanceIntervalDays(input.maintenanceIntervalDays());
        plan.setNextMaintenanceOn(input.nextMaintenanceOn());
        plan.setStatus(input.enabled() ? "ACTIVE" : "PAUSED");
        try {
            if (plan.getCreateTime() == null) plans.insert(plan); else plans.updateById(plan);
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR, "该设备已有巡检计划");
        }
        return plan;
    }

    public List<TaskView> myTasks() {
        AccessGuard.requireRole("WORKER");
        Long workerId = AccessGuard.userId();
        List<MaintenanceInspectionTask> rows = tasks.selectList(new LambdaQueryWrapper<MaintenanceInspectionTask>()
                .eq(MaintenanceInspectionTask::getWorkerId, workerId).orderByDesc(MaintenanceInspectionTask::getScheduledOn)
                .orderByDesc(MaintenanceInspectionTask::getId).last("LIMIT 100"));
        return taskViews(rows);
    }

    public List<TaskView> tasks(String status) {
        AccessGuard.requireRole("ADMIN");
        List<MaintenanceInspectionTask> rows = tasks.selectList(new LambdaQueryWrapper<MaintenanceInspectionTask>()
                .eq(status != null && !status.isBlank(), MaintenanceInspectionTask::getStatus, status)
                .orderByDesc(MaintenanceInspectionTask::getScheduledOn).orderByDesc(MaintenanceInspectionTask::getId).last("LIMIT 500"));
        return taskViews(rows);
    }

    @Transactional
    public MaintenanceInspectionTask submit(Long taskId, SubmitInput input) {
        AccessGuard.requireRole("WORKER");
        if (taskId == null || input == null || input.checks() == null || input.checks().isEmpty()
                || input.note() != null && input.note().length() > 1000) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceInspectionTask task = tasks.selectOne(new LambdaQueryWrapper<MaintenanceInspectionTask>()
                .eq(MaintenanceInspectionTask::getId, taskId).last("FOR UPDATE"));
        if (task == null) throw new BizException(ErrorCode.NOT_FOUND);
        if (!Objects.equals(task.getWorkerId(), AccessGuard.userId())) throw new BizException(ErrorCode.FORBIDDEN);
        MaintenanceInspectionPlan plan = plans.selectById(task.getPlanId());
        if (plan == null) throw new BizException(ErrorCode.NOT_FOUND);
        List<String> checklist = checklistItems(plan.getChecklist());
        List<CheckAnswer> normalized = normalizeAnswers(input.checks(), checklist);
        String json = JSONUtil.toJsonStr(normalized);
        boolean abnormal = normalized.stream().anyMatch(answer -> !answer.passed());
        String note = input.note() == null ? "" : input.note().trim();
        if (!"PENDING".equals(task.getStatus())) {
            if (("COMPLETED".equals(task.getStatus()) || "ABNORMAL".equals(task.getStatus()))
                    && Objects.equals(task.getChecklistResult(), json)
                    && Objects.equals(task.getResultNote(), note)) return task;
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        task.setChecklistResult(json);
        task.setResultNote(note);
        task.setCompletedBy(AccessGuard.userId());
        task.setCompletedAt(LocalDateTime.now(ZoneId.of("Asia/Shanghai")));
        task.setAbnormal(abnormal);
        task.setStatus(abnormal ? "ABNORMAL" : "COMPLETED");
        if (abnormal) {
            String failedItems = normalized.stream().filter(answer -> !answer.passed())
                    .map(answer -> answer.item() + (answer.note().isBlank() ? "" : "：" + answer.note()))
                    .reduce((first, second) -> first + "；" + second).orElse("巡检发现异常");
            task.setMaintenanceRequestId(maintenance.createInspectionAnomalyRequest(task.getAssetId(), task.getId(), failedItems, note));
        }
        tasks.updateById(task);
        return task;
    }

    public List<MaintenanceReminder> reminders(boolean openOnly) {
        AccessGuard.requireRole("ADMIN");
        return reminders.selectList(new LambdaQueryWrapper<MaintenanceReminder>()
                .eq(openOnly, MaintenanceReminder::getStatus, "OPEN")
                .orderByAsc(MaintenanceReminder::getDueOn).orderByDesc(MaintenanceReminder::getId).last("LIMIT 500"));
    }

    @Transactional
    public MaintenanceReminder acknowledge(Long reminderId, ReminderDecision decision) {
        AccessGuard.requireRole("ADMIN");
        if (reminderId == null || decision == null || decision.completedOn() == null
                || decision.completedOn().isAfter(LocalDate.now(ZoneId.of("Asia/Shanghai")))
                || decision.note() == null || decision.note().isBlank() || decision.note().length() > 500)
            throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceReminder reminder = reminders.selectOne(new LambdaQueryWrapper<MaintenanceReminder>()
                .eq(MaintenanceReminder::getId, reminderId).last("FOR UPDATE"));
        if (reminder == null) throw new BizException(ErrorCode.NOT_FOUND);
        if ("ACKNOWLEDGED".equals(reminder.getStatus())) {
            if (Objects.equals(reminder.getCompletedOn(), decision.completedOn()) && Objects.equals(reminder.getNote(), decision.note())) return reminder;
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        MaintenanceInspectionPlan plan = plans.selectOne(new LambdaQueryWrapper<MaintenanceInspectionPlan>()
                .eq(MaintenanceInspectionPlan::getId, reminder.getPlanId()).last("FOR UPDATE"));
        if (plan == null || plan.getMaintenanceIntervalDays() == null) throw new BizException(ErrorCode.NOT_FOUND);
        reminder.setStatus("ACKNOWLEDGED");
        reminder.setAcknowledgedBy(AccessGuard.userId());
        reminder.setAcknowledgedAt(LocalDateTime.now(ZoneId.of("Asia/Shanghai")));
        reminder.setCompletedOn(decision.completedOn());
        reminder.setNote(decision.note().trim());
        reminders.updateById(reminder);
        plan.setNextMaintenanceOn(decision.completedOn().plusDays(plan.getMaintenanceIntervalDays()));
        plans.updateById(plan);
        return reminder;
    }

    @Transactional
    public int generateDueForPlan(Long planId, LocalDate today) {
        MaintenanceInspectionPlan plan = plans.selectOne(new LambdaQueryWrapper<MaintenanceInspectionPlan>()
                .eq(MaintenanceInspectionPlan::getId, planId).last("FOR UPDATE"));
        if (plan == null || !"ACTIVE".equals(plan.getStatus())) return 0;
        int created = 0;
        LocalDate nextInspection = plan.getNextInspectionOn();
        int generated = 0;
        while (nextInspection != null && !nextInspection.isAfter(today) && generated < 52) {
            MaintenanceInspectionTask task = new MaintenanceInspectionTask();
            task.setId(ids.nextId());
            task.setPlanId(plan.getId());
            task.setAssetId(plan.getAssetId());
            task.setWorkerId(plan.getWorkerId());
            task.setScheduledOn(nextInspection);
            task.setStatus("PENDING");
            try {
                tasks.insert(task);
                created++;
            } catch (DuplicateKeyException ignored) { }
            nextInspection = nextInspection.plusDays(plan.getInspectionIntervalDays());
            generated++;
        }
        if (nextInspection != null && !nextInspection.isAfter(today)) nextInspection = today.plusDays(plan.getInspectionIntervalDays());
        plan.setNextInspectionOn(nextInspection);
        if (plan.getNextMaintenanceOn() != null && !plan.getNextMaintenanceOn().isAfter(today.plusDays(REMINDER_LEAD_DAYS))) {
            MaintenanceReminder reminder = new MaintenanceReminder();
            reminder.setId(ids.nextId());
            reminder.setPlanId(plan.getId());
            reminder.setAssetId(plan.getAssetId());
            reminder.setDueOn(plan.getNextMaintenanceOn());
            reminder.setStatus("OPEN");
            try { reminders.insert(reminder); created++; } catch (DuplicateKeyException ignored) { }
        }
        plans.updateById(plan);
        return created;
    }

    private List<TaskView> taskViews(List<MaintenanceInspectionTask> rows) {
        if (rows.isEmpty()) return List.of();
        Set<Long> assetIds = rows.stream().map(MaintenanceInspectionTask::getAssetId).collect(java.util.stream.Collectors.toSet());
        Set<Long> planIds = rows.stream().map(MaintenanceInspectionTask::getPlanId).collect(java.util.stream.Collectors.toSet());
        Map<Long, CampusAsset> assetById = new HashMap<>();
        assets.selectList(new LambdaQueryWrapper<CampusAsset>().in(CampusAsset::getId, assetIds))
                .forEach(asset -> assetById.put(asset.getId(), asset));
        Map<Long, MaintenanceInspectionPlan> planById = new HashMap<>();
        plans.selectList(new LambdaQueryWrapper<MaintenanceInspectionPlan>().in(MaintenanceInspectionPlan::getId, planIds))
                .forEach(plan -> planById.put(plan.getId(), plan));
        return rows.stream().map(task -> {
            CampusAsset asset = assetById.get(task.getAssetId());
            MaintenanceInspectionPlan plan = planById.get(task.getPlanId());
            return new TaskView(task, asset == null ? "" : asset.getAssetCode(), asset == null ? "" : asset.getName(),
                    plan == null ? "" : plan.getChecklist());
        }).toList();
    }

    private void validatePlan(PlanInput input) {
        if (input == null || input.assetId() == null || input.workerId() == null || input.title() == null
                || input.title().isBlank() || input.title().length() > 120 || input.inspectionIntervalDays() == null
                || input.inspectionIntervalDays() < 1 || input.inspectionIntervalDays() > 365
                || input.nextInspectionOn() == null || input.nextInspectionOn().isBefore(LocalDate.now(ZoneId.of("Asia/Shanghai")))
                || input.nextInspectionOn().isAfter(LocalDate.now(ZoneId.of("Asia/Shanghai")).plusYears(2)))
            throw new BizException(ErrorCode.PARAM_ERROR);
        List<String> checklist = checklistItems(input.checklist());
        if (checklist.isEmpty() || checklist.size() > 20 || checklist.stream().anyMatch(item -> item.length() > 100)
                || new HashSet<>(checklist).size() != checklist.size())
            throw new BizException(ErrorCode.PARAM_ERROR);
        boolean maintenanceConfigured = input.maintenanceIntervalDays() != null || input.nextMaintenanceOn() != null;
        if (maintenanceConfigured && (input.maintenanceIntervalDays() == null || input.maintenanceIntervalDays() < 1
                || input.maintenanceIntervalDays() > 3650 || input.nextMaintenanceOn() == null))
            throw new BizException(ErrorCode.PARAM_ERROR);
    }

    private String normalizeChecklist(String value) {
        return String.join("\n", checklistItems(value));
    }

    private List<String> checklistItems(String value) {
        if (value == null || value.isBlank() || value.length() > 2000) return List.of();
        return value.lines().map(String::trim).filter(item -> !item.isEmpty()).toList();
    }

    private List<CheckAnswer> normalizeAnswers(List<CheckAnswer> answers, List<String> checklist) {
        Set<String> seen = new HashSet<>();
        List<CheckAnswer> normalized = new ArrayList<>();
        for (CheckAnswer answer : answers) {
            if (answer == null || answer.item() == null || answer.passed() == null
                    || answer.note() != null && answer.note().length() > 200 || !checklist.contains(answer.item())
                    || !seen.add(answer.item())) throw new BizException(ErrorCode.PARAM_ERROR);
        }
        if (seen.size() != checklist.size()) throw new BizException(ErrorCode.PARAM_ERROR, "请完成全部巡检检查项");
        for (String item : checklist) {
            CheckAnswer answer = answers.stream().filter(candidate -> item.equals(candidate.item())).findFirst().orElseThrow();
            normalized.add(new CheckAnswer(item, answer.passed(), answer.note() == null ? "" : answer.note().trim()));
        }
        return normalized;
    }

    private void requireEligibleWorker(Long workerId) {
        Result<Void> response = users.workerEligible(workerId);
        if (response == null || response.getCode() != 200) throw new BizException(ErrorCode.FORBIDDEN);
    }
}
