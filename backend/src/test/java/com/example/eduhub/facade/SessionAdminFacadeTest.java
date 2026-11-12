package com.example.eduhub.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseAdminService;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionRequest;
import com.example.eduhub.course.SessionResponse;
import com.example.eduhub.enrollment.EnrollmentService;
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
import org.springframework.test.context.ActiveProfiles;

/**
 * 회차 수정 상위 서비스(D-12, D-37)를 개발 SQL Server(D-24)에서 확인한다. 정원 축소 검사(확정·대기 상한), 증가 시 검사 생략, 종료 회차의 기존
 * 409 우선, 없는 회차 404를 본다. 테스트 데이터는 롤백된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({
  SessionAdminFacade.class,
  CourseAdminService.class,
  EnrollmentService.class,
  SessionAdminFacadeTest.FixedClockConfig.class
})
class SessionAdminFacadeTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 12);

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    Clock clock() {
      return Clock.fixed(
          TODAY.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
    }
  }

  @Autowired private SessionAdminFacade facade;
  @Autowired private EnrollmentService enrollmentService;
  @Autowired private TestEntityManager entityManager;

  /** 시작일은 고정 Clock(신청 검사)과 실제 오늘(CourseAdminService의 과거 검사) 모두 미래여야 한다. */
  private static LocalDate startDate() {
    return LocalDate.now().isAfter(TODAY) ? LocalDate.now().plusDays(30) : TODAY.plusDays(30);
  }

  private CourseSession newSession(int capacity) {
    Course course =
        entityManager.persist(
            Course.create("t-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d"));
    CourseSession session =
        entityManager.persist(CourseSession.create(course, startDate(), "A", capacity));
    entityManager.flush();
    return session;
  }

  private static SessionRequest request(int capacity) {
    return new SessionRequest(startDate(), "A", capacity);
  }

  private void insertWaiting(Long sessionId, long employeeId) {
    entityManager
        .getEntityManager()
        .createNativeQuery(
            "insert into enrollment (session_id, employee_id, status, applied_at)"
                + " values (:s, :e, 'WAITING', :at)")
        .setParameter("s", sessionId)
        .setParameter("e", employeeId)
        .setParameter("at", LocalDateTime.of(2026, 11, 1, 9, 0))
        .executeUpdate();
  }

  private void applyConfirmed(Long sessionId, int count) {
    for (int i = 0; i < count; i++) {
      enrollmentService.apply(sessionId, 1000L + i);
    }
  }

  private void assertCapacityTooSmall(Long sessionId, int newCapacity) {
    assertThatThrownBy(() -> facade.updateSession(sessionId, request(newCapacity)))
        .isInstanceOfSatisfying(
            ConflictException.class,
            e -> assertThat(e.getCode()).isEqualTo(FacadeErrorCode.CAPACITY_TOO_SMALL));
  }

  private int dbCapacity(Long sessionId) {
    entityManager.flush();
    entityManager.clear();
    return entityManager.find(CourseSession.class, sessionId).getCapacity();
  }

  @Test
  void updateSession_shrinkBelowConfirmed_throwsCapacityTooSmall() {
    CourseSession session = newSession(3);
    applyConfirmed(session.getId(), 3);

    assertCapacityTooSmall(session.getId(), 2);
    assertThat(dbCapacity(session.getId())).isEqualTo(3);
  }

  @Test
  void updateSession_shrinkWaitingOverNewLimit_throwsCapacityTooSmall() {
    CourseSession session = newSession(6);
    applyConfirmed(session.getId(), 3);
    insertWaiting(session.getId(), 2001L);
    insertWaiting(session.getId(), 2002L);
    insertWaiting(session.getId(), 2003L);

    // 새 정원 4의 대기 상한은 2, 대기 3명이라 거부
    assertCapacityTooSmall(session.getId(), 4);
  }

  @Test
  void updateSession_shrinkWithinLimits_succeeds() {
    CourseSession session = newSession(4);
    applyConfirmed(session.getId(), 2);

    SessionResponse response = facade.updateSession(session.getId(), request(2));

    assertThat(response.capacity()).isEqualTo(2);
    assertThat(dbCapacity(session.getId())).isEqualTo(2);
  }

  @Test
  void updateSession_increase_skipsCheck() {
    CourseSession session = newSession(6);
    applyConfirmed(session.getId(), 3);

    SessionResponse response = facade.updateSession(session.getId(), request(10));

    assertThat(response.capacity()).isEqualTo(10);
    assertThat(dbCapacity(session.getId())).isEqualTo(10);
  }

  @Test
  void updateSession_endedSession_throwsEndedConflict() {
    CourseSession session = newSession(3);
    applyConfirmed(session.getId(), 3);
    session.end();
    entityManager.flush();

    assertThatThrownBy(() -> facade.updateSession(session.getId(), request(2)))
        .isInstanceOfSatisfying(
            ConflictException.class,
            e -> {
              assertThat(e.getCode()).isNull();
              assertThat(e.getMessage()).contains("종료된 회차");
            });
  }

  @Test
  void updateSession_waitingEqualsNewLimit_succeeds() {
    CourseSession session = newSession(6);
    applyConfirmed(session.getId(), 3);
    insertWaiting(session.getId(), 2001L);
    insertWaiting(session.getId(), 2002L);

    // 새 정원 4의 대기 상한 2 == 대기 2명이라 허용
    SessionResponse response = facade.updateSession(session.getId(), request(4));

    assertThat(response.capacity()).isEqualTo(4);
    assertThat(dbCapacity(session.getId())).isEqualTo(4);
  }

  @Test
  void updateSession_oddNewCapacity_floorsLimit() {
    CourseSession allowed = newSession(8);
    applyConfirmed(allowed.getId(), 3);
    insertWaiting(allowed.getId(), 2001L);
    insertWaiting(allowed.getId(), 2002L);
    CourseSession rejected = newSession(8);
    applyConfirmed(rejected.getId(), 3);
    insertWaiting(rejected.getId(), 2001L);
    insertWaiting(rejected.getId(), 2002L);
    insertWaiting(rejected.getId(), 2003L);

    // 새 정원 5의 대기 상한은 floor(5/2) = 2
    assertThat(facade.updateSession(allowed.getId(), request(5)).capacity()).isEqualTo(5);
    assertCapacityTooSmall(rejected.getId(), 5);
  }

  @Test
  void updateSession_sameCapacity_skipsCheck() {
    CourseSession session = newSession(4);
    applyConfirmed(session.getId(), 2);
    // 정원 4의 대기 상한 2를 넘는 대기 3명 (정상 흐름에선 없는 상태)
    insertWaiting(session.getId(), 2001L);
    insertWaiting(session.getId(), 2002L);
    insertWaiting(session.getId(), 2003L);

    SessionResponse response =
        facade.updateSession(session.getId(), new SessionRequest(startDate(), "B", 4));

    assertThat(response.place()).isEqualTo("B");
    assertThat(dbCapacity(session.getId())).isEqualTo(4);
  }

  @Test
  void updateSession_unknown_throwsNotFound() {
    assertThatThrownBy(() -> facade.updateSession(-1L, request(5)))
        .isInstanceOf(SessionNotFoundException.class);
  }
}
