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
 * <p>상태 전이는 {@link #cancel()}(FR-06), {@link #promote()}(FR-06), {@link #complete()}(FR-08, D-13),
 * {@link #revertCompletion()}(FR-08, D-14)으로 한다.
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

  /**
   * 신청을 취소한다 (FR-06, D-01). 확정·대기 상태만 취소할 수 있다.
   *
   * @throws IllegalStateException 확정·대기가 아닌 상태(이미 취소, 수료)일 때
   */
  public void cancel() {
    if (status != EnrollmentStatus.CONFIRMED && status != EnrollmentStatus.WAITING) {
      throw new IllegalStateException("취소할 수 없는 상태입니다. id=" + id + ", status=" + status);
    }
    this.status = EnrollmentStatus.CANCELLED;
  }

  /**
   * 대기를 확정으로 승급한다 (FR-06, D-06). {@code appliedAt}은 바꾸지 않는다.
   *
   * @throws IllegalStateException 대기 상태가 아닐 때
   */
  public void promote() {
    if (status != EnrollmentStatus.WAITING) {
      throw new IllegalStateException("승급할 수 없는 상태입니다. id=" + id + ", status=" + status);
    }
    this.status = EnrollmentStatus.CONFIRMED;
  }

  /**
   * 수료 처리한다 (FR-08, D-13). 확정 상태만 수료할 수 있다.
   *
   * @throws IllegalStateException 확정이 아닐 때
   */
  public void complete() {
    if (status != EnrollmentStatus.CONFIRMED) {
      throw new IllegalStateException("수료 처리할 수 없는 상태입니다. id=" + id + ", status=" + status);
    }
    this.status = EnrollmentStatus.COMPLETED;
  }

  /**
   * 수료를 취소해 확정으로 되돌린다 (FR-08, D-14).
   *
   * @throws IllegalStateException 수료가 아닐 때
   */
  public void revertCompletion() {
    if (status != EnrollmentStatus.COMPLETED) {
      throw new IllegalStateException("수료 취소할 수 없는 상태입니다. id=" + id + ", status=" + status);
    }
    this.status = EnrollmentStatus.CONFIRMED;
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
