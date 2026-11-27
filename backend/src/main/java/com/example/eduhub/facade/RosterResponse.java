package com.example.eduhub.facade;

import com.example.eduhub.course.SessionStatus;
import com.example.eduhub.enrollment.EnrollmentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 회차 명단 응답 (FR-08). */
@Schema(description = "회차 명단: 확정·수료자와 대기자")
public record RosterResponse(
    Long sessionId,
    Long courseId,
    String courseTitle,
    LocalDate startDate,
    String place,
    int capacity,
    SessionStatus sessionStatus,
    @Schema(description = "수료 처리 가능 여부. 회차가 종료됐고 시작일이 오늘이거나 지났을 때 true (D-13, D-57)")
        boolean completionAvailable,
    @Schema(description = "확정·수료 신청, 신청순") List<RosterEntry> enrolled,
    @Schema(description = "대기 신청, 대기 순번 순") List<RosterEntry> waiting) {

  /** 명단 한 줄. */
  public record RosterEntry(
      Long enrollmentId,
      Long employeeId,
      @Schema(description = "사번. 사원 계정이 없으면 null", nullable = true) String employeeNo,
      @Schema(description = "이름. 사원 계정이 없으면 null", nullable = true) String name,
      EnrollmentStatus status,
      LocalDateTime appliedAt,
      @Schema(description = "대기 순번(1부터, D-34). 대기가 아니면 null", nullable = true)
          Integer waitingNumber) {}
}
