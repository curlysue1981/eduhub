package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.SessionStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
 * 내 신청 내역 조회(FR-07)를 개발 SQL Server(D-24)에서 확인한다. 본인 것만, 최근 신청순(D-54), 대기 순번(D-34)과 단건 조회 일치, 필터,
 * cancellable(D-55), 쿼리 한 번(NFR-02)을 본다. 테스트 데이터는 롤백된다. 날짜는 고정 Clock(2026-11-12)을 쓴다.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Transactional
@Import(MyEnrollmentQueryServiceTest.FixedClockConfig.class)
class MyEnrollmentQueryServiceTest {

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

  @Autowired private MyEnrollmentQueryService service;
  @Autowired private EnrollmentService enrollmentService;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @PersistenceContext private EntityManager em;

  private Long newEmployee() {
    return 1_000_000_000L + ThreadLocalRandom.current().nextLong(1_000_000_000L);
  }

  private Course newCourse() {
    Course course = Course.create("t-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d");
    em.persist(course);
    return course;
  }

  private CourseSession newSession(Course course, LocalDate start, String place) {
    CourseSession session = CourseSession.create(course, start, place, 10);
    em.persist(session);
    em.flush();
    return session;
  }

  private CourseSession newSession(LocalDate start) {
    return newSession(newCourse(), start, "A");
  }

  private Enrollment confirm(CourseSession s, Long emp, LocalDateTime at) {
    return enrollmentRepository.saveAndFlush(Enrollment.confirm(s.getId(), emp, at));
  }

  private Enrollment waitlist(CourseSession s, Long emp, LocalDateTime at) {
    return enrollmentRepository.saveAndFlush(Enrollment.waitlist(s.getId(), emp, at));
  }

  private Enrollment cancelled(CourseSession s, Long emp, LocalDateTime at) {
    Enrollment e = confirm(s, emp, at);
    e.cancel();
    return enrollmentRepository.saveAndFlush(e);
  }

  private void completed(CourseSession s, Long emp, LocalDateTime at) {
    em.createNativeQuery(
            "insert into enrollment (session_id, employee_id, status, applied_at)"
                + " values (:s, :e, 'COMPLETED', :at)")
        .setParameter("s", s.getId())
        .setParameter("e", emp)
        .setParameter("at", at)
        .executeUpdate();
  }

  private void flushAndClear() {
    em.flush();
    em.clear();
  }

  @Test
  void find_returnsOnlyMyEnrollments() {
    Long a = newEmployee();
    Long b = newEmployee();
    CourseSession s = newSession(TODAY.plusDays(5));
    Enrollment mine = confirm(s, a, T0);
    confirm(s, b, T0.plusMinutes(1));
    flushAndClear();

    List<MyEnrollmentResponse> result = service.find(a, null);

    assertThat(result).extracting(MyEnrollmentResponse::enrollmentId).containsExactly(mine.getId());
  }

  @Test
  void find_ordersByAppliedAtDescThenIdDesc() {
    Long a = newEmployee();
    Enrollment oldest = confirm(newSession(TODAY.plusDays(5)), a, T0);
    Enrollment tieFirst = confirm(newSession(TODAY.plusDays(5)), a, T0.plusHours(1));
    Enrollment tieSecond = confirm(newSession(TODAY.plusDays(5)), a, T0.plusHours(1));
    Enrollment newest = confirm(newSession(TODAY.plusDays(5)), a, T0.plusHours(2));
    flushAndClear();

    List<MyEnrollmentResponse> result = service.find(a, null);

    assertThat(result)
        .extracting(MyEnrollmentResponse::enrollmentId)
        .containsExactly(newest.getId(), tieSecond.getId(), tieFirst.getId(), oldest.getId());
  }

