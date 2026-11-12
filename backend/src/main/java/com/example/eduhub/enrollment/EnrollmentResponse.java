package com.example.eduhub.enrollment;

import java.time.LocalDateTime;

/** 수강 신청 결과 (FR-04). */
public record EnrollmentResponse(
    Long id, Long sessionId, Long employeeId, EnrollmentStatus status, LocalDateTime appliedAt) {

  public static EnrollmentResponse from(Enrollment enrollment) {
    return new EnrollmentResponse(
        enrollment.getId(),
        enrollment.getSessionId(),
        enrollment.getEmployeeId(),
        enrollment.getStatus(),
        enrollment.getAppliedAt());
  }
}
