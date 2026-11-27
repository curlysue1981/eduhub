package com.example.eduhub.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.auth.Employee;
import com.example.eduhub.auth.EmployeeRepository;
import com.example.eduhub.auth.EmployeeRole;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionStatus;
import com.example.eduhub.enrollment.Enrollment;
import com.example.eduhub.enrollment.EnrollmentRepository;
import com.example.eduhub.enrollment.EnrollmentStatus;
import com.example.eduhub.enrollment.MyEnrollmentQueryService;
import com.example.eduhub.enrollment.MyEnrollmentResponse;
import com.example.eduhub.facade.RosterResponse.RosterEntry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
 * 회차 명단 조회(FR-08, D-58)를 개발 SQL Server(D-24)에서 확인한다. 확정·수료/대기 분리, 신청순, 계정 없는 사원,
 * completionAvailable(D-57), 쿼리 3회(신청자 1000명 이하, 사원 조회는 1000명 단위, NFR-02), 대기 순번 일치(D-34)를 본다. 테스트
 * 데이터는 롤백된다. 날짜는 고정 Clock(2026-11-12)을 쓴다.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Transactional
@Import(RosterFacadeTest.FixedClockConfig.class)
class RosterFacadeTest {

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

  @Autowired private RosterFacade facade;
  @Autowired private MyEnrollmentQueryService myEnrollmentQueryService;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private EmployeeRepository employeeRepository;
  @PersistenceContext private EntityManager em;

  private Employee newEmployee(String name) {
    String no = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    return employeeRepository.saveAndFlush(
        Employee.create(no, name, "hash", EmployeeRole.EMPLOYEE, T0));
  }