  @Test
  void find_includesCourseAndSessionInfo() {
    Long a = newEmployee();
    Course course = newCourse();
    CourseSession s = newSession(course, TODAY.plusDays(7), "본사 5층");
    Enrollment e = confirm(s, a, T0);
    flushAndClear();

    MyEnrollmentResponse r = service.find(a, null).get(0);

    assertThat(r.enrollmentId()).isEqualTo(e.getId());
    assertThat(r.sessionId()).isEqualTo(s.getId());
    assertThat(r.courseId()).isEqualTo(course.getId());
    assertThat(r.courseTitle()).isEqualTo(course.getTitle());
    assertThat(r.startDate()).isEqualTo(TODAY.plusDays(7));
    assertThat(r.place()).isEqualTo("본사 5층");
    assertThat(r.sessionStatus()).isEqualTo(SessionStatus.RECRUITING);
    assertThat(r.status()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(r.appliedAt()).isEqualTo(T0);
  }

  @Test
  void find_waiting_hasWaitingNumber_othersNull() {
    Long a = newEmployee();
    Long b = newEmployee();
    Long c = newEmployee();
    CourseSession r1 = newSession(TODAY.plusDays(5));
    confirm(r1, a, T0);
    waitlist(r1, b, T0.plusMinutes(1));
    waitlist(r1, c, T0.plusMinutes(2));
    cancelled(newSession(TODAY.plusDays(5)), c, T0);
    completed(newSession(TODAY.plusDays(5)), c, T0.minusDays(1));
    flushAndClear();

    List<MyEnrollmentResponse> forA = service.find(a, null);
    List<MyEnrollmentResponse> forB = service.find(b, null);
    List<MyEnrollmentResponse> forC = service.find(c, null);

    assertThat(forA).singleElement().satisfies(r -> assertThat(r.waitingNumber()).isNull());
    assertThat(forB).singleElement().satisfies(r -> assertThat(r.waitingNumber()).isEqualTo(1));
    assertThat(forC).hasSize(3);
    assertThat(forC)
        .filteredOn(r -> r.status() == EnrollmentStatus.WAITING)
        .singleElement()
        .satisfies(r -> assertThat(r.waitingNumber()).isEqualTo(2));
    assertThat(forC)
        .filteredOn(r -> r.status() != EnrollmentStatus.WAITING)
        .allSatisfy(r -> assertThat(r.waitingNumber()).isNull());
  }

  @Test
  void find_waitingNumber_matchesSingleGet() {
    Long a = newEmployee();
    Long b = newEmployee();
    Long c = newEmployee();
    CourseSession s = newSession(TODAY.plusDays(5));
    waitlist(s, a, T0);
    // appliedAt 동률은 id로 구분한다 (D-34)
    waitlist(s, b, T0.plusMinutes(1));
    waitlist(s, c, T0.plusMinutes(1));
    flushAndClear();

    for (Long emp : List.of(a, b, c)) {
      MyEnrollmentResponse listed = service.find(emp, null).get(0);
      EnrollmentResponse single = enrollmentService.get(listed.enrollmentId(), emp);
      assertThat(listed.waitingNumber()).isEqualTo(single.waitingNumber());
    }
    assertThat(service.find(c, null).get(0).waitingNumber()).isEqualTo(3);
  }

  @Test
  void find_statusFilter_returnsOnlyThatStatus() {
    Long a = newEmployee();
    seedAllFourStatuses(a);
    flushAndClear();

    assertThat(service.find(a, EnrollmentStatus.WAITING))
        .extracting(MyEnrollmentResponse::status)
        .containsExactly(EnrollmentStatus.WAITING);
    assertThat(service.find(a, EnrollmentStatus.COMPLETED))
        .extracting(MyEnrollmentResponse::status)
        .containsExactly(EnrollmentStatus.COMPLETED);
  }

  @Test
  void find_noStatus_returnsAllFourStatuses() {
    Long a = newEmployee();
    seedAllFourStatuses(a);
    flushAndClear();

    assertThat(service.find(a, null))
        .extracting(MyEnrollmentResponse::status)
        .containsExactlyInAnyOrder(
            EnrollmentStatus.CONFIRMED,
            EnrollmentStatus.WAITING,
            EnrollmentStatus.CANCELLED,
            EnrollmentStatus.COMPLETED);
  }

  private void seedAllFourStatuses(Long a) {
    confirm(newSession(TODAY.plusDays(5)), a, T0);
    waitlist(newSession(TODAY.plusDays(5)), a, T0.plusMinutes(1));
    cancelled(newSession(TODAY.plusDays(5)), a, T0.plusMinutes(2));
    completed(newSession(TODAY.minusDays(5)), a, T0.plusMinutes(3));
  }

  @Test
  void find_cancellable_followsStartDateAndStatus() {
    Long a = newEmployee();
    Enrollment tomorrowConfirmed = confirm(newSession(TODAY.plusDays(1)), a, T0);
    Enrollment tomorrowWaiting = waitlist(newSession(TODAY.plusDays(1)), a, T0.plusMinutes(1));
    Enrollment todayConfirmed = confirm(newSession(TODAY), a, T0.plusMinutes(2));
    Enrollment cancelledOne = cancelled(newSession(TODAY.plusDays(3)), a, T0.plusMinutes(3));
    completed(newSession(TODAY.plusDays(3)), a, T0.plusMinutes(4));
    CourseSession closed = newSession(TODAY.plusDays(2));
    closed.closeRegistration();
    Enrollment inClosed = confirm(closed, a, T0.plusMinutes(5));
    flushAndClear();

    List<MyEnrollmentResponse> result = service.find(a, null);

    assertThat(cancellableOf(result, tomorrowConfirmed)).isTrue();
    assertThat(cancellableOf(result, tomorrowWaiting)).isTrue();
    assertThat(cancellableOf(result, todayConfirmed)).isFalse();
    assertThat(cancellableOf(result, cancelledOne)).isFalse();
    assertThat(cancellableOf(result, inClosed)).isTrue();
    assertThat(result)
        .filteredOn(r -> r.status() == EnrollmentStatus.COMPLETED)
        .singleElement()
        .satisfies(r -> assertThat(r.cancellable()).isFalse());
  }

  private boolean cancellableOf(List<MyEnrollmentResponse> result, Enrollment e) {
    return result.stream()
        .filter(r -> r.enrollmentId().equals(e.getId()))
        .findFirst()
        .orElseThrow()
        .cancellable();
  }

  @Test
  void find_cancellable_startedYesterday_false() {
    Long a = newEmployee();
    Enrollment e = confirm(newSession(TODAY.minusDays(1)), a, T0);
    flushAndClear();

    assertThat(cancellableOf(service.find(a, null), e)).isFalse();
  }

  @Test
  void find_waitingNumber_ignoresEarlierWaitersOfOtherSession() {
    Long a = newEmployee();
    CourseSession mine = newSession(TODAY.plusDays(5));
    CourseSession otherSession = newSession(TODAY.plusDays(5));
    waitlist(otherSession, newEmployee(), T0);
    waitlist(otherSession, newEmployee(), T0.plusMinutes(1));
    waitlist(mine, a, T0.plusMinutes(2));
    flushAndClear();

    assertThat(service.find(a, null).get(0).waitingNumber()).isEqualTo(1);
  }

  @Test
  void find_statusFilter_confirmedAndCancelled() {
    Long a = newEmployee();
    seedAllFourStatuses(a);
    flushAndClear();

    assertThat(service.find(a, EnrollmentStatus.CONFIRMED))
        .extracting(MyEnrollmentResponse::status)
        .containsExactly(EnrollmentStatus.CONFIRMED);
    assertThat(service.find(a, EnrollmentStatus.CANCELLED))
        .extracting(MyEnrollmentResponse::status)
        .containsExactly(EnrollmentStatus.CANCELLED);
  }

  @Test
  void find_noEnrollments_returnsEmpty() {
    assertThat(service.find(newEmployee(), null)).isEmpty();
  }

  @Test
  void find_executesSingleSqlStatement() {
    Long a = newEmployee();
    Long b = newEmployee();
    CourseSession s = newSession(TODAY.plusDays(5));
    confirm(s, b, T0);
    waitlist(s, a, T0.plusMinutes(1));
    confirm(newSession(TODAY.plusDays(6)), a, T0.plusMinutes(2));
    cancelled(newSession(TODAY.plusDays(7)), a, T0.plusMinutes(3));
    flushAndClear();
    Statistics statistics =
        em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();

    List<MyEnrollmentResponse> result = service.find(a, null);

    assertThat(result).hasSize(3);
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
  }
}
