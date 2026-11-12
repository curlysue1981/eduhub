package com.example.eduhub.enrollment;

import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionStatus;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 수강 신청 서비스 (FR-04, FR-05, FR-06, NFR-01). 모든 판단은 회차 행 락을 잡은 뒤에 한다. */
@Service
public class EnrollmentService {

  private static final Logger log = LoggerFactory.getLogger(EnrollmentService.class);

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
   * <p>순서: 회차 행 락 → 모집 중 확인 → 시작일 확인 → 중복 확인 → 정원·대기 상한 확인(확정 또는 대기 결정) → 저장 → 대기면 순번 계산. 같은 회차의
   * 신청은 락으로 직렬화되므로 집계가 정확하다 (D-05, D-34, D-35).
   *
   * @throws SessionNotFoundException 회차가 없을 때
   * @throws com.example.eduhub.common.error.ConflictException 모집 중이 아님, 시작일 당일이거나 지남, 이미 신청함, 정원과
   *     대기 상한이 모두 참 (code는 {@link EnrollmentErrorCode})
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
    EnrollmentStatus status = decideStatus(session);
    // DB 컬럼이 DATETIME2(6)이라 마이크로초로 잘라야 메모리 값과 저장 값이 같다 (D-34 같은 시각 비교)
    LocalDateTime appliedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);

    try {
      Enrollment saved =
          enrollmentRepository.saveAndFlush(
              status == EnrollmentStatus.CONFIRMED
                  ? Enrollment.confirm(sessionId, employeeId, appliedAt)
                  : Enrollment.waitlist(sessionId, employeeId, appliedAt));
      if (saved.getStatus() == EnrollmentStatus.WAITING) {
        long ahead =
            enrollmentRepository.countWaitingAhead(sessionId, saved.getAppliedAt(), saved.getId());
        return EnrollmentResponse.from(saved, ahead);
      }
      return EnrollmentResponse.from(saved);
    } catch (DataIntegrityViolationException e) {
      if (isActiveUniqueViolation(e)) {
        throw EnrollmentErrorCode.alreadyEnrolled(sessionId, employeeId);
      }
      throw e;
    }
  }

  /**
   * 본인의 신청 하나를 조회한다 (FR-05, D-34, D-36). 대기 중이면 현재 대기 순번을 붙인다.
   *
   * <p>타인의 신청은 없는 신청과 똑같이 404로 답한다(D-36). 락 없이 읽으므로 순번은 조회 시점의 값이다(D-04).
   *
   * @throws EnrollmentNotFoundException 신청이 없거나 본인 것이 아닐 때
   */
  @Transactional(readOnly = true)
  public EnrollmentResponse get(Long enrollmentId, Long employeeId) {
    Enrollment e =
        enrollmentRepository
            .findById(enrollmentId)
            .filter(found -> employeeId.equals(found.getEmployeeId()))
            .orElseThrow(() -> new EnrollmentNotFoundException(enrollmentId));
    if (e.getStatus() == EnrollmentStatus.WAITING) {
      long ahead =
          enrollmentRepository.countWaitingAhead(e.getSessionId(), e.getAppliedAt(), e.getId());
      return EnrollmentResponse.from(e, ahead);
    }
    return EnrollmentResponse.from(e);
  }

  /**
   * 본인의 신청을 취소하고, 확정을 취소했으면 대기 1순위를 승급한다 (FR-06, D-01, D-02, D-06, D-08, D-41).
   *
   * <p>순서: 회차 ID만 읽기 → 회차 행 락 → 신청 읽기 → 본인 → 상태 → 기한 → 취소·flush → (확정이었으면) 승급. 락 전에 엔티티를 읽으면 동시 이중
   * 취소에서 낡은 상태를 볼 수 있으므로 신청은 락 뒤에 처음 읽는다(NFR-01). 회차 락 뒤에 과정 락은 잡지 않는다(과정 종료와 교착 방지).
   *
   * <p>같은 클래스의 {@link #promoteWaiting}을 직접 호출해 프록시를 거치지 않는다. 이미 이 메서드의 트랜잭션 안이고, 회차 락 재요청은 같은
   * 트랜잭션에서 그대로 지나가기 때문이다.
   *
   * @throws EnrollmentNotFoundException 신청이 없거나 본인 것이 아닐 때 (D-41, 같은 응답)
   * @throws com.example.eduhub.common.error.ConflictException 이미 취소·수료함(NOT_CANCELLABLE), 회차 시작일
   *     당일이거나 지남(CANCEL_PERIOD_OVER)
   */
  @Transactional
  public EnrollmentResponse cancel(Long enrollmentId, Long employeeId) {
    Long sessionId =
        enrollmentRepository
            .findSessionIdById(enrollmentId)
            .orElseThrow(() -> new EnrollmentNotFoundException(enrollmentId));
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(() -> new SessionNotFoundException(sessionId));

    Enrollment enrollment =
        enrollmentRepository
            .findById(enrollmentId)
            .orElseThrow(() -> new EnrollmentNotFoundException(enrollmentId));
    if (!employeeId.equals(enrollment.getEmployeeId())) {
      throw new EnrollmentNotFoundException(enrollmentId);
    }
    EnrollmentStatus before = enrollment.getStatus();
    if (before != EnrollmentStatus.CONFIRMED && before != EnrollmentStatus.WAITING) {
      throw EnrollmentErrorCode.notCancellable(enrollmentId);
    }
    if (!session.getStartDate().isAfter(LocalDate.now(clock))) {
      throw EnrollmentErrorCode.cancelPeriodOver(enrollmentId);
    }

    enrollment.cancel();
    enrollmentRepository.flush();
    if (before == EnrollmentStatus.CONFIRMED) {
      promoteWaiting(sessionId);
    }
    return EnrollmentResponse.from(enrollment);
  }

  /**
   * 빈자리만큼 대기자를 대기 순서대로 확정으로 승급한다 (FR-06, D-06, D-08, D-11, D-34, D-40).
   *
   * <p>취소(FR-06)와 정원 증가(D-11, {@code SessionAdminFacade})가 같이 쓴다. 호출자 트랜잭션에 참여한다. 회차가 모집 중이 아니면
   * 승급하지 않는다(D-08). 승급은 대기 수를 줄이므로 대기 상한 검사를 하지 않는다.
   *
   * @return 승급한 건수
   * @throws SessionNotFoundException 회차가 없을 때
   */
  @Transactional
  public int promoteWaiting(Long sessionId) {
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(() -> new SessionNotFoundException(sessionId));
    if (session.getStatus() != SessionStatus.RECRUITING) {
      return 0;
    }
    long confirmed =
        enrollmentRepository.countBySessionIdAndStatus(sessionId, EnrollmentStatus.CONFIRMED);
    long vacancy = session.getCapacity() - confirmed;
    if (vacancy <= 0) {
      return 0;
    }
    List<Enrollment> targets =
        enrollmentRepository.findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(
            sessionId, EnrollmentStatus.WAITING, PageRequest.of(0, (int) vacancy));
    for (Enrollment e : targets) {
      e.promote();
      // TODO(FR-09): 알림 DB 기록
      log.info(
          "대기 승급 enrollmentId={} sessionId={} employeeId={}",
          e.getId(),
          sessionId,
          e.getEmployeeId());
    }
    enrollmentRepository.flush();
    return targets.size();
  }

  /**
   * 회차의 해당 상태 신청 수를 센다. 수량 판단용. 호출자가 회차 행 락을 잡은 뒤 같은 트랜잭션에서 부른다(NFR-01, D-37).
   *
   * <p>호출자 트랜잭션에 참여해야 하므로 readOnly 트랜잭션으로 만들지 않는다.
   */
  @Transactional
  public long countActive(Long sessionId, EnrollmentStatus status) {
    return enrollmentRepository.countBySessionIdAndStatus(sessionId, status);
  }

  /**
   * 새 신청의 상태를 정한다 (D-05, D-35). 호출자는 회차 행 락을 잡은 같은 트랜잭션 안이어야 한다.
   *
   * <p>확정 수가 정원 미만이면 CONFIRMED, 아니면 대기 수가 {@link WaitingPolicy#limitOf}(정원) 미만이면 WAITING, 아니면 거절한다.
   * 대기자가 있으면 확정 수 = 정원이라는 불변식은 취소 시 승급(FR-06)과 정원 증가 시 승급(D-11)이 유지한다.
   *
   * @throws com.example.eduhub.common.error.ConflictException 정원과 대기 상한이 모두 찼을 때 (WAITLIST_FULL)
   */
  private EnrollmentStatus decideStatus(CourseSession session) {
    Long sessionId = session.getId();
    long confirmed =
        enrollmentRepository.countBySessionIdAndStatus(sessionId, EnrollmentStatus.CONFIRMED);
    if (confirmed < session.getCapacity()) {
      return EnrollmentStatus.CONFIRMED;
    }
    long waiting =
        enrollmentRepository.countBySessionIdAndStatus(sessionId, EnrollmentStatus.WAITING);
    if (waiting < WaitingPolicy.limitOf(session.getCapacity())) {
      return EnrollmentStatus.WAITING;
    }
    throw EnrollmentErrorCode.waitlistFull(sessionId);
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
