package com.example.eduhub.enrollment;

import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 수료·수료 취소 서비스 (FR-08, D-13, D-14, D-56, D-57, NFR-01).
 *
 * <p>순서: 회차 행 락 → 종료·시작일 확인 → 중복 제거 → 대상 신청 한 번에 읽기 → 사원별 판정 → 전이(dirty checking). 되는 사람만 처리하고 안 된
 * 사람은 사유와 함께 돌려준다(부분 성공). 중간에 예외가 나면 전체 롤백된다.
 *
 * <p>가정: 확정·대기는 유일 인덱스로 사원당 1건이다. 수료는 ENDED 회차에서만 생기고 ENDED 회차에는 새 신청이 없으므로, 같은 상태의 다중 행은
 * CANCELLED만 생긴다. 이 가정이 깨져 수료 취소가 유일 인덱스와 충돌하면 DB 제약으로 전체 롤백된다.
 *
 * <p>입력은 {@link #MAX_EMPLOYEES}명까지다(D-59). 요청 DTO {@code @Size(max)}가 이 상수를 참조한다.
 */
@Service
public class CompletionService {

  /** 한 번에 처리할 수 있는 최대 사원 수 (D-59). 요청 DTO의 {@code @Size(max)}와 같은 값이다. */
  public static final int MAX_EMPLOYEES = 500;

  private static final Logger log = LoggerFactory.getLogger(CompletionService.class);

  private final EnrollmentRepository enrollmentRepository;
  private final CourseSessionRepository courseSessionRepository;
  private final Clock clock;

  public CompletionService(
      EnrollmentRepository enrollmentRepository,
      CourseSessionRepository courseSessionRepository,
      Clock clock) {
    this.enrollmentRepository = enrollmentRepository;
    this.courseSessionRepository = courseSessionRepository;
    this.clock = clock;
  }

  /**
   * 확정자를 수료 처리한다 (FR-08, D-13, D-56, D-57).
   *
   * @throws IllegalArgumentException 사원 ID 목록이 null, 비어 있음, 500개 초과(D-59)
   * @throws SessionNotFoundException 회차가 없을 때
   * @throws com.example.eduhub.common.error.ConflictException 종료되지 않음(SESSION_NOT_ENDED), 시작일
   *     전(SESSION_NOT_STARTED)
   */
  @Transactional
  public CompletionResult complete(Long sessionId, List<Long> employeeIds, Long adminEmployeeId) {
    return process(
        "수료 처리",
        adminEmployeeId,
        sessionId,
        employeeIds,
        EnrollmentStatus.CONFIRMED,
        EnrollmentStatus.COMPLETED,
        CompletionFailureReason.ALREADY_COMPLETED,
        Enrollment::complete);
  }

  /**
   * 수료를 취소해 확정으로 되돌린다 (FR-08, D-14, D-56, D-57).
   *
   * @throws IllegalArgumentException 사원 ID 목록이 null, 비어 있음, 500개 초과(D-59)
   * @throws SessionNotFoundException 회차가 없을 때
   * @throws com.example.eduhub.common.error.ConflictException 종료되지 않음(SESSION_NOT_ENDED), 시작일
   *     전(SESSION_NOT_STARTED)
   */
  @Transactional
  public CompletionResult revertCompletion(
      Long sessionId, List<Long> employeeIds, Long adminEmployeeId) {
    return process(
        "수료 취소",
        adminEmployeeId,
        sessionId,
        employeeIds,
        EnrollmentStatus.COMPLETED,
        EnrollmentStatus.CONFIRMED,
        CompletionFailureReason.NOT_COMPLETED,
        Enrollment::revertCompletion);
  }

  /**
   * @param source 이 상태의 신청이 있으면 전이한다
   * @param target 전이 후 상태. source가 없고 이 상태가 있으면 {@code alreadyReason}으로 실패
   */
  private CompletionResult process(
      String action,
      Long adminEmployeeId,
      Long sessionId,
      List<Long> employeeIds,
      EnrollmentStatus source,
      EnrollmentStatus target,
      CompletionFailureReason alreadyReason,
      Consumer<Enrollment> transition) {
    if (employeeIds == null || employeeIds.isEmpty() || employeeIds.size() > MAX_EMPLOYEES) {
      throw new IllegalArgumentException("사원 ID는 1개 이상 " + MAX_EMPLOYEES + "개 이하여야 합니다.");
    }
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(() -> new SessionNotFoundException(sessionId));
    if (session.getStatus() != SessionStatus.ENDED) {
      throw EnrollmentErrorCode.sessionNotEnded(sessionId);
    }
    if (session.getStartDate().isAfter(LocalDate.now(clock))) {
      throw EnrollmentErrorCode.sessionNotStarted(sessionId);
    }

    List<Long> ids = new ArrayList<>(new LinkedHashSet<>(employeeIds));
    Map<Long, Map<EnrollmentStatus, Enrollment>> byEmployee = new HashMap<>();
    for (Enrollment e : enrollmentRepository.findBySessionIdAndEmployeeIdIn(sessionId, ids)) {
      byEmployee
          .computeIfAbsent(e.getEmployeeId(), k -> new EnumMap<>(EnrollmentStatus.class))
          .putIfAbsent(e.getStatus(), e);
    }

    List<Long> processed = new ArrayList<>();
    List<CompletionResult.Failure> failed = new ArrayList<>();
    for (Long employeeId : ids) {
      Map<EnrollmentStatus, Enrollment> rows = byEmployee.getOrDefault(employeeId, Map.of());
      Enrollment sourceRow = rows.get(source);
      if (sourceRow != null) {
        transition.accept(sourceRow);
        processed.add(employeeId);
      } else {
        failed.add(
            new CompletionResult.Failure(employeeId, failureReason(rows, target, alreadyReason)));
      }
    }
    log.info(
        "{} admin={} session={} processed={} failedCount={}",
        action,
        adminEmployeeId,
        sessionId,
        processed,
        failed.size());
    return new CompletionResult(processed, failed);
  }

  /** 판정 우선순위: 이미 처리됨 → 대기 → 취소 → 신청 없음 (설계명세 5번). */
  private static CompletionFailureReason failureReason(
      Map<EnrollmentStatus, Enrollment> rows,
      EnrollmentStatus target,
      CompletionFailureReason alreadyReason) {
    if (rows.containsKey(target)) {
      return alreadyReason;
    }
    if (rows.containsKey(EnrollmentStatus.WAITING)) {
      return CompletionFailureReason.WAITING;
    }
    if (rows.containsKey(EnrollmentStatus.CANCELLED)) {
      return CompletionFailureReason.CANCELLED;
    }
    return CompletionFailureReason.NOT_ENROLLED;
  }
}
