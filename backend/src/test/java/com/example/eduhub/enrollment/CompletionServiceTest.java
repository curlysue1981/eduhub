package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.SessionNotFoundException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * 수료·수료 취소(FR-08)를 개발 SQL Server(D-24)에서 확인한다. 부분 성공(D-56), 종료·시작일 조건(D-13, D-57), 중복 ID, 요청 순서를
 * 본다. 테스트 데이터는 롤백된다. 날짜는 고정 Clock(2026-11-12)을 쓴다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@Import(CompletionServiceTest.FixedClockConfig.class)
class CompletionServiceTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 12);
  private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 1, 9, 0);

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(
          TODAY.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
    }
  }

  @Autowired private CompletionService service;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @PersistenceContext private EntityManager em;

  private Long newEmployee() {
    return 1_000_000_000L + ThreadLocalRandom.current().nextLong(1_000_000_000L);
  }

  /** {@code endedAt}이 null이면 종료하지 않은 회차를 만든다. */
  private CourseSession newSession(LocalDate start, LocalDateTime endedAt) {
    Course course = Course.create("t-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d");
    em.persist(course);
    CourseSession session = CourseSession.create(course, start, "A", 10);
    if (endedAt != null) {
      session.end(endedAt);
    }
    em.persist(session);
    em.flush();
    return session;
  }

  private CourseSession endedSession() {
    return newSession(TODAY.minusDays(1), TODAY.atTime(8, 0));
  }

  private Enrollment confirm(CourseSession s, Long emp, LocalDateTime at) {
    return enrollmentRepository.saveAndFlush(Enrollment.confirm(s.getId(), emp, at));
  }

  private Enrollment waitlist(CourseSession s, Long emp, LocalDateTime at) {
    return enrollmentRepository.saveAndFlush(Enrollment.waitlist(s.getId(), emp, at));
  }

  private void cancelled(CourseSession s, Long emp, LocalDateTime at) {
    Enrollment e = confirm(s, emp, at);
    e.cancel();
    enrollmentRepository.saveAndFlush(e);
  }

  private EnrollmentStatus statusOf(Enrollment e) {
    em.flush();
    em.clear();
    return enrollmentRepository.findById(e.getId()).orElseThrow().getStatus();
  }

  @Test
  void complete_mixedTargets_processesOnlyConfirmedAndReportsReasons() {
    CourseSession s = endedSession();
    Long a = newEmployee();
    Long b = newEmployee();
    Long c = newEmployee();
    Enrollment ea = confirm(s, a, T0);
    Enrollment eb = waitlist(s, b, T0.plusMinutes(1));

    CompletionResult result = service.complete(s.getId(), List.of(a, b, c), 1L);

    assertThat(result.processed()).containsExactly(a);
    assertThat(result.failed())
        .containsExactly(
            new CompletionResult.Failure(b, CompletionFailureReason.WAITING),
            new CompletionResult.Failure(c, CompletionFailureReason.NOT_ENROLLED));
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.COMPLETED);
    assertThat(statusOf(eb)).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void complete_alreadyCompleted_reportsAlreadyCompleted() {
    CourseSession s = endedSession();
    Long a = newEmployee();
    Enrollment ea = confirm(s, a, T0);
    service.complete(s.getId(), List.of(a), 1L);

    CompletionResult result = service.complete(s.getId(), List.of(a), 1L);

    assertThat(result.processed()).isEmpty();
    assertThat(result.failed())
        .containsExactly(
            new CompletionResult.Failure(a, CompletionFailureReason.ALREADY_COMPLETED));
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void revertCompletion_waitingCancelledNotEnrolled_reportsReasonsAndKeepsStatus() {
    CourseSession s = endedSession();
    Long w = newEmployee();
    Long c = newEmployee();
    Long n = newEmployee();
    Enrollment ew = waitlist(s, w, T0);
    cancelled(s, c, T0.plusMinutes(1));

    CompletionResult result = service.revertCompletion(s.getId(), List.of(w, c, n), 1L);

    assertThat(result.processed()).isEmpty();
    assertThat(result.failed())
        .containsExactly(
            new CompletionResult.Failure(w, CompletionFailureReason.WAITING),
            new CompletionResult.Failure(c, CompletionFailureReason.CANCELLED),
            new CompletionResult.Failure(n, CompletionFailureReason.NOT_ENROLLED));
    assertThat(statusOf(ew)).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void revertCompletion_endedBeforeStart_throwsSessionNotStarted() {
    CourseSession s = newSession(TODAY.plusDays(1), TODAY.atTime(8, 0));

    assertThatThrownBy(() -> service.revertCompletion(s.getId(), List.of(newEmployee()), 1L))
        .isInstanceOfSatisfying(
            ConflictException.class,
            ex -> assertThat(ex.getCode()).isEqualTo(EnrollmentErrorCode.SESSION_NOT_STARTED));
  }

  @Test
  void revertCompletion_endedAndStartsToday_processes() {
    CourseSession s = newSession(TODAY, TODAY.atTime(8, 0));
    Long a = newEmployee();
    Enrollment ea = confirm(s, a, T0);
    service.complete(s.getId(), List.of(a), 1L);

    CompletionResult result = service.revertCompletion(s.getId(), List.of(a), 1L);

    assertThat(result.processed()).containsExactly(a);
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void complete_emptyList_throwsIllegalArgument() {
    CourseSession s = endedSession();

    assertThatThrownBy(() -> service.complete(s.getId(), List.of(), 1L))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.revertCompletion(s.getId(), null, 1L))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void complete_over500Ids_throwsIllegalArgument() {
    CourseSession s = endedSession();
    List<Long> ids = new java.util.ArrayList<>();
    for (long i = 1; i <= 501; i++) {
      ids.add(i);
    }

    assertThatThrownBy(() -> service.complete(s.getId(), ids, 1L))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void complete_cancelledOnlyAndReenrolled_reportsCancelledOrProcesses() {
    CourseSession s = endedSession();
    Long d = newEmployee();
    Long e = newEmployee();
    cancelled(s, d, T0);
    cancelled(s, e, T0.plusMinutes(1));
    Enrollment reenrolled = confirm(s, e, T0.plusMinutes(2));

    CompletionResult result = service.complete(s.getId(), List.of(d, e), 1L);

    assertThat(result.processed()).containsExactly(e);
    assertThat(result.failed())
        .containsExactly(new CompletionResult.Failure(d, CompletionFailureReason.CANCELLED));
    assertThat(statusOf(reenrolled)).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void complete_duplicateIds_processesOnce() {
    CourseSession s = endedSession();
    Long a = newEmployee();
    Enrollment ea = confirm(s, a, T0);

    CompletionResult result = service.complete(s.getId(), List.of(a, a), 1L);

    assertThat(result.processed()).containsExactly(a);
    assertThat(result.failed()).isEmpty();
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void complete_recruitingSession_throwsSessionNotEndedAndKeepsStatus() {
    CourseSession s = newSession(TODAY.minusDays(1), null);
    Long a = newEmployee();
    Enrollment ea = confirm(s, a, T0);

    assertThatThrownBy(() -> service.complete(s.getId(), List.of(a), 1L))
        .isInstanceOfSatisfying(
            ConflictException.class,
            ex -> assertThat(ex.getCode()).isEqualTo(EnrollmentErrorCode.SESSION_NOT_ENDED));
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void complete_endedBeforeStart_throwsSessionNotStarted() {
    // 시작일 전에 종료(폐강)된 회차 (D-57, D-60)
    CourseSession s = newSession(TODAY.plusDays(1), TODAY.atTime(8, 0));
    Long a = newEmployee();
    Enrollment ea = confirm(s, a, T0);

    assertThatThrownBy(() -> service.complete(s.getId(), List.of(a), 1L))
        .isInstanceOfSatisfying(
            ConflictException.class,
            ex -> assertThat(ex.getCode()).isEqualTo(EnrollmentErrorCode.SESSION_NOT_STARTED));
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void complete_endedOnStartDate_processes() {
    CourseSession s = newSession(TODAY, TODAY.atTime(8, 0));
    Long a = newEmployee();
    Enrollment ea = confirm(s, a, T0);

    CompletionResult result = service.complete(s.getId(), List.of(a), 1L);

    assertThat(result.processed()).containsExactly(a);
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void complete_cancelledSessionStartedLongAgo_stillThrowsSessionNotStarted() {
    // 폐강 회차는 시작일이 지난 뒤에도 수료할 수 없다 (D-57, D-60). 시작일 어제, 종료는 그 이틀 전
    CourseSession s = newSession(TODAY.minusDays(1), TODAY.minusDays(3).atTime(8, 0));
    Long a = newEmployee();
    Enrollment ea = confirm(s, a, T0);

    assertThatThrownBy(() -> service.complete(s.getId(), List.of(a), 1L))
        .isInstanceOfSatisfying(
            ConflictException.class,
            ex -> assertThat(ex.getCode()).isEqualTo(EnrollmentErrorCode.SESSION_NOT_STARTED));
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void revertCompletion_completedAndConfirmed_processesCompletedOnly() {
    CourseSession s = endedSession();
    Long a = newEmployee();
    Long f = newEmployee();
    Enrollment ea = confirm(s, a, T0);
    Enrollment ef = confirm(s, f, T0.plusMinutes(1));
    service.complete(s.getId(), List.of(a), 1L);

    CompletionResult result = service.revertCompletion(s.getId(), List.of(a, f), 1L);

    assertThat(result.processed()).containsExactly(a);
    assertThat(result.failed())
        .containsExactly(new CompletionResult.Failure(f, CompletionFailureReason.NOT_COMPLETED));
    assertThat(statusOf(ea)).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(ef)).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void revertCompletion_notEndedSession_throwsSessionNotEnded() {
    CourseSession s = newSession(TODAY.minusDays(1), null);

    assertThatThrownBy(() -> service.revertCompletion(s.getId(), List.of(newEmployee()), 1L))
        .isInstanceOfSatisfying(
            ConflictException.class,
            ex -> assertThat(ex.getCode()).isEqualTo(EnrollmentErrorCode.SESSION_NOT_ENDED));
  }

  @Test
  void complete_missingSession_throwsSessionNotFound() {
    assertThatThrownBy(() -> service.complete(Long.MAX_VALUE, List.of(newEmployee()), 1L))
        .isInstanceOf(SessionNotFoundException.class);
  }

  @Test
  void complete_resultFollowsRequestOrder() {
    CourseSession s = endedSession();
    Long a = newEmployee();
    Long b = newEmployee();
    Long c = newEmployee();
    Long x = newEmployee();
    Long y = newEmployee();
    confirm(s, a, T0);
    confirm(s, b, T0.plusMinutes(1));
    confirm(s, c, T0.plusMinutes(2));

    CompletionResult result = service.complete(s.getId(), List.of(c, x, a, y, b), 1L);

    assertThat(result.processed()).containsExactly(c, a, b);
    assertThat(result.failed())
        .extracting(CompletionResult.Failure::employeeId)
        .containsExactly(x, y);
  }
}