  /** {@code endedAt}이 null이면 종료하지 않은 회차를 만든다. */
  private CourseSession newSession(LocalDate start, LocalDateTime endedAt) {
    Course course = Course.create("r-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d");
    em.persist(course);
    CourseSession session = CourseSession.create(course, start, "본사 3층", 10);
    if (endedAt != null) {
      session.end(endedAt);
    }
    em.persist(session);
    em.flush();
    return session;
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

  private Enrollment completed(CourseSession s, Long emp, LocalDateTime at) {
    Enrollment e = confirm(s, emp, at);
    e.complete();
    return enrollmentRepository.saveAndFlush(e);
  }

  private void flushAndClear() {
    em.flush();
    em.clear();
  }

  @Test
  void roster_splitsEnrolledAndWaiting_inApplyOrder_excludesCancelled() {
    Employee a = newEmployee("김사원");
    Employee b = newEmployee("이사원");
    Employee c = newEmployee("박사원");
    Employee d = newEmployee("최사원");
    Employee e = newEmployee("정사원");
    CourseSession s = newSession(TODAY.minusDays(3), TODAY.atTime(8, 0));
    Enrollment later = confirm(s, b.getId(), T0.plusMinutes(5));
    Enrollment first = completed(s, a.getId(), T0);
    Enrollment w1 = waitlist(s, c.getId(), T0.plusMinutes(10));
    Enrollment w2 = waitlist(s, d.getId(), T0.plusMinutes(11));
    cancelled(s, e.getId(), T0.plusMinutes(1));
    flushAndClear();

    RosterResponse r = facade.roster(s.getId());

    assertThat(r.enrolled())
        .extracting(RosterEntry::enrollmentId)
        .containsExactly(first.getId(), later.getId());
    assertThat(r.enrolled())
        .extracting(RosterEntry::status)
        .containsExactly(EnrollmentStatus.COMPLETED, EnrollmentStatus.CONFIRMED);
    assertThat(r.enrolled()).extracting(RosterEntry::waitingNumber).containsOnlyNulls();
    assertThat(r.enrolled().get(0).employeeNo()).isEqualTo(a.getEmployeeNo());
    assertThat(r.enrolled().get(0).name()).isEqualTo("김사원");
    assertThat(r.waiting())
        .extracting(RosterEntry::enrollmentId)
        .containsExactly(w1.getId(), w2.getId());
    assertThat(r.waiting()).extracting(RosterEntry::waitingNumber).containsExactly(1, 2);
    assertThat(r.waiting().get(1).name()).isEqualTo("최사원");
    assertThat(r.sessionId()).isEqualTo(s.getId());
    assertThat(r.courseId()).isEqualTo(s.getCourse().getId());
    assertThat(r.courseTitle()).isEqualTo(s.getCourse().getTitle());
    assertThat(r.place()).isEqualTo("본사 3층");
    assertThat(r.capacity()).isEqualTo(10);
    assertThat(r.sessionStatus()).isEqualTo(SessionStatus.ENDED);
  }

  @Test
  void roster_employeeWithoutAccount_hasNullNoAndName() {
    CourseSession s = newSession(TODAY.minusDays(3), TODAY.atTime(8, 0));
    Long ghost = 1_000_000_000L + ThreadLocalRandom.current().nextLong(1_000_000_000L);
    confirm(s, ghost, T0);
    flushAndClear();

    RosterResponse r = facade.roster(s.getId());

    assertThat(r.enrolled())
        .singleElement()
        .satisfies(
            entry -> {
              assertThat(entry.employeeId()).isEqualTo(ghost);
              assertThat(entry.employeeNo()).isNull();
              assertThat(entry.name()).isNull();
            });
  }

  @Test
  void roster_completionAvailable_followsEndedAndStartDate() {
    CourseSession endedPast = newSession(TODAY.minusDays(1), TODAY.atTime(8, 0));
    CourseSession endedToday = newSession(TODAY, TODAY.atTime(8, 0));
    CourseSession endedFuture = newSession(TODAY.plusDays(1), TODAY.atTime(8, 0));
    CourseSession recruitingPast = newSession(TODAY.minusDays(1), null);
    // 시작일이 지났어도 시작일 전에 종료(폐강)한 회차
    CourseSession cancelledPast = newSession(TODAY.minusDays(1), TODAY.minusDays(3).atTime(8, 0));
    flushAndClear();

    assertThat(facade.roster(endedPast.getId()).completionAvailable()).isTrue();
    assertThat(facade.roster(endedToday.getId()).completionAvailable()).isTrue();
    assertThat(facade.roster(endedFuture.getId()).completionAvailable()).isFalse();
    assertThat(facade.roster(recruitingPast.getId()).completionAvailable()).isFalse();
    assertThat(facade.roster(cancelledPast.getId()).completionAvailable()).isFalse();
  }

  @Test
  void roster_unknownSession_throwsNotFound() {
    assertThatThrownBy(() -> facade.roster(Long.MAX_VALUE))
        .isInstanceOf(SessionNotFoundException.class);
  }

  @Test
  void roster_executesAtMostThreeSqlStatements_regardlessOfRows() {
    CourseSession s = newSession(TODAY.minusDays(3), TODAY.atTime(8, 0));
    for (int i = 0; i < 4; i++) {
      confirm(s, newEmployee("사원" + i).getId(), T0.plusMinutes(i));
    }
    for (int i = 0; i < 3; i++) {
      waitlist(s, newEmployee("대기" + i).getId(), T0.plusMinutes(10 + i));
    }
    cancelled(s, newEmployee("취소").getId(), T0.plusMinutes(20));
    flushAndClear();
    Statistics statistics =
        em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();

    RosterResponse r = facade.roster(s.getId());

    assertThat(r.enrolled()).hasSize(4);
    assertThat(r.waiting()).hasSize(3);
    assertThat(r.enrolled()).allSatisfy(entry -> assertThat(entry.name()).isNotNull());
    assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
  }

  @Test
  void roster_waitingNumber_matchesMyEnrollmentList() {
    CourseSession s = newSession(TODAY.plusDays(5), null);
    Employee x = newEmployee("가");
    Employee y = newEmployee("나");
    Employee z = newEmployee("다");
    confirm(s, newEmployee("확정").getId(), T0);
    waitlist(s, x.getId(), T0.plusMinutes(1));
    // appliedAt 동률은 id로 구분한다 (D-34)
    waitlist(s, y.getId(), T0.plusMinutes(2));
    waitlist(s, z.getId(), T0.plusMinutes(2));
    flushAndClear();

    RosterResponse r = facade.roster(s.getId());

    assertThat(r.waiting()).hasSize(3);
    for (RosterEntry entry : r.waiting()) {
      MyEnrollmentResponse mine =
          myEnrollmentQueryService.find(entry.employeeId(), null).stream()
              .filter(m -> m.sessionId().equals(s.getId()))
              .findFirst()
              .orElseThrow();
      assertThat(entry.waitingNumber()).isEqualTo(mine.waitingNumber());
    }
  }
}
