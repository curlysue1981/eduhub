package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseSession;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

/** 신청 스키마(FR-04)를 개발 SQL Server(D-24)에서 확인한다. 필터링된 유일 인덱스(D-03)와 회차별 집계를 본다. 테스트 데이터는 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class EnrollmentRepositoryTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 9, 0);

  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private TestEntityManager entityManager;

  private Long newSession(Course course, int capacity) {
    CourseSession session =
        entityManager.persist(
            CourseSession.create(course, LocalDate.of(2026, 12, 1), "A", capacity));
    return session.getId();
  }

  private Course newCourse() {
    return entityManager.persist(
        Course.create("t-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d"));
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
        .setParameter("at", NOW)
        .executeUpdate();
  }

  @Test
  void save_sameSessionAndEmployeeConfirmedTwice_violatesUniqueIndex() {
    Long sessionId = newSession(newCourse(), 5);
    enrollmentRepository.saveAndFlush(Enrollment.confirm(sessionId, 1001L, NOW));

    assertThatThrownBy(
            () -> enrollmentRepository.saveAndFlush(Enrollment.confirm(sessionId, 1001L, NOW)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void save_cancelledAndConfirmedForSameEmployee_isAllowed() {
    Long sessionId = newSession(newCourse(), 5);
    insertNative(sessionId, 1001L, "CANCELLED");

    Enrollment saved = enrollmentRepository.saveAndFlush(Enrollment.confirm(sessionId, 1001L, NOW));
    entityManager.clear();

    Enrollment found = enrollmentRepository.findById(saved.getId()).orElseThrow();
    assertThat(found.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(found.getAppliedAt()).isEqualTo(NOW);
    assertThat(
            enrollmentRepository.countBySessionIdAndStatus(sessionId, EnrollmentStatus.CANCELLED))
        .isEqualTo(1);
    assertThat(
            enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
                sessionId, 1001L, List.of(EnrollmentStatus.CONFIRMED, EnrollmentStatus.WAITING)))
        .isTrue();
  }

  @Test
  void countWaitingAhead_ordersByAppliedAtThenId() {
    Long sessionId = newSession(newCourse(), 5);
    Enrollment early =
        enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, 1L, NOW.minusSeconds(1)));
    Enrollment sameFirst =
        enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, 2L, NOW));
    Enrollment sameSecond =
        enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, 3L, NOW));
    entityManager.clear();

    assertThat(ahead(early)).isZero();
    assertThat(ahead(sameFirst)).isEqualTo(1);
    assertThat(ahead(sameSecond)).isEqualTo(2);
  }

  @Test
  void countWaitingAhead_ignoresOtherSessionsAndStatuses() {
    Course course = newCourse();
    Long sessionId = newSession(course, 5);
    Long otherSessionId = newSession(course, 5);
    enrollmentRepository.saveAndFlush(
        Enrollment.waitlist(otherSessionId, 1L, NOW.minusSeconds(10)));
    insertNative(sessionId, 2L, "CONFIRMED");
    insertNative(sessionId, 3L, "CANCELLED");
    Enrollment target = enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, 4L, NOW));
    entityManager.clear();

    assertThat(ahead(target)).isZero();
  }

  private long ahead(Enrollment e) {
    return enrollmentRepository.countWaitingAhead(e.getSessionId(), e.getAppliedAt(), e.getId());
  }

  @Test
  void findSessionIdById_returnsSessionIdOnly() {
    Long sessionId = newSession(newCourse(), 5);
    Enrollment saved = enrollmentRepository.saveAndFlush(Enrollment.confirm(sessionId, 1L, NOW));
    entityManager.clear();

    assertThat(enrollmentRepository.findSessionIdById(saved.getId())).contains(sessionId);
    assertThat(
            entityManager
                .getEntityManager()
                .unwrap(org.hibernate.engine.spi.SharedSessionContractImplementor.class)
                .getPersistenceContext()
                .getNumberOfManagedEntities())
        .isZero();
    assertThat(enrollmentRepository.findSessionIdById(-1L)).isEmpty();
  }

  @Test
  void findBySessionIdAndStatusOrderByAppliedAtAscIdAsc_ordersByAppliedAtThenId() {
    Long sessionId = newSession(newCourse(), 5);
    Enrollment sameFirst =
        enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, 1L, NOW));
    Enrollment sameSecond =
        enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, 2L, NOW));
    Enrollment early =
        enrollmentRepository.saveAndFlush(Enrollment.waitlist(sessionId, 3L, NOW.minusSeconds(1)));
    insertNative(sessionId, 4L, "CONFIRMED");
    entityManager.clear();

    List<Enrollment> found =
        enrollmentRepository.findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(
            sessionId, EnrollmentStatus.WAITING, PageRequest.of(0, 2));

    assertThat(found)
        .extracting(Enrollment::getId)
        .containsExactly(early.getId(), sameFirst.getId());
    assertThat(found).extracting(Enrollment::getId).doesNotContain(sameSecond.getId());
  }

  @Test
  void cancel_thenSaveAndFlush_persistsCancelled() {
    Long sessionId = newSession(newCourse(), 5);
    Enrollment saved = enrollmentRepository.saveAndFlush(Enrollment.confirm(sessionId, 1L, NOW));

    saved.cancel();
    enrollmentRepository.saveAndFlush(saved);
    entityManager.clear();

    assertThat(enrollmentRepository.findById(saved.getId()).orElseThrow().getStatus())
        .isEqualTo(EnrollmentStatus.CANCELLED);
  }

  @Test
  void countBySessionIds_countsOnlyGivenStatusPerSession() {
    Course course = newCourse();
    Long s1 = newSession(course, 5);
    Long s2 = newSession(course, 5);
    Long s3 = newSession(course, 5);
    enrollmentRepository.saveAndFlush(Enrollment.confirm(s1, 1L, NOW));
    enrollmentRepository.saveAndFlush(Enrollment.confirm(s1, 2L, NOW));
    enrollmentRepository.saveAndFlush(Enrollment.confirm(s2, 1L, NOW));
    insertNative(s1, 3L, "CANCELLED");
    insertNative(s1, 4L, "WAITING");
    insertNative(s3, 1L, "CANCELLED");
    entityManager.clear();

    List<EnrollmentRepository.SessionCount> counts =
        enrollmentRepository.countBySessionIds(List.of(s1, s2, s3), EnrollmentStatus.CONFIRMED);

    assertThat(counts)
        .extracting(
            EnrollmentRepository.SessionCount::getSessionId,
            EnrollmentRepository.SessionCount::getCount)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple(s1, 2L),
            org.assertj.core.groups.Tuple.tuple(s2, 1L));
  }
}
