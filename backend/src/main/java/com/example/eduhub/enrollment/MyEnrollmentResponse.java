package com.example.eduhub.enrollment;

import com.example.eduhub.course.SessionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 내 신청 내역의 한 항목 (FR-07). 본인 것만 주므로 사원 ID는 넣지 않는다. */
public record MyEnrollmentResponse(
    Long enrollmentId,
    Long sessionId,
    Long courseId,
    String courseTitle,
    LocalDate startDate,
    String place,
    SessionStatus sessionStatus,
    EnrollmentStatus status,
    @Schema(nullable = true, description = "대기 순번(1부터). 대기가 아니면 null (D-34)") Integer waitingNumber,
    LocalDateTime appliedAt,
    @Schema(
            description =
                "지금 취소할 수 있는지. 상태가 확정·대기이고 회차 시작일이 오늘 이후이면 true." + " 회차 상태(마감·종료)는 보지 않는다 (D-55)")
        boolean cancellable) {

  /** 저장소 행을 응답으로 바꾼다. {@code today}는 Clock 기준 오늘이다 (D-55, D-02). */
  public static MyEnrollmentResponse of(MyEnrollmentRow row, LocalDate today) {
    boolean waiting = row.status() == EnrollmentStatus.WAITING;
    // WAITING이면 하위 쿼리가 항상 값을 준다 (null 아님)
    Integer waitingNumber = waiting ? (int) (row.waitingAhead() + 1) : null;
    boolean active = waiting || row.status() == EnrollmentStatus.CONFIRMED;
    return new MyEnrollmentResponse(
        row.enrollmentId(),
        row.sessionId(),
        row.courseId(),
        row.courseTitle(),
        row.startDate(),
        row.place(),
        row.sessionStatus(),
        row.status(),
        waitingNumber,
        row.appliedAt(),
        active && row.startDate().isAfter(today));
  }
}
