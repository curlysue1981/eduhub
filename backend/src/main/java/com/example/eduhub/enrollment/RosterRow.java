package com.example.eduhub.enrollment;

import java.time.LocalDateTime;

/** 회차 명단 저장소 프로젝션 (FR-08). 사원 정보는 enrollment가 모르므로 사원 ID만 가진다 (D-58). */
public record RosterRow(
    Long enrollmentId, Long employeeId, EnrollmentStatus status, LocalDateTime appliedAt) {}
