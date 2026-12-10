package com.sharecampus.user.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("school_person_profile")
public class SchoolPersonProfile extends BaseEntity {
    private Long userId;
    private String externalSubject;
    private String personNo;
    private String realName;
    private String personType;
    private String academicStatus;
    private String campusName;
    private String buildingName;
    private String roomNumber;
    private Long sourceVersion;
    private String sourceHash;
}
