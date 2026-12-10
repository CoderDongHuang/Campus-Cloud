package com.sharecampus.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.security.IntegrationSignature;
import com.sharecampus.user.dto.SchoolRosterRecord;
import com.sharecampus.user.entity.SchoolPersonProfile;
import com.sharecampus.user.mapper.SchoolPersonProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import java.util.HashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SchoolRosterSyncService {
    private final SchoolPersonProfileMapper profiles;
    private final ObjectMapper json;
    @Value("${campus.integration.roster.hmac-secret:}") private String secret;

    @Transactional
    public int sync(String timestamp, String nonce, String signature, String body) {
        AccessGuard.requireRole("ADMIN");
        long tenantId = AccessGuard.tenantId();
        IntegrationSignature.verify(secret, "roster:" + tenantId, timestamp, nonce, body, signature);
        List<SchoolRosterRecord> records;
        try {
            records = json.readValue(body, new TypeReference<List<SchoolRosterRecord>>() {});
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("同步数据必须为JSON数组", e);
        }
        if (records == null || records.isEmpty() || records.size() > 5000) throw new IllegalArgumentException("同步记录需要1到5000条");
        profiles.ensureGuard(tenantId);
        profiles.lockGuard(tenantId);
        String hash = cn.hutool.crypto.digest.DigestUtil.sha256Hex(body);
        String existingHash = profiles.batchHash(nonce);
        if (existingHash != null) {
            if (!existingHash.equals(hash)) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "同一批次编号的数据已变化");
            return records.size();
        }
        HashSet<Long> users = new HashSet<>();
        HashSet<String> subjects = new HashSet<>();
        for (SchoolRosterRecord record : records) {
            validate(record);
            if (!users.add(record.userId()) || !subjects.add(record.externalSubject())) throw new IllegalArgumentException("批次包含重复身份");
            upsert(record);
        }
        profiles.saveBatch(tenantId, nonce, hash, records.size());
        return records.size();
    }

    private void upsert(SchoolRosterRecord record) {
        if (profiles.accountExists(record.userId()) != 1) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "本校账号不存在");
        SchoolPersonProfile profile = profiles.selectOne(new LambdaQueryWrapper<SchoolPersonProfile>()
                .eq(SchoolPersonProfile::getUserId, record.userId()));
        String hash;
        try { hash = cn.hutool.crypto.digest.DigestUtil.sha256Hex(json.writeValueAsString(record)); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalArgumentException(e); }
        if (profile != null) {
            if (!profile.getExternalSubject().equals(record.externalSubject())) throw new IllegalArgumentException("外部身份绑定不可被同步覆盖");
            if (record.sourceVersion() < profile.getSourceVersion()) return;
            if (record.sourceVersion().equals(profile.getSourceVersion())) {
                if (!hash.equals(profile.getSourceHash())) throw new IllegalArgumentException("相同版本数据不一致");
                return;
            }
        }
        boolean create = profile == null;
        if (create) {
            profile = new SchoolPersonProfile();
            profile.setUserId(record.userId());
            profile.setTenantId(AccessGuard.tenantId());
            profile.setExternalSubject(record.externalSubject());
            profile.setIsDeleted(0);
        }
        profile.setPersonNo(record.personNo());
        profile.setRealName(record.realName());
        profile.setPersonType(record.personType());
        profile.setAcademicStatus(record.academicStatus());
        profile.setCampusName(record.campusName());
        profile.setBuildingName(record.buildingName());
        profile.setRoomNumber(record.roomNumber());
        profile.setSourceVersion(record.sourceVersion());
        profile.setSourceHash(hash);
        if (create) profiles.insert(profile);
        else profiles.updateSnapshot(profile);
    }

    public SchoolPersonProfile mine() {
        return profiles.selectOne(new LambdaQueryWrapper<SchoolPersonProfile>().eq(SchoolPersonProfile::getUserId, AccessGuard.userId()));
    }

    public List<SchoolPersonProfile> list(int page, int size) {
        AccessGuard.requireRole("ADMIN");
        if (page < 1 || size < 1 || size > 100) throw new IllegalArgumentException("分页参数无效");
        return profiles.selectList(new LambdaQueryWrapper<SchoolPersonProfile>().orderByAsc(SchoolPersonProfile::getId)
                .last("LIMIT " + ((long) (page - 1) * size) + "," + size));
    }

    private void validate(SchoolRosterRecord record) {
        if (record == null || record.userId() == null || record.userId() <= 0
                || !required(record.externalSubject(), 128) || !required(record.personNo(), 50) || !required(record.realName(), 100)
                || record.personType() == null || !List.of("STUDENT", "STAFF").contains(record.personType())
                || record.academicStatus() == null || !List.of("ACTIVE", "INACTIVE").contains(record.academicStatus())
                || record.sourceVersion() == null || record.sourceVersion() < 1
                || tooLong(record.campusName(), 100) || tooLong(record.buildingName(), 100) || tooLong(record.roomNumber(), 50)) {
            throw new IllegalArgumentException("师生宿舍同步字段无效");
        }
    }

    private boolean required(String value, int maximum) { return StringUtils.hasText(value) && value.length() <= maximum; }
    private boolean tooLong(String value, int maximum) { return value != null && value.length() > maximum; }
}
