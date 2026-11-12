package com.example.eduhub.enrollment;

import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionStatus;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 수강 신청 서비스 (FR-04, NFR-01). 모든 판단은 회차 행 락을 잡은 뒤에 한다. */
@Service
public class EnrollmentService {

  static final String ACTIVE_UNIQUE_INDEX = "ux_enrollment_session_employee_active";

  /** SQL Server 오류 번호: 유일 인덱스 위반(2601), 유일 제약 위반(2627). */
  private static final int SQL_SERVER_DUPLICATE_INDEX = 2601;

  private static final int SQL_SERVER_DUPLICATE_CONSTRAINT = 2627;

  private final EnrollmentRepository enrollmentRepository;
  private final CourseSessionRepository courseSessionRepository;
  private final Clock clock;

  public EnrollmentService(
      EnrollmentRepository enrollmentRepository,
      CourseSessionRepository courseSessionRepository,
      Clock clock) {
    this.enrollmentRepository = enrollmentRepository;
    this.courseSessionRepository = courseSessionRepository;
    this.clock = clock;
  }

  /**
   * 회차에 수강 신청한다 (FR-04, D-03, D-30, D-31).
   *
   * <p>순서: 회차 행 락 → 모집 중 확인 → 시작일 확인 → 중복 확인 → 정원 확인 → 저장. 같은 회차의 신청은 락으로 직렬화되므로 집계가 정확하다.
   *
   * @throws SessionNotFoundException 회차가 없을 때
   * @throws com.example.eduhub.common.error.ConflictException 모집 중이 아님, 시작일 당일이거나 지남, 이미 신청함, 정원이 참
   *     (code는 {@link EnrollmentErrorCode})
   */
  @Transactional
  public EnrollmentResponse apply(Long sessionId, Long employeeId) {
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(() -> new SessionNotFoundException(sessionId));

    if (session.getStatus() != SessionStatus.RECRUITING) {
      throw EnrollmentErrorCode.sessionNotRecruiting(sessionId);
    }
    LocalDate today = LocalDate.now(clock);
    if (!session.getStartDate().isAfter(today)) {
      throw EnrollmentErrorCode.enrollmentPeriodOver(sessionId);
    }
    if (enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
        sessionId, employeeId, List.of(EnrollmentStatus.CONFIRMED, EnrollmentStatus.WAITING))) {
      throw EnrollmentErrorCode.alreadyEnrolled(sessionId, employeeId);
    }
    decideStatus(session); // FR-04에서는 CONFIRMED만 반환한다. FR-05에서 반환값으로 신청을 만든다.

    try {
      Enrollment saved =
          enrollmentRepository.saveAndFlush(
              Enrollment.confirm(sessionId, employeeId, LocalDateTime.now(clock)));
      return EnrollmentResponse.from(saved);
    } catch (DataIntegrityViolationException e) {
      if (isActiveUniqueViolation(e)) {
        throw EnrollmentErrorCode.alreadyEnrolled(sessionId, employeeId);
      }
      throw e;
    }
  }

  /**
   * 새 신청의 상태를 정한다. 확정 수가 정원 이상이면 거절한다 (D-31).
   *
   * <p>FR-05: 여기서 D-05 상한 검사 후 WAITING 반환.
   *
   * @throws com.example.eduhub.common.error.ConflictException 정원이 찼을 때 (SESSION_FULL)
   */
  private EnrollmentStatus decideStatus(CourseSession session) {
    long confirmed =
        enrollmentRepository.countBySessionIdAndStatus(session.getId(), EnrollmentStatus.CONFIRMED);
    if (confirmed >= session.getCapacity()) {
      throw EnrollmentErrorCode.sessionFull(session.getId());
    }
    return EnrollmentStatus.CONFIRMED;
  }

  /** 원인 사슬에 SQL Server 유일 위반(2601/2627)이 있고 대상이 활성 신청 유일 인덱스일 때만 true. FK 등 다른 위반은 false. */
  static boolean isActiveUniqueViolation(DataIntegrityViolationException e) {
    for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
      if (t instanceof SQLException sql
          && (sql.getErrorCode() == SQL_SERVER_DUPLICATE_INDEX
              || sql.getErrorCode() == SQL_SERVER_DUPLICATE_CONSTRAINT)
          && sql.getMessage() != null
          && sql.getMessage().contains(ACTIVE_UNIQUE_INDEX)) {
        return true;
      }
    }
    return false;
  }
}
