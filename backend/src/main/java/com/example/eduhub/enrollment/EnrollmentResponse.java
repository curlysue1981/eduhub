package com.example.eduhub.enrollment;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 수강 신청 결과 (FR-04, FR-05). */
public record EnrollmentResponse(
    Long id,
    Long sessionId,
    Long employeeId,
    EnrollmentStatus status,
    LocalDateTime appliedAt,
    @Schema(nullable = true, description = "대기 순번(1부터). 대기가 아니면 null (D-34)")
        Integer waitingNumber) {

  /** 대기 순번 없이 만든다. */
  public static EnrollmentResponse from(Enrollment enrollment) {
    return new EnrollmentResponse(
        enrollment.getId(),
        enrollment.getSessionId(),
        enrollment.getEmployeeId(),
        enrollment.getStatus(),
        enrollment.getAppliedAt(),
        null);
  }

  /** 대기이면 {@code waitingAhead + 1}을 순번으로 붙인다 (D-34). 대기가 아니면 순번은 null. */
  public static EnrollmentResponse from(Enrollment enrollment, long waitingAhead) {
    Integer number =
        enrollment.getStatus() == EnrollmentStatus.WAITING ? (int) waitingAhead + 1 : null;
    return new EnrollmentResponse(
        enrollment.getId(),
        enrollment.getSessionId(),
        enrollment.getEmployeeId(),
        enrollment.getStatus(),
        enrollment.getAppliedAt(),
        number);
  }
}
