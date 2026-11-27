package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionNotFoundException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 수강 신청 서비스(FR-04)를 개발 SQL Server(D-24)에서 확인한다. 상태·시작일(D-30)·중복(D-03)·정원(D-31) 검사와 유일 인덱스 위반 구분을
 * 본다. 테스트 데이터는 롤백된다. 날짜는 고정 Clock(2026-11-12)을 쓴다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({EnrollmentService.class, EnrollmentServiceTest.FixedClockConfig.class})
class EnrollmentServiceTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 12);

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    Clock clock() {
      return Clock.fixed(
          TODAY.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
    }
  }

  @Autowired private EnrollmentService enrollmentService;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private TestEntityManager entityManager;

  private CourseSession newSession(LocalDate startDate, int capacity) {
    Course course =
        entityManager.persist(
            Course.create("t-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d"));
    CourseSession session =
        entityManager.persist(CourseSession.create(course, startDate, "A", capacity));
    entityManager.flush();
    return session;
  }

  private void insertNative(Long sessionId, Long employeeId, String status) {
    entityManager
        .getEntityManager()
        .createNativeQuery(
            "insert into enrollment (session_id, employee_id, status, applied_at)"
                + " values (:s, :e, :st, :at)")
        .setParameter("s", sessionId)
        .setParameter("e", employeeId)
        .setParameter("st", status)
        .setParameter("at", LocalDateTime.of(2026, 11, 1, 9, 0))
        .executeUpdate();
  }

  private void assertConflict(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            ConflictException.class, e -> assertThat(e.getCode()).isEqualTo(code));
  }

  @Test
  void apply_recruitingSession_confirms() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);

    EnrollmentResponse response = enrollmentService.apply(session.getId(), 1001L);

    assertThat(response.id()).isNotNull();
    assertThat(response.sessionId()).isEqualTo(session.getId());
    assertThat(response.employeeId()).isEqualTo(1001L);
    assertThat(response.status()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(response.appliedAt()).isEqualTo(TODAY.atTime(9, 0));
    assertThat(response.waitingNumber()).isNull();
  }

  @Test
  void apply_unknownSession_throwsNotFound() {
    assertThatThrownBy(() -> enrollmentService.apply(-1L, 1001L))
        .isInstanceOf(SessionNotFoundException.class);
  }

  @Test
  void apply_closedRegistration_throwsNotRecruiting() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    session.closeRegistration();
    entityManager.flush();

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1001L),
        EnrollmentErrorCode.SESSION_NOT_RECRUITING);
  }

  @Test
  void apply_endedSession_throwsNotRecruiting() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    session.end(LocalDateTime.now());
    entityManager.flush();

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1001L),
        EnrollmentErrorCode.SESSION_NOT_RECRUITING);
  }

  @Test
  void apply_startsToday_throwsPeriodOver() {
    CourseSession session = newSession(TODAY, 3);

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1001L),
        EnrollmentErrorCode.ENROLLMENT_PERIOD_OVER);
  }

  @Test
  void apply_startedYesterday_throwsPeriodOver() {
    CourseSession session = newSession(TODAY.minusDays(1), 3);

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1001L),
        EnrollmentErrorCode.ENROLLMENT_PERIOD_OVER);
  }

  @Test
  void apply_startsTomorrow_confirms() {
    CourseSession session = newSession(TODAY.plusDays(1), 3);

    EnrollmentResponse response = enrollmentService.apply(session.getId(), 1001L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void apply_alreadyConfirmed_throwsAlreadyEnrolled() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    enrollmentService.apply(session.getId(), 1001L);

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1001L),
        EnrollmentErrorCode.ALREADY_ENROLLED);
  }

  @Test
  void apply_alreadyWaiting_throwsAlreadyEnrolled() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    insertNative(session.getId(), 1001L, "WAITING");

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1001L),
        EnrollmentErrorCode.ALREADY_ENROLLED);
  }

  @Test
  void apply_afterCancelled_confirmsAgain() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    insertNative(session.getId(), 1001L, "CANCELLED");

    EnrollmentResponse response = enrollmentService.apply(session.getId(), 1001L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  private void fill(Long sessionId, long fromEmployee, int count) {
    for (long id = fromEmployee; id < fromEmployee + count; id++) {
      enrollmentService.apply(sessionId, id);
    }
  }

  @Test
  void apply_capacityReached_waitlistsWithNumber1() {
    CourseSession session = newSession(TODAY.plusDays(7), 2);
    fill(session.getId(), 1, 2);

    EnrollmentResponse response = enrollmentService.apply(session.getId(), 1002L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(response.waitingNumber()).isEqualTo(1);
  }

  @Test
  void apply_secondWaiter_getsNumber2() {
    CourseSession session = newSession(TODAY.plusDays(7), 4);
    fill(session.getId(), 1, 5);

    EnrollmentResponse response = enrollmentService.apply(session.getId(), 1002L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(response.waitingNumber()).isEqualTo(2);
  }

  @Test
  void apply_waitlistLimitReached_throwsWaitlistFull() {
    CourseSession session = newSession(TODAY.plusDays(7), 4);
    fill(session.getId(), 1, 6);

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1001L), EnrollmentErrorCode.WAITLIST_FULL);
  }

  @Test
  void apply_capacityOne_throwsWaitlistFullImmediately() {
    CourseSession session = newSession(TODAY.plusDays(7), 1);
    enrollmentService.apply(session.getId(), 1001L);

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1002L), EnrollmentErrorCode.WAITLIST_FULL);
  }

  @Test
  void apply_capacityFive_allowsTwoWaiters() {
    CourseSession session = newSession(TODAY.plusDays(7), 5);

    for (long id = 1; id <= 5; id++) {
      EnrollmentResponse r = enrollmentService.apply(session.getId(), id);
      assertThat(r.status()).isEqualTo(EnrollmentStatus.CONFIRMED);
      assertThat(r.waitingNumber()).isNull();
    }
    EnrollmentResponse w1 = enrollmentService.apply(session.getId(), 6L);
    EnrollmentResponse w2 = enrollmentService.apply(session.getId(), 7L);

    assertThat(w1.status()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(w1.waitingNumber()).isEqualTo(1);
    assertThat(w2.status()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(w2.waitingNumber()).isEqualTo(2);
    assertConflict(
        () -> enrollmentService.apply(session.getId(), 8L), EnrollmentErrorCode.WAITLIST_FULL);
  }

  @Test
  void apply_clockWithNanos_appliedAtTruncatedToMicros() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    Clock nanosClock =
        Clock.fixed(
            LocalDateTime.of(2026, 11, 12, 9, 0, 0, 123_456_789)
                .atZone(ZoneId.systemDefault())
                .toInstant(),
            ZoneId.systemDefault());
    EnrollmentService service =
        new EnrollmentService(enrollmentRepository, courseSessionRepository, nanosClock);

    EnrollmentResponse response = service.apply(session.getId(), 1001L);

    LocalDateTime expected = LocalDateTime.of(2026, 11, 12, 9, 0, 0, 123_456_000);
    assertThat(response.appliedAt()).isEqualTo(expected);
    entityManager.flush();
    entityManager.clear();
    assertThat(enrollmentRepository.findById(response.id()).orElseThrow().getAppliedAt())
        .isEqualTo(response.appliedAt());
  }

  @Test
  void get_waiting_returnsCurrentNumber() {
    CourseSession session = newSession(TODAY.plusDays(7), 4);
    fill(session.getId(), 1, 4);
    EnrollmentResponse first = enrollmentService.apply(session.getId(), 11L);
    EnrollmentResponse second = enrollmentService.apply(session.getId(), 12L);

    assertThat(enrollmentService.get(second.id(), 12L).waitingNumber()).isEqualTo(2);

    entityManager
        .getEntityManager()
        .createNativeQuery("update enrollment set status = 'CANCELLED' where id = :id")
        .setParameter("id", first.id())
        .executeUpdate();

    EnrollmentResponse after = enrollmentService.get(second.id(), 12L);
    assertThat(after.status()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(after.waitingNumber()).isEqualTo(1);
  }

  @Test
  void get_confirmed_returnsNullNumber() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    EnrollmentResponse applied = enrollmentService.apply(session.getId(), 1001L);

    EnrollmentResponse response = enrollmentService.get(applied.id(), 1001L);

    assertThat(response.id()).isEqualTo(applied.id());
    assertThat(response.status()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(response.waitingNumber()).isNull();
  }

  @Test
  void get_otherEmployee_throwsNotFound() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    EnrollmentResponse applied = enrollmentService.apply(session.getId(), 1001L);

    assertThatThrownBy(() -> enrollmentService.get(applied.id(), 1002L))
        .isInstanceOf(EnrollmentNotFoundException.class)
        .hasMessage("신청을 찾을 수 없습니다. id=" + applied.id());
  }

  @Test
  void get_unknown_throwsNotFound() {
    assertThatThrownBy(() -> enrollmentService.get(-1L, 1001L))
        .isInstanceOf(EnrollmentNotFoundException.class)
        .hasMessage("신청을 찾을 수 없습니다. id=-1");
  }

  @Test
  void apply_untilCapacity_confirmsEach() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);

    for (long employeeId = 1; employeeId <= 3; employeeId++) {
      assertThat(enrollmentService.apply(session.getId(), employeeId).status())
          .isEqualTo(EnrollmentStatus.CONFIRMED);
    }
    assertThat(
            enrollmentRepository.countBySessionIdAndStatus(
                session.getId(), EnrollmentStatus.CONFIRMED))
        .isEqualTo(3);
  }

  // ---- FR-06 취소·승급 ----

  private static final LocalDateTime BASE = LocalDateTime.of(2026, 11, 1, 9, 0);

  private Enrollment confirmed(Long sessionId, long employeeId) {
    return enrollmentRepository.saveAndFlush(Enrollment.confirm(sessionId, employeeId, BASE));
  }

  private Enrollment waiting(Long sessionId, long employeeId, LocalDateTime appliedAt) {
    return enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, employeeId, appliedAt));
  }

  private EnrollmentStatus statusOf(Long enrollmentId) {
    entityManager.flush();
    entityManager.clear();
    return enrollmentRepository.findById(enrollmentId).orElseThrow().getStatus();
  }

  private long count(Long sessionId, EnrollmentStatus status) {
    return enrollmentRepository.countBySessionIdAndStatus(sessionId, status);
  }

  @Test
  void cancel_confirmedWithoutWaiting_cancels() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    Enrollment e = confirmed(session.getId(), 1L);

    EnrollmentResponse response = enrollmentService.cancel(e.getId(), 1L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(response.waitingNumber()).isNull();
    assertThat(statusOf(e.getId())).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(count(session.getId(), EnrollmentStatus.CONFIRMED)).isZero();
  }

  @Test
  void cancel_confirmed_promotesEarliestWaiting() {
    CourseSession session = newSession(TODAY.plusDays(7), 2);
    Enrollment a = confirmed(session.getId(), 1L);
    confirmed(session.getId(), 2L);
    Enrollment late = waiting(session.getId(), 4L, BASE.plusMinutes(5));
    Enrollment early = waiting(session.getId(), 3L, BASE.plusMinutes(1));

    enrollmentService.cancel(a.getId(), 1L);

    assertThat(statusOf(early.getId())).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(late.getId())).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(count(session.getId(), EnrollmentStatus.CONFIRMED)).isEqualTo(2);
  }

  @Test
  void cancel_confirmed_sameAppliedAt_promotesLowerId() {
    CourseSession session = newSession(TODAY.plusDays(7), 2);
    Enrollment a = confirmed(session.getId(), 1L);
    confirmed(session.getId(), 2L);
    Enrollment first = waiting(session.getId(), 3L, BASE.plusMinutes(1));
    Enrollment second = waiting(session.getId(), 4L, BASE.plusMinutes(1));

    enrollmentService.cancel(a.getId(), 1L);

    assertThat(first.getId()).isLessThan(second.getId());
    assertThat(statusOf(first.getId())).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(second.getId())).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void cancel_waiting_doesNotPromote() {
    CourseSession session = newSession(TODAY.plusDays(7), 2);
    confirmed(session.getId(), 1L);
    confirmed(session.getId(), 2L);
    Enrollment w1 = waiting(session.getId(), 3L, BASE.plusMinutes(1));
    Enrollment w2 = waiting(session.getId(), 4L, BASE.plusMinutes(2));
    assertThat(enrollmentService.get(w2.getId(), 4L).waitingNumber()).isEqualTo(2);

    EnrollmentResponse response = enrollmentService.cancel(w1.getId(), 3L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(count(session.getId(), EnrollmentStatus.CONFIRMED)).isEqualTo(2);
    assertThat(
            enrollmentRepository.countWaitingAhead(session.getId(), w2.getAppliedAt(), w2.getId()))
        .isZero();
    assertThat(enrollmentService.get(w2.getId(), 4L).waitingNumber()).isEqualTo(1);
  }

  @Test
  void cancel_waiting_thenApplyAgain_succeeds() {
    CourseSession session = newSession(TODAY.plusDays(7), 2);
    confirmed(session.getId(), 1L);
    confirmed(session.getId(), 2L);
    Enrollment w = waiting(session.getId(), 3L, BASE.plusMinutes(1));

    enrollmentService.cancel(w.getId(), 3L);
    EnrollmentResponse again = enrollmentService.apply(session.getId(), 3L);

    assertThat(again.status()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(again.waitingNumber()).isEqualTo(1);
    assertThat(again.id()).isNotEqualTo(w.getId());
  }

  @Test
  void cancel_registrationClosed_cancelsWithoutPromotion() {
    CourseSession session = newSession(TODAY.plusDays(7), 1);
    Enrollment a = confirmed(session.getId(), 1L);
    Enrollment w = waiting(session.getId(), 2L, BASE.plusMinutes(1));
    session.closeRegistration();
    entityManager.flush();

    EnrollmentResponse response = enrollmentService.cancel(a.getId(), 1L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(statusOf(w.getId())).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void cancel_ended_cancelsWithoutPromotion() {
    CourseSession session = newSession(TODAY.plusDays(7), 1);
    Enrollment a = confirmed(session.getId(), 1L);
    Enrollment w = waiting(session.getId(), 2L, BASE.plusMinutes(1));
    session.end(LocalDateTime.now());
    entityManager.flush();

    EnrollmentResponse response = enrollmentService.cancel(a.getId(), 1L);

    assertThat(response.status()).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(statusOf(w.getId())).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void cancel_startsToday_throwsCancelPeriodOver() {
    CourseSession session = newSession(TODAY, 3);
    Enrollment e = confirmed(session.getId(), 1L);

    assertConflict(
        () -> enrollmentService.cancel(e.getId(), 1L), EnrollmentErrorCode.CANCEL_PERIOD_OVER);
    assertThat(statusOf(e.getId())).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void cancel_startsTomorrow_cancels() {
    CourseSession session = newSession(TODAY.plusDays(1), 3);
    Enrollment e = confirmed(session.getId(), 1L);

    assertThat(enrollmentService.cancel(e.getId(), 1L).status())
        .isEqualTo(EnrollmentStatus.CANCELLED);
  }

  @Test
  void cancel_otherEmployee_throwsNotFound_andKeepsStatus() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    Enrollment e = confirmed(session.getId(), 1L);

    assertThatThrownBy(() -> enrollmentService.cancel(e.getId(), 2L))
        .isInstanceOf(EnrollmentNotFoundException.class)
        .hasMessage("신청을 찾을 수 없습니다. id=" + e.getId());
    assertThat(statusOf(e.getId())).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void cancel_unknown_throwsNotFound() {
    assertThatThrownBy(() -> enrollmentService.cancel(-1L, 1L))
        .isInstanceOf(EnrollmentNotFoundException.class)
        .hasMessage("신청을 찾을 수 없습니다. id=-1");
  }

  @Test
  void cancel_alreadyCancelled_throwsNotCancellable() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    Enrollment e = confirmed(session.getId(), 1L);
    enrollmentService.cancel(e.getId(), 1L);

    assertConflict(
        () -> enrollmentService.cancel(e.getId(), 1L), EnrollmentErrorCode.NOT_CANCELLABLE);
  }

  @Test
  void cancel_completed_throwsNotCancellable() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    insertNative(session.getId(), 1L, "COMPLETED");
    Long id =
        enrollmentRepository
            .findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(
                session.getId(), EnrollmentStatus.COMPLETED, PageRequest.of(0, 1))
            .get(0)
            .getId();

    assertConflict(() -> enrollmentService.cancel(id, 1L), EnrollmentErrorCode.NOT_CANCELLABLE);
    assertThat(statusOf(id)).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void cancel_thenApplyAgain_confirms() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    Enrollment e = confirmed(session.getId(), 1L);

    enrollmentService.cancel(e.getId(), 1L);
    EnrollmentResponse again = enrollmentService.apply(session.getId(), 1L);

    assertThat(again.status()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(again.id()).isNotEqualTo(e.getId());
  }

  @Test
  void promoteWaiting_fillsUpToCapacity() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    confirmed(session.getId(), 1L);
    List<Enrollment> ws =
        List.of(
            waiting(session.getId(), 2L, BASE.plusMinutes(1)),
            waiting(session.getId(), 3L, BASE.plusMinutes(2)),
            waiting(session.getId(), 4L, BASE.plusMinutes(3)));

    int promoted = enrollmentService.promoteWaiting(session.getId());

    assertThat(promoted).isEqualTo(2);
    assertThat(statusOf(ws.get(0).getId())).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(ws.get(1).getId())).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(ws.get(2).getId())).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void promoteWaiting_noVacancy_returnsZero() {
    CourseSession session = newSession(TODAY.plusDays(7), 1);
    confirmed(session.getId(), 1L);
    Enrollment w = waiting(session.getId(), 2L, BASE.plusMinutes(1));

    assertThat(enrollmentService.promoteWaiting(session.getId())).isZero();
    assertThat(statusOf(w.getId())).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void isActiveUniqueViolation_duplicateActiveRow_isTrue() {
    CourseSession session = newSession(TODAY.plusDays(7), 3);
    LocalDateTime now = TODAY.atTime(9, 0);
    enrollmentRepository.saveAndFlush(Enrollment.confirm(session.getId(), 1001L, now));

    DataIntegrityViolationException e =
        catchIntegrityViolation(Enrollment.confirm(session.getId(), 1001L, now));

    assertThat(EnrollmentService.isActiveUniqueViolation(e)).isTrue();
  }

  @Test
  void isActiveUniqueViolation_foreignKeyViolation_isFalse() {
    DataIntegrityViolationException e =
        catchIntegrityViolation(Enrollment.confirm(-999L, 1001L, TODAY.atTime(9, 0)));

    assertThat(EnrollmentService.isActiveUniqueViolation(e)).isFalse();
  }

  @Test
  void isActiveUniqueViolation_otherDuplicateKey_isFalse() {
    DataIntegrityViolationException e =
        new DataIntegrityViolationException(
            "x",
            new SQLException(
                "Cannot insert duplicate key row in object 'dbo.other' with unique index"
                    + " 'ux_other'.",
                "23000",
                2601));

    assertThat(EnrollmentService.isActiveUniqueViolation(e)).isFalse();
  }

  private DataIntegrityViolationException catchIntegrityViolation(Enrollment enrollment) {
    try {
      enrollmentRepository.saveAndFlush(enrollment);
    } catch (DataIntegrityViolationException e) {
      return e;
    }
    throw new AssertionError("DataIntegrityViolationException이 나지 않았다");
  }
}
