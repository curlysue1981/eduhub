package com.example.eduhub.enrollment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * 수강 신청 (FR-04). 회차는 연관 매핑 없이 ID만 가진다(D-21). 사원 ID는 사용자 테이블 전이라 FK가 없다(D-32).
 *
 * <p>취소 등 상태 전이는 FR-06 이후에 메서드로 추가한다.
 */
@Entity
@Table(name = "enrollment")
public class Enrollment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "session_id", nullable = false)
  private Long sessionId;

  @Column(name = "employee_id", nullable = false)
  private Long employeeId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private EnrollmentStatus status;

  @Column(name = "applied_at", nullable = false)
  private LocalDateTime appliedAt;

  protected Enrollment() {}

  private Enrollment(
      Long sessionId, Long employeeId, EnrollmentStatus status, LocalDateTime appliedAt) {
    this.sessionId = sessionId;
    this.employeeId = employeeId;
    this.status = status;
    this.appliedAt = appliedAt;
  }

  /** 확정 상태의 신청을 만든다 (FR-04). */
  public static Enrollment confirm(Long sessionId, Long employeeId, LocalDateTime appliedAt) {
    return new Enrollment(sessionId, employeeId, EnrollmentStatus.CONFIRMED, appliedAt);
  }

  /** 대기 상태의 신청을 만든다 (FR-05, D-05). */
  public static Enrollment waitlist(Long sessionId, Long employeeId, LocalDateTime appliedAt) {
    return new Enrollment(sessionId, employeeId, EnrollmentStatus.WAITING, appliedAt);
  }

  public Long getId() {
    return id;
  }

  public Long getSessionId() {
    return sessionId;
  }

  public Long getEmployeeId() {
    return employeeId;
  }

  public EnrollmentStatus getStatus() {
    return status;
  }

  public LocalDateTime getAppliedAt() {
    return appliedAt;
  }
}
