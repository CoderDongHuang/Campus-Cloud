package com.sharecampus.order.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.service.MaintenanceService;
import com.sharecampus.order.service.MaintenanceSchedulingService;
import com.sharecampus.order.service.MaintenanceInspectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/order/maintenance")
@RequiredArgsConstructor
public class MaintenanceController {
    private final MaintenanceService service;
    private final MaintenanceSchedulingService scheduling;
    private final MaintenanceInspectionService inspections;
    private final com.sharecampus.order.feign.UserOrderClient userClient;
    record CreateRequest(String requestId, Long spaceId, Long assetId, String title, String description, String priority, String contactName, String contactPhone) {}
    record QuoteRequest(BigDecimal amount) {}
    record AssignRequest(Long workerId, LocalDateTime scheduledStartAt, Integer durationMinutes, String requiredSkill) {}
    record CheckinRequest(String note, String photo) {}
    record CompleteRequest(String result, String beforePhotos, String afterPhotos, Integer laborMinutes) {}
    record ConfirmRequest(boolean accepted, String remark) {}
    record MaterialRequest(String materialCode, String name, String unit) {}
    record StockRequest(String operationId, Integer quantity, String note, BigDecimal unitCost) {}
    record ConsumeMaterialRequest(String operationId, Long materialId, Integer quantity, String note) {}
    record SkillDecisionRequest(boolean approved, String note) {}

    @GetMapping("/materials")
    public Result<List<MaintenanceMaterial>> materials() {
        return Result.success(service.materials());
    }

    @PostMapping("/admin/materials")
    public Result<MaintenanceMaterial> createMaterial(@RequestBody MaterialRequest request) {
        return Result.success(service.createMaterial(request.materialCode(), request.name(), request.unit()));
    }

