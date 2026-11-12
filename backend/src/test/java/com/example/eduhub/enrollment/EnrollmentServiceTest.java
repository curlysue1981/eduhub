package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.SessionNotFoundException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
    session.end();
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

  @Test
  void apply_capacityReached_throwsSessionFull() {
    CourseSession session = newSession(TODAY.plusDays(7), 1);
    enrollmentService.apply(session.getId(), 1001L);

    assertConflict(
        () -> enrollmentService.apply(session.getId(), 1002L), EnrollmentErrorCode.SESSION_FULL);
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
