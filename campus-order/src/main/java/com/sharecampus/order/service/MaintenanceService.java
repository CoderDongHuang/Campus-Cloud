package com.sharecampus.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.common.mq.MqSender;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.order.OrderIdGenerator;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MaintenanceService {
    private final MaintenanceSpaceMapper spaces;
    private final CampusAssetMapper assets;
    private final MaintenanceSlaPolicyMapper policies;
    private final MaintenanceRequestMapper requests;
    private final MaintenanceLogMapper logs;
    private final MaintenanceMaterialMapper materials;
    private final MaintenanceMaterialLogMapper materialLogs;
    private final MqSender mqSender;
    private final OrderIdGenerator ids;
    private final MaintenanceSchedulingService scheduling;

    public List<MaintenanceSpace> spaces(Long parentId) {
        return spaces.selectList(new LambdaQueryWrapper<MaintenanceSpace>()
                .eq(parentId != null, MaintenanceSpace::getParentId, parentId)
                .eq(MaintenanceSpace::getStatus, "ACTIVE").orderByAsc(MaintenanceSpace::getSpaceCode));
    }

    @Transactional
    public MaintenanceSpace saveSpace(MaintenanceSpace space) {
        AccessGuard.requireRole("ADMIN");
        requireText(space.getSpaceCode(), 64);
        requireText(space.getName(), 120);
        if (!List.of("SCHOOL", "CAMPUS", "BUILDING", "ROOM", "AREA").contains(space.getSpaceType())) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        if (space.getParentId() != null && spaces.selectById(space.getParentId()) == null) throw new BizException(ErrorCode.NOT_FOUND);
        if (space.getId() == null) {
            space.setId(ids.nextId());
            space.setStatus("ACTIVE");
            try { spaces.insert(space); } catch (DuplicateKeyException duplicate) { throw new BizException(ErrorCode.PARAM_ERROR); }
        } else {
            MaintenanceSpace current = spaces.selectById(space.getId());
            if (current == null) throw new BizException(ErrorCode.NOT_FOUND);
            current.setParentId(space.getParentId());
            current.setSpaceType(space.getSpaceType());
            current.setSpaceCode(space.getSpaceCode());
            current.setName(space.getName());
            current.setLocationDesc(space.getLocationDesc());
            try { spaces.updateById(current); } catch (DuplicateKeyException duplicate) { throw new BizException(ErrorCode.PARAM_ERROR); }
            space = current;
        }
        return space;
    }

    @Transactional
    public Long createInspectionAnomalyRequest(Long assetId, Long taskId, String failedItems, String note) {
        CampusAsset asset = assets.selectById(assetId);
        if (asset == null || !"ACTIVE".equals(asset.getStatus())) throw new BizException(ErrorCode.NOT_FOUND);
        String requestId = "INSP-" + taskId;
        MaintenanceRequest existing = requests.selectOne(new LambdaQueryWrapper<MaintenanceRequest>()
                .eq(MaintenanceRequest::getUserId, 0L).eq(MaintenanceRequest::getRequestId, requestId));
        if (existing != null) return existing.getId();
        MaintenanceSlaPolicy policy = slaPolicy("HIGH");
        LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai"));
        String description = "巡检计划发现异常。检查项：" + failedItems
                + (note == null || note.isBlank() ? "" : "。现场备注：" + note.trim());
        if (description.length() > 1000) description = description.substring(0, 1000);
        MaintenanceRequest request = new MaintenanceRequest();
        request.setId(ids.nextId());
        request.setRequestNo("MNT" + ids.nextId());
        request.setRequestId(requestId);
        request.setUserId(0L);
        request.setSpaceId(asset.getSpaceId());
        request.setAssetId(asset.getId());
        request.setTitle(("巡检异常：" + asset.getName()).substring(0, Math.min(120, ("巡检异常：" + asset.getName()).length())));
        request.setDescription(description);
        request.setPriority("HIGH");
        request.setPayer("SCHOOL");
        request.setFeeAmount(BigDecimal.ZERO);
        request.setPaymentStatus("NOT_REQUIRED");
        request.setStatus("OPEN");
        request.setResponseDueAt(now.plusMinutes(policy.getResponseMinutes()));
        request.setArrivalDueAt(now.plusMinutes(policy.getArrivalMinutes()));
        request.setResolutionDueAt(now.plusMinutes(policy.getResolutionMinutes()));
        request.setSlaState("ON_TRACK");
        request.setEscalationLevel(0);
        try {
            requests.insert(request);
        } catch (DuplicateKeyException duplicate) {
            MaintenanceRequest concurrent = requests.selectOne(new LambdaQueryWrapper<MaintenanceRequest>()
                    .eq(MaintenanceRequest::getUserId, 0L).eq(MaintenanceRequest::getRequestId, requestId));
            if (concurrent != null) return concurrent.getId();
            throw duplicate;
        }
        log(request, "INSPECTION_ANOMALY", null, "OPEN", "巡检异常自动生成工单，检查项=" + failedItems);
        return request.getId();
    }

    public List<CampusAsset> assets(Long spaceId) {
        return assets.selectList(new LambdaQueryWrapper<CampusAsset>()
                .eq(spaceId != null, CampusAsset::getSpaceId, spaceId)
                .eq(CampusAsset::getStatus, "ACTIVE").orderByAsc(CampusAsset::getAssetCode));
    }

    public List<MaintenanceRequest> assetHistory(Long assetId) {
        AccessGuard.requireRole("ADMIN");
        if (assets.selectById(assetId) == null) throw new BizException(ErrorCode.NOT_FOUND);
        return requests.selectList(new LambdaQueryWrapper<MaintenanceRequest>()
                .eq(MaintenanceRequest::getAssetId, assetId).orderByDesc(MaintenanceRequest::getCreateTime));
    }

    @Transactional
    public CampusAsset saveAsset(CampusAsset asset) {
        AccessGuard.requireRole("ADMIN");
        requireText(asset.getAssetCode(), 64);
        requireText(asset.getName(), 120);
        requireText(asset.getCategory(), 64);
        if (asset.getSpaceId() == null || spaces.selectById(asset.getSpaceId()) == null) throw new BizException(ErrorCode.NOT_FOUND);
        if (asset.getId() == null) {
            asset.setId(ids.nextId());
            asset.setStatus("ACTIVE");
            if (asset.getPublicFacility() == null) asset.setPublicFacility(true);
            try { assets.insert(asset); } catch (DuplicateKeyException duplicate) { throw new BizException(ErrorCode.PARAM_ERROR); }
        } else {
            CampusAsset current = assets.selectById(asset.getId());
            if (current == null) throw new BizException(ErrorCode.NOT_FOUND);
            current.setSpaceId(asset.getSpaceId());
            current.setAssetCode(asset.getAssetCode());
            current.setName(asset.getName());
            current.setCategory(asset.getCategory());
            current.setPublicFacility(asset.getPublicFacility());
            current.setWarrantyUntil(asset.getWarrantyUntil());
            try { assets.updateById(current); } catch (DuplicateKeyException duplicate) { throw new BizException(ErrorCode.PARAM_ERROR); }
            asset = current;
        }
        return asset;
    }

    public List<MaintenanceSlaPolicy> policies() {
        List<MaintenanceSlaPolicy> configured = policies.selectList(new LambdaQueryWrapper<MaintenanceSlaPolicy>()
                .orderByAsc(MaintenanceSlaPolicy::getPriority));
        for (String priority : List.of("URGENT", "HIGH", "NORMAL", "LOW")) {
            if (configured.stream().noneMatch(policy -> priority.equals(policy.getPriority()))) {
                configured.add(slaPolicy(priority));
            }
        }
        return configured;
    }

    @Transactional
    public MaintenanceSlaPolicy savePolicy(MaintenanceSlaPolicy policy) {
        AccessGuard.requireRole("ADMIN");
        if (!List.of("URGENT", "HIGH", "NORMAL", "LOW").contains(policy.getPriority())
                || !positive(policy.getResponseMinutes()) || !positive(policy.getArrivalMinutes())
                || !positive(policy.getResolutionMinutes())) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceSlaPolicy existing = policies.selectOne(new LambdaQueryWrapper<MaintenanceSlaPolicy>()
                .eq(MaintenanceSlaPolicy::getPriority, policy.getPriority()));
        if (existing == null) {
            policy.setId(ids.nextId());
            policies.insert(policy);
        } else {
            existing.setResponseMinutes(policy.getResponseMinutes());
            existing.setArrivalMinutes(policy.getArrivalMinutes());
            existing.setResolutionMinutes(policy.getResolutionMinutes());
            policies.updateById(existing);
            policy = existing;
        }
        return policy;
    }

    @Transactional
    public MaintenanceRequest create(String requestId, Long spaceId, Long assetId, String title,
                                     String description, String priority) {
        AccessGuard.requireRole("STUDENT");
        requireText(requestId, 64);
        if (!requestId.matches("[a-zA-Z0-9-]{16,64}")) throw new BizException(ErrorCode.PARAM_ERROR);
        requireText(title, 120);
        requireText(description, 1000);
        if (!List.of("URGENT", "HIGH", "NORMAL", "LOW").contains(priority)) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceRequest duplicate = requests.selectOne(new LambdaQueryWrapper<MaintenanceRequest>()
                .eq(MaintenanceRequest::getUserId, AccessGuard.userId()).eq(MaintenanceRequest::getRequestId, requestId));
        if (duplicate != null) {
            if (!Objects.equals(duplicate.getSpaceId(), spaceId) || !Objects.equals(duplicate.getAssetId(), assetId)
                    || !Objects.equals(duplicate.getTitle(), title) || !Objects.equals(duplicate.getDescription(), description)
                    || !Objects.equals(duplicate.getPriority(), priority)) throw new BizException(ErrorCode.PARAM_ERROR);
            return duplicate;
        }
        MaintenanceSpace space = spaces.selectById(spaceId);
        if (space == null || !"ACTIVE".equals(space.getStatus())) throw new BizException(ErrorCode.NOT_FOUND);
        CampusAsset asset = null;
        if (assetId != null) {
            asset = assets.selectById(assetId);
            if (asset == null || !"ACTIVE".equals(asset.getStatus()) || !Objects.equals(asset.getSpaceId(), spaceId)) {
                throw new BizException(ErrorCode.PARAM_ERROR);
            }
        }
        MaintenanceSlaPolicy policy = slaPolicy(priority);
        LocalDateTime now = LocalDateTime.now();
        MaintenanceRequest request = new MaintenanceRequest();
        request.setId(ids.nextId());
        request.setRequestNo("MNT" + ids.nextId());
        request.setRequestId(requestId);
        request.setUserId(AccessGuard.userId());
        request.setSpaceId(spaceId);
        request.setAssetId(assetId);
        request.setTitle(title);
        request.setDescription(description);
        request.setPriority(priority);
        boolean schoolPays = asset != null && (Boolean.TRUE.equals(asset.getPublicFacility())
                || (asset.getWarrantyUntil() != null && !asset.getWarrantyUntil().isBefore(LocalDate.now())));
        request.setPayer(schoolPays ? "SCHOOL" : "STUDENT");
        request.setFeeAmount(BigDecimal.ZERO);
        request.setPaymentStatus(schoolPays ? "NOT_REQUIRED" : "NOT_QUOTED");
        request.setStatus(schoolPays ? "OPEN" : "PENDING_QUOTE");
        request.setResponseDueAt(now.plusMinutes(policy.getResponseMinutes()));
        request.setArrivalDueAt(now.plusMinutes(policy.getArrivalMinutes()));
        request.setResolutionDueAt(now.plusMinutes(policy.getResolutionMinutes()));
        request.setSlaState("ON_TRACK");
        request.setEscalationLevel(0);
        try { requests.insert(request); } catch (DuplicateKeyException duplicateKey) {
            MaintenanceRequest existing = requests.selectOne(new LambdaQueryWrapper<MaintenanceRequest>()
                    .eq(MaintenanceRequest::getUserId, AccessGuard.userId()).eq(MaintenanceRequest::getRequestId, requestId));
            if (existing != null && Objects.equals(existing.getSpaceId(), spaceId) && Objects.equals(existing.getAssetId(), assetId)
                    && Objects.equals(existing.getTitle(), title) && Objects.equals(existing.getDescription(), description)
                    && Objects.equals(existing.getPriority(), priority)) return existing;
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        log(request, "CREATE", null, request.getStatus(), "费用承担方=" + request.getPayer());
        return request;
    }

    @Transactional
    public MaintenanceRequest createWithContact(String requestId, Long spaceId, Long assetId, String title,
            String description, String priority, String contactName, String contactPhone) {
        requireText(contactName, 50);
        if (contactPhone == null || !contactPhone.matches("1[3-9]\\d{9}")) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceRequest request = create(requestId, spaceId, assetId, title, description, priority);
        if (request.getContactName() != null && (!request.getContactName().equals(contactName)
                || !Objects.equals(request.getContactPhone(), contactPhone))) throw new BizException(ErrorCode.PARAM_ERROR);
        requests.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<MaintenanceRequest>()
                .eq(MaintenanceRequest::getId, request.getId()).set(MaintenanceRequest::getContactName, contactName)
                .set(MaintenanceRequest::getContactPhone, contactPhone));
        request.setContactName(contactName);
        request.setContactPhone(contactPhone);
        return request;
    }

    public List<MaintenanceRequest> list(String status, int page) {
        if (page < 1 || page > 10000) throw new BizException(ErrorCode.PARAM_ERROR);
        var query = new LambdaQueryWrapper<MaintenanceRequest>().eq(status != null && !status.isBlank(), MaintenanceRequest::getStatus, status);
        switch (UserContext.get() == null ? "" : UserContext.get().getUserType()) {
            case "ADMIN" -> AccessGuard.userId();
            case "WORKER" -> query.eq(MaintenanceRequest::getWorkerId, AccessGuard.userId());
            default -> query.eq(MaintenanceRequest::getUserId, AccessGuard.userId());
        }
        return requests.selectPage(new Page<>(page, 20), query.orderByDesc(MaintenanceRequest::getId)).getRecords();
    }

    public Map<String, Object> detail(Long id) {
        MaintenanceRequest request = requireRequest(id);
        requireParticipant(request);
        return Map.of("request", request, "logs", logs.selectList(new LambdaQueryWrapper<MaintenanceLog>()
                .eq(MaintenanceLog::getRequestId, id).orderByAsc(MaintenanceLog::getId)),
                "materials", materialLogs.selectList(new LambdaQueryWrapper<MaintenanceMaterialLog>()
                        .eq(MaintenanceMaterialLog::getRequestId, id)
                        .orderByAsc(MaintenanceMaterialLog::getId)));
    }

    public List<MaintenanceMaterial> materials() {
        String role = UserContext.get() == null ? "" : UserContext.get().getUserType();
        if (!"ADMIN".equals(role) && !"WORKER".equals(role)) throw new BizException(ErrorCode.FORBIDDEN);
        return materials.selectList(new LambdaQueryWrapper<MaintenanceMaterial>()
                .eq(MaintenanceMaterial::getStatus, "ACTIVE")
                .orderByAsc(MaintenanceMaterial::getMaterialCode));
    }

    public List<MaintenanceMaterialLog> materialHistory(Long materialId, int page) {
        AccessGuard.requireRole("ADMIN");
        if (page < 1 || page > 10000) throw new BizException(ErrorCode.PARAM_ERROR);
        if (materials.selectById(materialId) == null) throw new BizException(ErrorCode.NOT_FOUND);
        return materialLogs.selectPage(new Page<>(page, 20), new LambdaQueryWrapper<MaintenanceMaterialLog>()
                .eq(MaintenanceMaterialLog::getMaterialId, materialId)
                .orderByDesc(MaintenanceMaterialLog::getId)).getRecords();
    }

    public record MaterialCost(Long materialId, Integer stockQuantity,
                               BigDecimal averageUnitCost, BigDecimal stockValue) {}

    public MaterialCost materialCost(Long materialId) {
        AccessGuard.requireRole("ADMIN");
        MaintenanceMaterial material = materials.selectById(materialId);
        if (material == null) throw new BizException(ErrorCode.NOT_FOUND);
        BigDecimal unitCost = normalizedCost(material.getAverageUnitCost());
        BigDecimal stockValue = unitCost.multiply(BigDecimal.valueOf(material.getStockQuantity())).setScale(2);
        return new MaterialCost(material.getId(), material.getStockQuantity(), unitCost, stockValue);
    }

    @Transactional
    public MaintenanceMaterial createMaterial(String materialCode, String name, String unit) {
        AccessGuard.requireRole("ADMIN");
        requireText(materialCode, 64);
        requireText(name, 120);
        requireText(unit, 20);
        MaintenanceMaterial material = new MaintenanceMaterial();
        material.setId(ids.nextId());
        material.setMaterialCode(materialCode.trim());
        material.setName(name.trim());
        material.setUnit(unit.trim());
        material.setStockQuantity(0);
        material.setAverageUnitCost(BigDecimal.ZERO.setScale(4));
        material.setStatus("ACTIVE");
        try {
            materials.insert(material);
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        return material;
    }

    @Transactional
    public MaintenanceMaterial restockMaterial(Long materialId, String operationId, Integer quantity, String note) {
        return restockMaterial(materialId, operationId, quantity, note, null);
    }

    @Transactional
    public MaintenanceMaterial restockMaterial(Long materialId, String operationId, Integer quantity, String note,
                                               BigDecimal incomingUnitCost) {
        AccessGuard.requireRole("ADMIN");
        validateMaterialOperation(operationId, quantity, note);
        validateUnitCost(incomingUnitCost);
        MaintenanceMaterial material = lockMaterial(materialId);
        MaintenanceMaterialLog existing = findMaterialOperation(operationId);
        if (existing != null) {
            requireSameOperation(existing, materialId, null, "STOCK_IN", quantity, note);
            if (incomingUnitCost != null && normalizedCost(existing.getUnitCost()).compareTo(incomingUnitCost.setScale(4)) != 0)
                throw new BizException(ErrorCode.PARAM_ERROR);
            return material;
        }

        BigDecimal unitCost = incomingUnitCost == null
                ? normalizedCost(material.getAverageUnitCost()) : incomingUnitCost.setScale(4);
        if (material.getStockQuantity() > Integer.MAX_VALUE - quantity) throw new BizException(ErrorCode.PARAM_ERROR);
        int oldQuantity = material.getStockQuantity();
        int newQuantity = oldQuantity + quantity;
        BigDecimal weightedCost = oldQuantity == 0
                ? unitCost
                : normalizedCost(material.getAverageUnitCost()).multiply(BigDecimal.valueOf(oldQuantity))
                    .add(unitCost.multiply(BigDecimal.valueOf(quantity)))
                    .divide(BigDecimal.valueOf(newQuantity), 4, java.math.RoundingMode.HALF_UP);
        saveMaterialLog(operationId, materialId, null, "STOCK_IN", quantity, note, unitCost);
        material.setStockQuantity(newQuantity);
        material.setAverageUnitCost(weightedCost);
        materials.updateById(material);
        return material;
    }

    @Transactional
    public MaintenanceMaterial consumeMaterial(Long requestId, String operationId, Long materialId,
                                               Integer quantity, String note) {
        AccessGuard.requireRole("WORKER");
        validateMaterialOperation(operationId, quantity, note);
        MaintenanceRequest request = lockRequest(requestId);
        requireWorker(request);
        MaintenanceMaterial material = lockMaterial(materialId);
        MaintenanceMaterialLog existing = findMaterialOperation(operationId);
        if (existing != null) {
            requireSameOperation(existing, materialId, requestId, "CONSUME", quantity, note);
            return material;
        }
        requireStatus(request, "IN_PROGRESS");
        if (!"ACTIVE".equals(material.getStatus()) || material.getStockQuantity() < quantity)
            throw new BizException(ErrorCode.MATERIAL_STOCK_NOT_ENOUGH);

        BigDecimal unitCost = normalizedCost(material.getAverageUnitCost());
        saveMaterialLog(operationId, materialId, requestId, "CONSUME", quantity, note, unitCost);
        material.setStockQuantity(material.getStockQuantity() - quantity);
        materials.updateById(material);
        log(request, "MATERIAL_CONSUME", request.getStatus(), request.getStatus(),
                "领用材料 " + material.getMaterialCode() + "，数量=" + quantity + " " + material.getUnit());
        return material;
    }

    @Transactional
    public MaintenanceMaterial returnMaterial(Long requestId, String operationId, Long materialId,
                                              Integer quantity, String note) {
        AccessGuard.requireRole("WORKER");
        validateMaterialOperation(operationId, quantity, note);
        MaintenanceRequest request = lockRequest(requestId);
        requireWorker(request);
        MaintenanceMaterial material = lockMaterial(materialId);
        MaintenanceMaterialLog existing = findMaterialOperation(operationId);
        if (existing != null) {
            requireSameOperation(existing, materialId, requestId, "RETURN", quantity, note);
            return material;
        }
        requireStatus(request, "IN_PROGRESS", "WAIT_CONFIRM");
        // 锁定读取确保 MySQL 可重复读事务取得等待行锁后最新的领退料余额。
        List<MaintenanceMaterialLog> history = materialLogs.selectList(new LambdaQueryWrapper<MaintenanceMaterialLog>()
                .eq(MaintenanceMaterialLog::getRequestId, requestId)
                .eq(MaintenanceMaterialLog::getMaterialId, materialId).last("FOR UPDATE"));
        long remaining = history.stream().mapToLong(entry -> switch (entry.getAction()) {
            case "CONSUME" -> entry.getQuantity().longValue();
            case "RETURN" -> -entry.getQuantity().longValue();
            default -> 0L;
        }).sum();
        if (quantity > remaining)
            throw new BizException(ErrorCode.PARAM_ERROR, "退回数量不能超过该工单材料的剩余领用量");
        if (material.getStockQuantity() > Integer.MAX_VALUE - quantity)
            throw new BizException(ErrorCode.PARAM_ERROR, "退回后材料库存超出上限");

        BigDecimal remainingCost = history.stream().map(entry -> {
            BigDecimal loggedUnitCost = normalizedCost(entry.getUnitCost());
            BigDecimal loggedValue = loggedUnitCost.multiply(BigDecimal.valueOf(entry.getQuantity()));
            return "RETURN".equals(entry.getAction()) ? loggedValue.negate() :
                    "CONSUME".equals(entry.getAction()) ? loggedValue : BigDecimal.ZERO;
        }).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal unitCost = remainingCost.divide(BigDecimal.valueOf(remaining), 4, java.math.RoundingMode.HALF_UP);
        saveMaterialLog(operationId, materialId, requestId, "RETURN", quantity, note, unitCost);
        int oldQuantity = material.getStockQuantity();
        int newQuantity = oldQuantity + quantity;
        BigDecimal weightedCost = oldQuantity == 0
                ? unitCost
                : normalizedCost(material.getAverageUnitCost()).multiply(BigDecimal.valueOf(oldQuantity))
                    .add(unitCost.multiply(BigDecimal.valueOf(quantity)))
                    .divide(BigDecimal.valueOf(newQuantity), 4, java.math.RoundingMode.HALF_UP);
        material.setStockQuantity(newQuantity);
        material.setAverageUnitCost(weightedCost);
        materials.updateById(material);
        log(request, "MATERIAL_RETURN", request.getStatus(), request.getStatus(),
                "退回材料 " + material.getMaterialCode() + "，数量=" + quantity + " " + material.getUnit());
        return material;
    }

    @Transactional
    public void quote(Long id, BigDecimal amount) {
        AccessGuard.requireRole("ADMIN");
        if (amount == null || amount.signum() < 0 || amount.compareTo(new BigDecimal("999999.99")) > 0) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceRequest request = lockRequest(id);
        requireStatus(request, "PENDING_QUOTE");
        request.setFeeAmount(amount);
        request.setPaymentStatus(amount.signum() == 0 ? "NOT_REQUIRED" : "SIMULATED_PENDING");
        request.setStatus(amount.signum() == 0 ? "OPEN" : "PENDING_PAYMENT");
        requests.updateById(request);
        log(request, "QUOTE", "PENDING_QUOTE", request.getStatus(), "报价=" + amount + "，当前为模拟收款");
    }

    @Transactional
    public void simulatePayment(Long id) {
        AccessGuard.requireRole("STUDENT");
        MaintenanceRequest request = lockRequest(id);
        requireOwner(request);
        requireStatus(request, "PENDING_PAYMENT");
        if (!"SIMULATED_PENDING".equals(request.getPaymentStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        // 资质齐备后在此接入 PaymentChannel，当前明确记录为模拟支付。
        request.setPaymentStatus("SIMULATED_PAID");
        request.setStatus("OPEN");
        requests.updateById(request);
        log(request, "SIMULATE_PAYMENT", "PENDING_PAYMENT", "OPEN", "模拟支付成功，未调用真实支付渠道");
    }

    @Transactional
    public void assign(Long id, Long workerId) {
        AccessGuard.requireRole("ADMIN");
        throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW, "请提供派单时段并使用师傅排班调度");
    }

    @Transactional
    public void assignScheduled(Long id, Long workerId, LocalDateTime startsAt, Integer durationMinutes, String requiredSkill) {
        AccessGuard.requireRole("ADMIN");
        if (workerId == null || startsAt == null || durationMinutes == null || durationMinutes < 15 || durationMinutes > 1440)
            throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceRequest request = lockRequest(id);
        requireStatus(request, "OPEN", "REWORK");
        LocalDateTime endsAt = startsAt.plusMinutes(durationMinutes);
        scheduling.validateAssignment(workerId, id, request.getSpaceId(), requiredSkill, startsAt, endsAt);
        String old = request.getStatus();
        request.setWorkerId(workerId);
        request.setScheduledStartAt(startsAt);
        request.setScheduledEndAt(endsAt);
        request.setRequiredSkill(requiredSkill == null || requiredSkill.isBlank() ? null : requiredSkill.trim().toUpperCase(java.util.Locale.ROOT));
        request.setStatus("ASSIGNED");
        requests.updateById(request);
        log(request, "ASSIGN", old, "ASSIGNED", "派单给师傅 " + workerId + "，预约=" + startsAt + " 至 " + endsAt
                + (request.getRequiredSkill() == null ? "" : "，技能=" + request.getRequiredSkill()));
    }

    @Transactional
    public void accept(Long id) {
        AccessGuard.requireRole("WORKER");
        MaintenanceRequest request = lockRequest(id);
        requireWorker(request);
        requireStatus(request, "ASSIGNED");
        request.setRespondedAt(LocalDateTime.now());
        request.setStatus("ACCEPTED");
        requests.updateById(request);
        log(request, "ACCEPT", "ASSIGNED", "ACCEPTED", "师傅已响应");
    }

    @Transactional
    public void checkin(Long id, String note, String photo) {
        AccessGuard.requireRole("WORKER");
        requireText(note, 500);
        requireText(photo, 500);
        MaintenanceRequest request = lockRequest(id);
        requireWorker(request);
        requireStatus(request, "ACCEPTED");
        request.setCheckinNote(note);
        request.setCheckinPhoto(photo);
        request.setArrivedAt(LocalDateTime.now());
        request.setStatus("IN_PROGRESS");
        requests.updateById(request);
        log(request, "CHECK_IN", "ACCEPTED", "IN_PROGRESS", "到场签到，照片=" + photo);
    }

    @Transactional
    public void complete(Long id, String result, String beforePhotos, String afterPhotos, Integer laborMinutes) {
        AccessGuard.requireRole("WORKER");
        requireText(result, 1000);
        requireText(beforePhotos, 2000);
        requireText(afterPhotos, 2000);
        if (laborMinutes == null || laborMinutes < 0 || laborMinutes > 100000) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceRequest request = lockRequest(id);
        requireWorker(request);
        requireStatus(request, "IN_PROGRESS");
        request.setResultText(result);
        request.setBeforePhotos(beforePhotos);
        request.setAfterPhotos(afterPhotos);
        request.setLaborMinutes(laborMinutes);
        request.setResolvedAt(LocalDateTime.now());
        request.setStatus("WAIT_CONFIRM");
        requests.updateById(request);
        log(request, "COMPLETE", "IN_PROGRESS", "WAIT_CONFIRM", "完工提交，工时=" + laborMinutes + " 分钟");
    }

    @Transactional
    public void confirm(Long id, boolean accepted, String remark) {
        AccessGuard.requireRole("STUDENT");
        MaintenanceRequest request = lockRequest(id);
        requireOwner(request);
        requireStatus(request, "WAIT_CONFIRM");
        if (remark != null && remark.length() > 500) throw new BizException(ErrorCode.PARAM_ERROR);
        String next = accepted ? "COMPLETED" : "REWORK";
        request.setStatus(next);
        requests.updateById(request);
        log(request, accepted ? "CONFIRM" : "REWORK", "WAIT_CONFIRM", next, remark == null ? (accepted ? "学生验收通过" : "学生要求返修") : remark);
    }

    @Transactional
    public void confirmInspectionAnomaly(Long id, String remark) {
        AccessGuard.requireRole("ADMIN");
        MaintenanceRequest request = lockRequest(id);
        if (!Objects.equals(request.getUserId(), 0L) || request.getRequestId() == null
                || !request.getRequestId().startsWith("INSP-")) throw new BizException(ErrorCode.FORBIDDEN);
        requireStatus(request, "WAIT_CONFIRM");
        if (remark != null && remark.length() > 500) throw new BizException(ErrorCode.PARAM_ERROR);
        request.setStatus("COMPLETED");
        requests.updateById(request);
        log(request, "ADMIN_CONFIRM", "WAIT_CONFIRM", "COMPLETED", remark == null ? "管理员确认巡检异常工单" : remark);
    }

    @Transactional
    public int escalate() {
        AccessGuard.requireRole("ADMIN");
        return refreshSlaForCurrentTenant();
    }

    @Transactional
    public boolean escalateScheduled(Long requestId) {
        MaintenanceRequest request = requireRequest(requestId);
        return refreshSla(request);
    }

    private int refreshSlaForCurrentTenant() {
        List<MaintenanceRequest> pending = requests.selectList(new LambdaQueryWrapper<MaintenanceRequest>()
                .notIn(MaintenanceRequest::getStatus, "COMPLETED", "CANCELED", "PENDING_QUOTE", "PENDING_PAYMENT"));
        int changed = 0;
        for (MaintenanceRequest request : pending) if (refreshSla(request)) changed++;
        return changed;
    }

    private boolean refreshSla(MaintenanceRequest request) {
        request = lockRequest(request.getId());
        if (List.of("COMPLETED", "CANCELED", "PENDING_QUOTE", "PENDING_PAYMENT").contains(request.getStatus())) return false;
        LocalDateTime now = LocalDateTime.now();
        int level = 0;
        if (request.getRespondedAt() == null && now.isAfter(request.getResponseDueAt())) level = 1;
        if (request.getArrivedAt() == null && now.isAfter(request.getArrivalDueAt())) level = Math.max(level, 2);
        if (request.getResolvedAt() == null && now.isAfter(request.getResolutionDueAt())) level = Math.max(level, 3);
        int previous = request.getEscalationLevel() == null ? 0 : request.getEscalationLevel();
        if (level <= previous) return false;
        String old = request.getStatus();
        request.setEscalationLevel(level);
        request.setSlaState("BREACHED");
        requests.updateById(request);
        log(request, "SLA_ESCALATE", old, old, "SLA 超时升级到第 " + level + " 级");
        mqSender.send(MqConstants.NOTIFY_EXCHANGE, "notify.inbox",
                MqMessage.of("maintenance.sla", request.getRequestNo() + ":" + request.getUserId()));
        return true;
    }

    private MaintenanceSlaPolicy slaPolicy(String priority) {
        MaintenanceSlaPolicy policy = policies.selectOne(new LambdaQueryWrapper<MaintenanceSlaPolicy>()
                .eq(MaintenanceSlaPolicy::getPriority, priority));
        if (policy != null) return policy;
        return switch (priority) {
            case "URGENT" -> defaults(priority, 5, 15, 120);
            case "HIGH" -> defaults(priority, 15, 30, 240);
            case "LOW" -> defaults(priority, 240, 480, 4320);
            default -> defaults(priority, 60, 180, 1440);
        };
    }

    private MaintenanceSlaPolicy defaults(String priority, int response, int arrival, int resolution) {
        MaintenanceSlaPolicy policy = new MaintenanceSlaPolicy();
        policy.setPriority(priority);
        policy.setResponseMinutes(response);
        policy.setArrivalMinutes(arrival);
        policy.setResolutionMinutes(resolution);
        return policy;
    }

    private MaintenanceRequest lockRequest(Long id) {
        MaintenanceRequest request = requests.selectOne(new LambdaQueryWrapper<MaintenanceRequest>()
                .eq(MaintenanceRequest::getId, id).last("FOR UPDATE"));
        if (request == null) throw new BizException(ErrorCode.NOT_FOUND);
        return request;
    }

    private MaintenanceMaterial lockMaterial(Long id) {
        MaintenanceMaterial material = materials.selectOne(new LambdaQueryWrapper<MaintenanceMaterial>()
                .eq(MaintenanceMaterial::getId, id).last("FOR UPDATE"));
        if (material == null) throw new BizException(ErrorCode.NOT_FOUND);
        return material;
    }

    private MaintenanceMaterialLog findMaterialOperation(String operationId) {
        return materialLogs.selectOne(new LambdaQueryWrapper<MaintenanceMaterialLog>()
                .eq(MaintenanceMaterialLog::getOperationId, operationId));
    }

    private void requireSameOperation(MaintenanceMaterialLog existing, Long materialId, Long requestId,
                                      String action, Integer quantity, String note) {
        if (!Objects.equals(existing.getMaterialId(), materialId)
                || !Objects.equals(existing.getRequestId(), requestId)
                || !Objects.equals(existing.getAction(), action)
                || !Objects.equals(existing.getQuantity(), quantity)
                || !Objects.equals(existing.getActorId(), AccessGuard.userId())
                || !Objects.equals(existing.getNote(), note)) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
    }

    private void validateMaterialOperation(String operationId, Integer quantity, String note) {
        requireText(operationId, 64);
        if (!operationId.matches("[a-zA-Z0-9-]{16,64}") || quantity == null || quantity < 1 || quantity > 10000
                || note != null && note.length() > 500) throw new BizException(ErrorCode.PARAM_ERROR);
    }

    private void saveMaterialLog(String operationId, Long materialId, Long requestId, String action,
                                 Integer quantity, String note, BigDecimal unitCost) {
        MaintenanceMaterialLog entry = new MaintenanceMaterialLog();
        entry.setId(ids.nextId());
        entry.setOperationId(operationId);
        entry.setMaterialId(materialId);
        entry.setRequestId(requestId);
        entry.setActorId(AccessGuard.userId());
        entry.setAction(action);
        entry.setQuantity(quantity);
        entry.setUnitCost(unitCost);
        entry.setTotalCost(unitCost.multiply(BigDecimal.valueOf(quantity)).setScale(2));
        entry.setNote(note);
        materialLogs.insert(entry);
    }

    private void validateUnitCost(BigDecimal unitCost) {
        if (unitCost != null && (unitCost.signum() < 0 || unitCost.compareTo(new BigDecimal("999999.9999")) > 0
                || unitCost.stripTrailingZeros().scale() > 4)) throw new BizException(ErrorCode.PARAM_ERROR);
    }

    private BigDecimal normalizedCost(BigDecimal unitCost) {
        return unitCost == null ? BigDecimal.ZERO.setScale(4) : unitCost.setScale(4, java.math.RoundingMode.HALF_UP);
    }

    private MaintenanceRequest requireRequest(Long id) {
        MaintenanceRequest request = requests.selectById(id);
        if (request == null) throw new BizException(ErrorCode.NOT_FOUND);
        return request;
    }

    private void requireParticipant(MaintenanceRequest request) {
        String role = UserContext.get() == null ? "" : UserContext.get().getUserType();
        if (!"ADMIN".equals(role) && !Objects.equals(request.getUserId(), AccessGuard.userId())
                && !Objects.equals(request.getWorkerId(), AccessGuard.userId())) throw new BizException(ErrorCode.FORBIDDEN);
    }
    private void requireOwner(MaintenanceRequest request) {
        if (!Objects.equals(request.getUserId(), AccessGuard.userId())) throw new BizException(ErrorCode.FORBIDDEN);
    }
    private void requireWorker(MaintenanceRequest request) {
        if (!Objects.equals(request.getWorkerId(), AccessGuard.userId())) throw new BizException(ErrorCode.FORBIDDEN);
    }
    private void requireStatus(MaintenanceRequest request, String... allowed) {
        if (!List.of(allowed).contains(request.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
    }
    private void requireText(String value, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) throw new BizException(ErrorCode.PARAM_ERROR);
    }
    private boolean positive(Integer value) { return value != null && value > 0; }

    private void log(MaintenanceRequest request, String action, String from, String to, String detail) {
        MaintenanceLog entry = new MaintenanceLog();
        entry.setId(ids.nextId());
        entry.setRequestId(request.getId());
        entry.setActorId(UserContext.currentUserId() == null ? 0L : AccessGuard.userId());
        entry.setAction(action);
        entry.setFromStatus(from);
        entry.setToStatus(to);
        entry.setDetail(detail);
        logs.insert(entry);
        if (request.getUserId() != null && request.getUserId() > 0) {
            mqSender.send(com.sharecampus.common.mq.MqConstants.IM_EXCHANGE, com.sharecampus.common.mq.MqConstants.IM_SYSTEM_KEY,
                    com.sharecampus.common.mq.MqMessage.of("maintenance.progress", "maintenance-" + request.getId()
                            + ":" + request.getUserId() + ":报修进度:" + request.getTitle() + " · " + detail));
        }
    }
}
