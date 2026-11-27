package com.example.eduhub.enrollment;

import com.example.eduhub.common.error.ConflictException;

/** 수강 신청의 409 오류 코드 (FR-04). 응답의 {@code code} 속성 값이다. */
public final class EnrollmentErrorCode {

  /** 회차가 모집 중이 아님 (D-07, D-10). */
  public static final String SESSION_NOT_RECRUITING = "SESSION_NOT_RECRUITING";

  /** 시작일 당일이거나 지남 (D-30). */
  public static final String ENROLLMENT_PERIOD_OVER = "ENROLLMENT_PERIOD_OVER";

  /** 같은 회차에 확정·대기 신청이 있음 (D-03). */
  public static final String ALREADY_ENROLLED = "ALREADY_ENROLLED";

  /** 정원과 대기 상한이 모두 참 (D-05, D-35). */
  public static final String WAITLIST_FULL = "WAITLIST_FULL";

  /** 취소할 수 없는 상태: 이미 취소됐거나 수료함 (D-01). */
  public static final String NOT_CANCELLABLE = "NOT_CANCELLABLE";

  /** 회차 시작일 당일이거나 지남 (D-02). */
  public static final String CANCEL_PERIOD_OVER = "CANCEL_PERIOD_OVER";

  /** 종료되지 않은 회차의 수료·수료 취소 (D-13). */
  public static final String SESSION_NOT_ENDED = "SESSION_NOT_ENDED";

  /** 시작일 전에 종료(폐강)된 회차의 수료·수료 취소 (D-57, D-60). */
  public static final String SESSION_NOT_STARTED = "SESSION_NOT_STARTED";

  private EnrollmentErrorCode() {}

  public static ConflictException sessionNotEnded(Long sessionId) {
    return new ConflictException(
        SESSION_NOT_ENDED, "종료된 회차에서만 수료·수료 취소를 할 수 있습니다. id=" + sessionId);
  }

  public static ConflictException sessionNotStarted(Long sessionId) {
    return new ConflictException(
        SESSION_NOT_STARTED, "시작일 전에 종료(폐강)된 회차는 수료·수료 취소를 할 수 없습니다. id=" + sessionId);
  }

  public static ConflictException sessionNotRecruiting(Long sessionId) {
    return new ConflictException(SESSION_NOT_RECRUITING, "모집 중인 회차가 아닙니다. id=" + sessionId);
  }

  public static ConflictException enrollmentPeriodOver(Long sessionId) {
    return new ConflictException(ENROLLMENT_PERIOD_OVER, "신청 기간이 지났습니다. id=" + sessionId);
  }

  public static ConflictException alreadyEnrolled(Long sessionId, Long employeeId) {
    return new ConflictException(
        ALREADY_ENROLLED, "이미 신청한 회차입니다. sessionId=" + sessionId + ", employeeId=" + employeeId);
  }

  public static ConflictException waitlistFull(Long sessionId) {
    return new ConflictException(WAITLIST_FULL, "정원과 대기 인원이 모두 찼습니다. id=" + sessionId);
  }

  public static ConflictException notCancellable(Long enrollmentId) {
    return new ConflictException(NOT_CANCELLABLE, "취소할 수 없는 신청입니다. id=" + enrollmentId);
  }

  public static ConflictException cancelPeriodOver(Long enrollmentId) {
    return new ConflictException(CANCEL_PERIOD_OVER, "취소 기간이 지났습니다. id=" + enrollmentId);
  }
}
