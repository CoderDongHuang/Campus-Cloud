package com.sharecampus.user.dto;

public record SchoolRosterRecord(
        Long userId,
        String externalSubject,
        String personNo,
        String realName,
        String personType,
        String academicStatus,
        String campusName,
        String buildingName,
        String roomNumber,
        Long sourceVersion) {
}