    @GetMapping("/admin/materials/{id}/history")
    public Result<List<MaintenanceMaterialLog>> materialHistory(@PathVariable Long id,
                                                               @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.materialHistory(id, page));
    }

    @GetMapping("/admin/materials/{id}/cost")
    public Result<MaintenanceService.MaterialCost> materialCost(@PathVariable Long id) {
        return Result.success(service.materialCost(id));
    }

    @PutMapping("/admin/materials/{id}/stock")
    public Result<MaintenanceMaterial> restockMaterial(@PathVariable Long id, @RequestBody StockRequest request) {
        return Result.success(service.restockMaterial(id, request.operationId(), request.quantity(), request.note(), request.unitCost()));
    }

    @PostMapping("/worker/{id}/materials")
    public Result<MaintenanceMaterial> consumeMaterial(@PathVariable Long id, @RequestBody ConsumeMaterialRequest request) {
        return Result.success(service.consumeMaterial(id, request.operationId(), request.materialId(),
                request.quantity(), request.note()));
    }

    @PostMapping("/worker/{id}/materials/return")
    public Result<MaintenanceMaterial> returnMaterial(@PathVariable Long id, @RequestBody ConsumeMaterialRequest request) {
        return Result.success(service.returnMaterial(id, request.operationId(), request.materialId(),
                request.quantity(), request.note()));
    }

    @GetMapping("/spaces")
    public Result<List<MaintenanceSpace>> spaces(@RequestParam(required = false) Long parentId) {
        return Result.success(service.spaces(parentId));
    }

    @PostMapping("/admin/spaces")
    public Result<MaintenanceSpace> saveSpace(@RequestBody MaintenanceSpace space) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.saveSpace(space));
    }

    @GetMapping("/assets")
    public Result<List<CampusAsset>> assets(@RequestParam(required = false) Long spaceId) {
        return Result.success(service.assets(spaceId));
    }

    @GetMapping("/admin/assets/{assetId}/history")
    public Result<List<MaintenanceRequest>> assetHistory(@PathVariable Long assetId) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.assetHistory(assetId));
    }

    @PostMapping("/admin/assets")
    public Result<CampusAsset> saveAsset(@RequestBody CampusAsset asset) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.saveAsset(asset));
    }

    @GetMapping("/admin/sla")
    public Result<List<MaintenanceSlaPolicy>> policies() {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.policies());
    }

    @PostMapping("/admin/sla")
    public Result<MaintenanceSlaPolicy> savePolicy(@RequestBody MaintenanceSlaPolicy policy) {
        AccessGuard.requireRole("ADMIN");
        return Result.success(service.savePolicy(policy));
    }

    @PostMapping
    public Result<MaintenanceRequest> create(@RequestBody CreateRequest request) {
        String name = request.contactName();
        String phone = request.contactPhone();
        if (name == null && phone == null) {
            Map<String, Object> contact = userClient.contact(AccessGuard.userId()).getData();
            name = String.valueOf(contact.get("nickname"));
            phone = String.valueOf(contact.get("phone"));
        }
        return Result.success(service.createWithContact(request.requestId(), request.spaceId(), request.assetId(),
                request.title(), request.description(), request.priority(), name, phone));
    }

    @GetMapping
    public Result<List<MaintenanceRequest>> list(@RequestParam(required = false) String status,
                                                 @RequestParam(defaultValue = "1") int page) {
        return Result.success(service.list(status, page));
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        Map<String, Object> result = new java.util.HashMap<>(service.detail(id));
        MaintenanceRequest request = (MaintenanceRequest) result.get("request");
        if (request.getUserId() != null && request.getUserId() > 0) result.put("studentContact", userClient.contact(request.getUserId()).getData());
        if (request.getWorkerId() != null) result.put("workerContact", userClient.contact(request.getWorkerId()).getData());
        return Result.success(result);
    }

    @PutMapping("/admin/{id}/quote")
    public Result<Void> quote(@PathVariable Long id, @RequestBody QuoteRequest request) {
        service.quote(id, request.amount());
        return Result.success();
    }

    @PutMapping("/{id}/simulate-payment")
    public Result<Void> simulatePayment(@PathVariable Long id) {
        service.simulatePayment(id);
        return Result.success();
    }

    @PutMapping("/admin/{id}/assign")
    public Result<Void> assign(@PathVariable Long id, @RequestBody AssignRequest request) {
        service.assignScheduled(id, request.workerId(), request.scheduledStartAt(), request.durationMinutes(), request.requiredSkill());
        return Result.success();
    }

    @GetMapping("/worker/scheduling")
    public Result<MaintenanceSchedulingService.WorkerDetail> workerScheduling() {
        return Result.success(scheduling.myDetails());
    }

    @PutMapping("/worker/scheduling/weekly")
    public Result<List<MaintenanceWorkerSchedule>> saveWorkerSchedules(@RequestBody List<MaintenanceSchedulingService.ScheduleInput> request) {
        return Result.success(scheduling.saveMySchedules(request));
    }

    @PutMapping("/worker/scheduling/skills")
    public Result<List<MaintenanceWorkerSkill>> requestWorkerSkills(@RequestBody MaintenanceSchedulingService.SkillsInput request) {
        return Result.success(scheduling.requestMySkills(request.skills()));
    }

    @PutMapping("/worker/scheduling/areas")
    public Result<List<MaintenanceWorkerArea>> saveWorkerAreas(@RequestBody MaintenanceSchedulingService.AreasInput request) {
        return Result.success(scheduling.saveMyAreas(request.spaceIds()));
    }

    @PostMapping("/worker/scheduling/leaves")
    public Result<MaintenanceWorkerLeave> requestWorkerLeave(@RequestBody MaintenanceSchedulingService.LeaveInput request) {
        return Result.success(scheduling.requestMyLeave(request));
    }

    @GetMapping("/worker/scheduling/leaves")
    public Result<List<MaintenanceWorkerLeave>> workerLeaves() {
        return Result.success(scheduling.myLeaves());
    }

    @GetMapping("/admin/workers")
    public Result<List<MaintenanceWorkerProfile>> workers() { return Result.success(scheduling.workers()); }

    @GetMapping("/admin/workers/{workerId}/scheduling")
    public Result<MaintenanceSchedulingService.WorkerDetail> workerDetails(@PathVariable Long workerId) {
        return Result.success(scheduling.workerDetails(workerId));
    }

    @GetMapping("/admin/worker-skills/pending")
    public Result<List<MaintenanceWorkerSkill>> pendingWorkerSkills() { return Result.success(scheduling.pendingSkills()); }

    @PutMapping("/admin/worker-skills/{skillId}/decision")
    public Result<MaintenanceWorkerSkill> decideWorkerSkill(@PathVariable Long skillId, @RequestBody SkillDecisionRequest request) {
        return Result.success(scheduling.decideSkill(skillId, request.approved(), request.note()));
    }

    @GetMapping("/admin/worker-leaves/pending")
    public Result<List<MaintenanceWorkerLeave>> pendingWorkerLeaves() { return Result.success(scheduling.pendingLeaves()); }

    @PutMapping("/admin/worker-leaves/{leaveId}/decision")
    public Result<MaintenanceWorkerLeave> decideWorkerLeave(@PathVariable Long leaveId,
                                                             @RequestBody MaintenanceSchedulingService.LeaveDecisionInput request) {
        return Result.success(scheduling.decideLeave(leaveId, request));
    }

    @GetMapping("/admin/{id}/candidates")
    public Result<List<MaintenanceSchedulingService.WorkerCandidate>> assignmentCandidates(
            @PathVariable Long id, @RequestParam LocalDateTime startsAt,
            @RequestParam int durationMinutes, @RequestParam(required = false) String requiredSkill) {
        return Result.success(scheduling.candidates(id, startsAt, durationMinutes, requiredSkill));
    }

    @GetMapping("/admin/inspection-plans")
    public Result<List<MaintenanceInspectionPlan>> inspectionPlans() { return Result.success(inspections.plans()); }

    @PutMapping("/admin/inspection-plans")
    public Result<MaintenanceInspectionPlan> saveInspectionPlan(@RequestBody MaintenanceInspectionService.PlanInput request) {
        return Result.success(inspections.savePlan(request));
    }

    @GetMapping("/admin/inspection-tasks")
    public Result<List<MaintenanceInspectionService.TaskView>> inspectionTasks(@RequestParam(required = false) String status) {
        return Result.success(inspections.tasks(status));
    }

    @GetMapping("/worker/inspection-tasks")
    public Result<List<MaintenanceInspectionService.TaskView>> myInspectionTasks() { return Result.success(inspections.myTasks()); }

    @PutMapping("/worker/inspection-tasks/{taskId}/submit")
    public Result<MaintenanceInspectionTask> submitInspection(@PathVariable Long taskId,
                                                               @RequestBody MaintenanceInspectionService.SubmitInput request) {
        return Result.success(inspections.submit(taskId, request));
    }

    @GetMapping("/admin/maintenance-reminders")
    public Result<List<MaintenanceReminder>> maintenanceReminders(@RequestParam(defaultValue = "true") boolean openOnly) {
        return Result.success(inspections.reminders(openOnly));
    }

    @PutMapping("/admin/maintenance-reminders/{reminderId}/acknowledge")
    public Result<MaintenanceReminder> acknowledgeMaintenanceReminder(@PathVariable Long reminderId,
            @RequestBody MaintenanceInspectionService.ReminderDecision request) {
        return Result.success(inspections.acknowledge(reminderId, request));
    }

    @PutMapping("/worker/{id}/accept")
    public Result<Void> accept(@PathVariable Long id) {
        service.accept(id);
        return Result.success();
    }

    @PutMapping("/worker/{id}/checkin")
    public Result<Void> checkin(@PathVariable Long id, @RequestBody CheckinRequest request) {
        service.checkin(id, request.note(), request.photo());
        return Result.success();
    }

    @PutMapping("/worker/{id}/complete")
    public Result<Void> complete(@PathVariable Long id, @RequestBody CompleteRequest request) {
        service.complete(id, request.result(), request.beforePhotos(), request.afterPhotos(), request.laborMinutes());
        return Result.success();
    }

    @PutMapping("/{id}/confirm")
    public Result<Void> confirm(@PathVariable Long id, @RequestBody ConfirmRequest request) {
        service.confirm(id, request.accepted(), request.remark());
        return Result.success();
    }

    @PutMapping("/admin/inspection-requests/{id}/confirm")
    public Result<Void> confirmInspectionAnomaly(@PathVariable Long id, @RequestBody Map<String, String> request) {
        service.confirmInspectionAnomaly(id, request.get("remark"));
        return Result.success();
    }

    @PostMapping("/admin/escalate")
    public Result<Integer> escalate() {
        return Result.success(service.escalate());
    }
}
