package com.sharecampus.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.order.OrderIdGenerator;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.feign.UserOrderClient;
import com.sharecampus.order.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MaintenanceSchedulingService {
    private final MaintenanceWorkerProfileMapper profiles;
    private final MaintenanceWorkerScheduleMapper schedules;
    private final MaintenanceWorkerSkillMapper skills;
    private final MaintenanceWorkerAreaMapper areas;
    private final MaintenanceWorkerLeaveMapper leaves;
    private final MaintenanceRequestMapper requests;
    private final MaintenanceSpaceMapper spaces;
    private final UserOrderClient users;
    private final OrderIdGenerator ids;

    public record ScheduleInput(Integer dayOfWeek, LocalTime startTime, LocalTime endTime,
                                LocalDate validFrom, LocalDate validUntil) {}
    public record SkillsInput(List<String> skills) {}
    public record AreasInput(List<Long> spaceIds) {}
    public record LeaveInput(LocalDateTime startsAt, LocalDateTime endsAt, String reason) {}
    public record LeaveDecisionInput(boolean approved, String note) {}
    public record WorkerDetail(Long workerId, List<MaintenanceWorkerSchedule> schedules,
                               List<MaintenanceWorkerSkill> skills, List<MaintenanceWorkerArea> areas,
                               List<MaintenanceWorkerLeave> leaves) {}
    public record WorkerCandidate(Long workerId, boolean eligible, boolean skillMatch, boolean areaMatch,
                                  boolean scheduleMatch, boolean leaveConflict, boolean assignmentConflict) {
        public boolean available() {
            return eligible && skillMatch && areaMatch && scheduleMatch && !leaveConflict && !assignmentConflict;
        }
    }

    public WorkerDetail myDetails() {
        AccessGuard.requireRole("WORKER");
        return details(AccessGuard.userId());
    }

    public WorkerDetail workerDetails(Long workerId) {
        AccessGuard.requireRole("ADMIN");
        if (workerId == null) throw new BizException(ErrorCode.PARAM_ERROR);
        return details(workerId);
    }

    public List<MaintenanceWorkerProfile> workers() {
        AccessGuard.requireRole("ADMIN");
        return profiles.selectList(new LambdaQueryWrapper<MaintenanceWorkerProfile>()
                .orderByAsc(MaintenanceWorkerProfile::getWorkerId));
    }

    @Transactional
    public List<MaintenanceWorkerSchedule> saveMySchedules(List<ScheduleInput> input) {
        AccessGuard.requireRole("WORKER");
        Long workerId = AccessGuard.userId();
        requireEligibleWorker(workerId);
        List<ScheduleInput> normalized = validateSchedules(input);
        lockProfile(workerId);
        validateExistingAssignmentsAgainstSchedules(workerId, normalized);
        schedules.delete(new LambdaQueryWrapper<MaintenanceWorkerSchedule>()
                .eq(MaintenanceWorkerSchedule::getWorkerId, workerId));
        for (ScheduleInput slot : normalized) {
            MaintenanceWorkerSchedule row = new MaintenanceWorkerSchedule();
            row.setId(ids.nextId()); row.setWorkerId(workerId); row.setDayOfWeek(slot.dayOfWeek());
            row.setStartTime(slot.startTime()); row.setEndTime(slot.endTime());
            row.setValidFrom(slot.validFrom()); row.setValidUntil(slot.validUntil());
            schedules.insert(row);
        }
        return workerSchedules(workerId);
    }

    @Transactional
    public List<MaintenanceWorkerSkill> requestMySkills(List<String> input) {
        AccessGuard.requireRole("WORKER");
        Long workerId = AccessGuard.userId();
        requireEligibleWorker(workerId);
        if (input == null || input.size() > 40) throw new BizException(ErrorCode.PARAM_ERROR);
        lockProfile(workerId);
        TreeSet<String> requested = new TreeSet<>();
        for (String code : input) {
            String normalized = normalizeSkill(code);
            if (!requested.add(normalized)) throw new BizException(ErrorCode.PARAM_ERROR, "技能编号不能重复");
        }
        for (String code : requested) {
            MaintenanceWorkerSkill existing = skills.selectOne(new LambdaQueryWrapper<MaintenanceWorkerSkill>()
                    .eq(MaintenanceWorkerSkill::getWorkerId, workerId).eq(MaintenanceWorkerSkill::getSkillCode, code));
            if (existing == null) {
                MaintenanceWorkerSkill row = new MaintenanceWorkerSkill();
                row.setId(ids.nextId()); row.setWorkerId(workerId); row.setSkillCode(code); row.setStatus("PENDING");
                try { skills.insert(row); } catch (DuplicateKeyException ignored) { }
            } else if ("REJECTED".equals(existing.getStatus())) {
                existing.setStatus("PENDING"); existing.setReviewedBy(null); existing.setReviewedAt(null); existing.setReviewNote(null);
                skills.updateById(existing);
            }
        }
        return workerSkills(workerId);
    }

    @Transactional
    public List<MaintenanceWorkerArea> saveMyAreas(List<Long> spaceIds) {
        AccessGuard.requireRole("WORKER");
        Long workerId = AccessGuard.userId();
        requireEligibleWorker(workerId);
        if (spaceIds == null || spaceIds.isEmpty() || spaceIds.size() > 50 || new HashSet<>(spaceIds).size() != spaceIds.size())
            throw new BizException(ErrorCode.PARAM_ERROR);
        lockProfile(workerId);
        for (Long spaceId : spaceIds) {
            MaintenanceSpace space = spaces.selectById(spaceId);
            if (space == null || !"ACTIVE".equals(space.getStatus())) throw new BizException(ErrorCode.PARAM_ERROR, "服务区域包含不可用空间");
        }
        validateExistingAssignmentsAgainstAreas(workerId, spaceIds);
        areas.delete(new LambdaQueryWrapper<MaintenanceWorkerArea>().eq(MaintenanceWorkerArea::getWorkerId, workerId));
        for (Long spaceId : spaceIds) {
            MaintenanceWorkerArea row = new MaintenanceWorkerArea();
            row.setId(ids.nextId()); row.setWorkerId(workerId); row.setSpaceId(spaceId); areas.insert(row);
        }
        return workerAreas(workerId);
    }

    @Transactional
    public MaintenanceWorkerLeave requestMyLeave(LeaveInput input) {
        AccessGuard.requireRole("WORKER");
        Long workerId = AccessGuard.userId();
        requireEligibleWorker(workerId);
        validateLeave(input);
        lockProfile(workerId);
        if (leaves.selectCount(new LambdaQueryWrapper<MaintenanceWorkerLeave>()
                .eq(MaintenanceWorkerLeave::getWorkerId, workerId).in(MaintenanceWorkerLeave::getStatus, "PENDING", "APPROVED")
                .lt(MaintenanceWorkerLeave::getStartsAt, input.endsAt()).gt(MaintenanceWorkerLeave::getEndsAt, input.startsAt())) > 0)
            throw new BizException(ErrorCode.PARAM_ERROR, "请假时段与已有申请重叠");
        MaintenanceWorkerLeave leave = new MaintenanceWorkerLeave();
        leave.setId(ids.nextId()); leave.setWorkerId(workerId); leave.setStartsAt(input.startsAt());
        leave.setEndsAt(input.endsAt()); leave.setReason(input.reason().trim()); leave.setStatus("PENDING");
        leaves.insert(leave);
        return leave;
    }

    public List<MaintenanceWorkerLeave> myLeaves() {
        AccessGuard.requireRole("WORKER");
        return workerLeaves(AccessGuard.userId());
    }

    @Transactional
    public MaintenanceWorkerSkill decideSkill(Long skillId, boolean approved, String note) {
        AccessGuard.requireRole("ADMIN");
        if (skillId == null || note != null && note.length() > 500) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceWorkerSkill skill = skills.selectOne(new LambdaQueryWrapper<MaintenanceWorkerSkill>()
                .eq(MaintenanceWorkerSkill::getId, skillId).last("FOR UPDATE"));
        if (skill == null) throw new BizException(ErrorCode.NOT_FOUND);
        lockProfile(skill.getWorkerId());
        if (!"PENDING".equals(skill.getStatus())) {
            if (Objects.equals(skill.getReviewedBy(), AccessGuard.userId())
                    && Objects.equals(skill.getReviewNote(), note)
                    && (approved && "VERIFIED".equals(skill.getStatus()) || !approved && "REJECTED".equals(skill.getStatus()))) return skill;
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        skill.setStatus(approved ? "VERIFIED" : "REJECTED"); skill.setReviewedBy(AccessGuard.userId());
        skill.setReviewedAt(LocalDateTime.now(ZoneId.of("Asia/Shanghai"))); skill.setReviewNote(note);
        skills.updateById(skill);
        return skill;
    }

    public List<MaintenanceWorkerSkill> pendingSkills() {
        AccessGuard.requireRole("ADMIN");
        return skills.selectList(new LambdaQueryWrapper<MaintenanceWorkerSkill>()
                .eq(MaintenanceWorkerSkill::getStatus, "PENDING").orderByAsc(MaintenanceWorkerSkill::getId).last("LIMIT 500"));
    }

    public List<MaintenanceWorkerLeave> pendingLeaves() {
        AccessGuard.requireRole("ADMIN");
        return leaves.selectList(new LambdaQueryWrapper<MaintenanceWorkerLeave>()
                .eq(MaintenanceWorkerLeave::getStatus, "PENDING").orderByAsc(MaintenanceWorkerLeave::getStartsAt).last("LIMIT 500"));
    }

    @Transactional
    public MaintenanceWorkerLeave decideLeave(Long leaveId, LeaveDecisionInput input) {
        AccessGuard.requireRole("ADMIN");
        if (leaveId == null || input == null || input.note() != null && input.note().length() > 500)
            throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceWorkerLeave leave = leaves.selectOne(new LambdaQueryWrapper<MaintenanceWorkerLeave>()
                .eq(MaintenanceWorkerLeave::getId, leaveId).last("FOR UPDATE"));
        if (leave == null) throw new BizException(ErrorCode.NOT_FOUND);
        lockProfile(leave.getWorkerId());
        String nextStatus = input.approved() ? "APPROVED" : "REJECTED";
        if (!"PENDING".equals(leave.getStatus())) {
            if (Objects.equals(leave.getReviewedBy(), AccessGuard.userId()) && Objects.equals(leave.getReviewNote(), input.note())
                    && nextStatus.equals(leave.getStatus())) return leave;
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        if (input.approved() && hasAssignmentConflict(leave.getWorkerId(), leave.getStartsAt(), leave.getEndsAt(), null))
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW, "请先调整请假时段内已派发的维修工单");
        leave.setStatus(nextStatus); leave.setReviewedBy(AccessGuard.userId());
        leave.setReviewedAt(LocalDateTime.now(ZoneId.of("Asia/Shanghai"))); leave.setReviewNote(input.note());
        leaves.updateById(leave);
        return leave;
    }

    public List<WorkerCandidate> candidates(Long requestId, LocalDateTime startsAt, Integer durationMinutes, String skillCode) {
        AccessGuard.requireRole("ADMIN");
        if (requestId == null || startsAt == null || durationMinutes == null || durationMinutes < 15 || durationMinutes > 1440)
            throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceRequest request = requests.selectById(requestId);
        if (request == null) throw new BizException(ErrorCode.NOT_FOUND);
        String requiredSkill = skillCode == null || skillCode.isBlank() ? null : normalizeSkill(skillCode);
        LocalDateTime endsAt = startsAt.plusMinutes(durationMinutes);
        List<WorkerCandidate> result = new ArrayList<>();
        for (MaintenanceWorkerProfile profile : profiles.selectList(new LambdaQueryWrapper<MaintenanceWorkerProfile>()
                .orderByAsc(MaintenanceWorkerProfile::getWorkerId))) {
            result.add(evaluate(profile.getWorkerId(), request.getSpaceId(), startsAt, endsAt, requiredSkill, requestId));
        }
        return result.stream().filter(WorkerCandidate::available).toList();
    }

    @Transactional
    public void validateAssignment(Long workerId, Long requestId, Long spaceId, String skillCode,
                                  LocalDateTime startsAt, LocalDateTime endsAt) {
        requireEligibleWorker(workerId);
        if (startsAt == null || endsAt == null || !startsAt.isAfter(LocalDateTime.now(ZoneId.of("Asia/Shanghai")))
                || !endsAt.isAfter(startsAt) || Duration.between(startsAt, endsAt).toMinutes() > 1440)
            throw new BizException(ErrorCode.PARAM_ERROR, "派单时段应为未来且不超过 24 小时");
        String requiredSkill = skillCode == null || skillCode.isBlank() ? null : normalizeSkill(skillCode);
        lockProfile(workerId);
        WorkerCandidate candidate = evaluate(workerId, spaceId, startsAt, endsAt, requiredSkill, requestId);
        if (!candidate.available()) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW, "师傅技能、服务区域、排班或请假冲突，不满足该派单时段");
    }

    private WorkerCandidate evaluate(Long workerId, Long spaceId, LocalDateTime startsAt, LocalDateTime endsAt,
                                     String skillCode, Long excludeRequestId) {
        boolean eligible = false;
        try {
            Result<Void> response = users.workerEligible(workerId);
            eligible = response != null && response.getCode() == 200;
        } catch (RuntimeException ignored) { }
        boolean skillMatch = skillCode == null || skills.selectCount(new LambdaQueryWrapper<MaintenanceWorkerSkill>()
                .eq(MaintenanceWorkerSkill::getWorkerId, workerId).eq(MaintenanceWorkerSkill::getSkillCode, skillCode)
                .eq(MaintenanceWorkerSkill::getStatus, "VERIFIED")) > 0;
        boolean areaMatch = workerAreas(workerId).stream().anyMatch(area -> isAncestorOrSame(area.getSpaceId(), spaceId));
        boolean scheduleMatch = workerSchedules(workerId).stream().anyMatch(slot -> covers(slot, startsAt, endsAt));
        boolean leaveConflict = leaves.selectCount(new LambdaQueryWrapper<MaintenanceWorkerLeave>()
                .eq(MaintenanceWorkerLeave::getWorkerId, workerId).eq(MaintenanceWorkerLeave::getStatus, "APPROVED")
                .lt(MaintenanceWorkerLeave::getStartsAt, endsAt).gt(MaintenanceWorkerLeave::getEndsAt, startsAt)) > 0;
        boolean assignmentConflict = hasAssignmentConflict(workerId, startsAt, endsAt, excludeRequestId);
        return new WorkerCandidate(workerId, eligible, skillMatch, areaMatch, scheduleMatch, leaveConflict, assignmentConflict);
    }

    private boolean hasAssignmentConflict(Long workerId, LocalDateTime startsAt, LocalDateTime endsAt, Long excludeRequestId) {
        return requests.selectCount(new LambdaQueryWrapper<MaintenanceRequest>()
                .eq(MaintenanceRequest::getWorkerId, workerId)
                .in(MaintenanceRequest::getStatus, "ASSIGNED", "ACCEPTED", "IN_PROGRESS", "REWORK")
                .isNotNull(MaintenanceRequest::getScheduledStartAt).lt(MaintenanceRequest::getScheduledStartAt, endsAt)
                .gt(MaintenanceRequest::getScheduledEndAt, startsAt)
                .ne(excludeRequestId != null, MaintenanceRequest::getId, excludeRequestId)) > 0;
    }

    private void validateExistingAssignmentsAgainstSchedules(Long workerId, List<ScheduleInput> proposed) {
        List<MaintenanceRequest> assigned = activeScheduledRequests(workerId);
        for (MaintenanceRequest request : assigned) {
            if (proposed.stream().noneMatch(slot -> covers(slot, request.getScheduledStartAt(), request.getScheduledEndAt())))
                throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW, "新排班与已派维修时段冲突");
        }
    }

    private void validateExistingAssignmentsAgainstAreas(Long workerId, List<Long> proposedAreas) {
        for (MaintenanceRequest request : activeScheduledRequests(workerId)) {
            if (proposedAreas.stream().noneMatch(areaId -> isAncestorOrSame(areaId, request.getSpaceId())))
                throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW, "服务区域不能移除已有工单的地点");
        }
    }

    private List<MaintenanceRequest> activeScheduledRequests(Long workerId) {
        return requests.selectList(new LambdaQueryWrapper<MaintenanceRequest>()
                .eq(MaintenanceRequest::getWorkerId, workerId).in(MaintenanceRequest::getStatus, "ASSIGNED", "ACCEPTED", "IN_PROGRESS", "REWORK")
                .isNotNull(MaintenanceRequest::getScheduledStartAt).ge(MaintenanceRequest::getScheduledStartAt,
                        LocalDateTime.now(ZoneId.of("Asia/Shanghai"))));
    }

    private boolean covers(MaintenanceWorkerSchedule schedule, LocalDateTime startsAt, LocalDateTime endsAt) {
        return schedule.getDayOfWeek() == startsAt.getDayOfWeek().getValue()
                && startsAt.toLocalDate().equals(endsAt.toLocalDate())
                && !startsAt.toLocalDate().isBefore(schedule.getValidFrom())
                && !startsAt.toLocalDate().isAfter(schedule.getValidUntil())
                && !startsAt.toLocalTime().isBefore(schedule.getStartTime())
                && !endsAt.toLocalTime().isAfter(schedule.getEndTime());
    }

    private boolean covers(ScheduleInput schedule, LocalDateTime startsAt, LocalDateTime endsAt) {
        return schedule.dayOfWeek().equals(startsAt.getDayOfWeek().getValue())
                && startsAt.toLocalDate().equals(endsAt.toLocalDate())
                && !startsAt.toLocalDate().isBefore(schedule.validFrom())
                && !startsAt.toLocalDate().isAfter(schedule.validUntil())
                && !startsAt.toLocalTime().isBefore(schedule.startTime())
                && !endsAt.toLocalTime().isAfter(schedule.endTime());
    }

    private boolean isAncestorOrSame(Long ancestorId, Long spaceId) {
        Long currentId = spaceId;
        for (int depth = 0; currentId != null && depth < 32; depth++) {
            if (ancestorId.equals(currentId)) return true;
            MaintenanceSpace current = spaces.selectById(currentId);
            if (current == null) return false;
            currentId = current.getParentId();
        }
        return false;
    }

    private List<ScheduleInput> validateSchedules(List<ScheduleInput> input) {
        if (input == null || input.isEmpty() || input.size() > 21) throw new BizException(ErrorCode.PARAM_ERROR);
        List<ScheduleInput> normalized = new ArrayList<>(input);
        for (ScheduleInput slot : normalized) {
            if (slot == null || slot.dayOfWeek() == null || slot.dayOfWeek() < 1 || slot.dayOfWeek() > 7
                    || slot.startTime() == null || slot.endTime() == null || !slot.endTime().isAfter(slot.startTime())
                    || slot.validFrom() == null || slot.validUntil() == null || slot.validUntil().isBefore(slot.validFrom())
                    || slot.validUntil().isAfter(LocalDate.now(ZoneId.of("Asia/Shanghai")).plusYears(2)))
                throw new BizException(ErrorCode.PARAM_ERROR);
        }
        for (int first = 0; first < normalized.size(); first++) {
            ScheduleInput a = normalized.get(first);
            for (int second = first + 1; second < normalized.size(); second++) {
                ScheduleInput b = normalized.get(second);
                boolean datesOverlap = !a.validUntil().isBefore(b.validFrom()) && !b.validUntil().isBefore(a.validFrom());
                boolean timesOverlap = a.startTime().isBefore(b.endTime()) && b.startTime().isBefore(a.endTime());
                if (a.dayOfWeek().equals(b.dayOfWeek()) && datesOverlap && timesOverlap)
                    throw new BizException(ErrorCode.PARAM_ERROR, "排班时段不能重叠");
            }
        }
        return normalized;
    }

    private void validateLeave(LeaveInput input) {
        if (input == null || input.startsAt() == null || input.endsAt() == null || input.reason() == null
                || input.reason().isBlank() || input.reason().length() > 500
                || !input.startsAt().isAfter(LocalDateTime.now(ZoneId.of("Asia/Shanghai")))
                || !input.endsAt().isAfter(input.startsAt())
                || Duration.between(input.startsAt(), input.endsAt()).toDays() > 90)
            throw new BizException(ErrorCode.PARAM_ERROR);
    }

    private String normalizeSkill(String skill) {
        if (skill == null) throw new BizException(ErrorCode.PARAM_ERROR);
        String normalized = skill.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z0-9_-]{2,64}")) throw new BizException(ErrorCode.PARAM_ERROR, "技能编号仅支持字母、数字、下划线和连字符");
        return normalized;
    }

    private MaintenanceWorkerProfile lockProfile(Long workerId) {
        MaintenanceWorkerProfile profile = profiles.selectOne(new LambdaQueryWrapper<MaintenanceWorkerProfile>()
                .eq(MaintenanceWorkerProfile::getWorkerId, workerId).last("FOR UPDATE"));
        if (profile != null) return profile;
        MaintenanceWorkerProfile created = new MaintenanceWorkerProfile(); created.setId(ids.nextId()); created.setWorkerId(workerId);
        try { profiles.insert(created); }
        catch (DuplicateKeyException duplicate) { }
        profile = profiles.selectOne(new LambdaQueryWrapper<MaintenanceWorkerProfile>()
                .eq(MaintenanceWorkerProfile::getWorkerId, workerId).last("FOR UPDATE"));
        if (profile == null) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        return profile;
    }

    private void requireEligibleWorker(Long workerId) {
        Result<Void> response = users.workerEligible(workerId);
        if (response == null || response.getCode() != 200) throw new BizException(ErrorCode.FORBIDDEN);
    }

    private WorkerDetail details(Long workerId) {
        return new WorkerDetail(workerId, workerSchedules(workerId), workerSkills(workerId), workerAreas(workerId), workerLeaves(workerId));
    }

    private List<MaintenanceWorkerSchedule> workerSchedules(Long workerId) {
        return schedules.selectList(new LambdaQueryWrapper<MaintenanceWorkerSchedule>().eq(MaintenanceWorkerSchedule::getWorkerId, workerId)
                .orderByAsc(MaintenanceWorkerSchedule::getDayOfWeek).orderByAsc(MaintenanceWorkerSchedule::getStartTime));
    }

    private List<MaintenanceWorkerSkill> workerSkills(Long workerId) {
        return skills.selectList(new LambdaQueryWrapper<MaintenanceWorkerSkill>().eq(MaintenanceWorkerSkill::getWorkerId, workerId)
                .orderByAsc(MaintenanceWorkerSkill::getSkillCode));
    }

    private List<MaintenanceWorkerArea> workerAreas(Long workerId) {
        return areas.selectList(new LambdaQueryWrapper<MaintenanceWorkerArea>().eq(MaintenanceWorkerArea::getWorkerId, workerId)
                .orderByAsc(MaintenanceWorkerArea::getSpaceId));
    }

    private List<MaintenanceWorkerLeave> workerLeaves(Long workerId) {
        return leaves.selectList(new LambdaQueryWrapper<MaintenanceWorkerLeave>().eq(MaintenanceWorkerLeave::getWorkerId, workerId)
                .orderByDesc(MaintenanceWorkerLeave::getStartsAt));
    }
}
