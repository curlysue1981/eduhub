package com.example.eduhub.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseDetailResponse;
import com.example.eduhub.course.CourseNotFoundException;
import com.example.eduhub.course.CourseQueryService;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.SessionResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 과정 상세의 남은 자리 계산(D-33)을 개발 SQL Server(D-24)에서 확인한다. 테스트 데이터는 롤백된다. */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({CourseDetailFacade.class, CourseQueryService.class})
class CourseDetailFacadeTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 9, 0);

  @Autowired private CourseDetailFacade facade;
  @Autowired private TestEntityManager entityManager;

  private Course newCourse() {
    return entityManager.persist(
        Course.create("f-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d"));
  }

  private Long newSession(Course course, int capacity, int dayOffset) {
    return entityManager
        .persist(
            CourseSession.create(
                course, LocalDate.of(2026, 12, 1).plusDays(dayOffset), "A", capacity))
        .getId();
  }

  private void enroll(Long sessionId, Long employeeId, String status) {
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

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }

  @Test
  void getCourse_confirmedEnrollments_reduceRemainingSeats() {
    Course course = newCourse();
    Long sessionId = newSession(course, 5, 0);
    Long otherId = newSession(course, 3, 1);
    enroll(sessionId, 1L, "CONFIRMED");
    enroll(sessionId, 2L, "CONFIRMED");
    flushAndClear();

    CourseDetailResponse detail = facade.getCourse(course.getId());

    assertThat(detail.sessions())
        .extracting(SessionResponse::id)
        .containsExactly(sessionId, otherId);
    assertThat(detail.sessions().get(0).capacity()).isEqualTo(5);
    assertThat(detail.sessions().get(0).remainingSeats()).isEqualTo(3);
    assertThat(detail.sessions().get(1).remainingSeats()).isEqualTo(3);
  }

  @Test
  void getCourse_cancelledAndWaiting_notCounted() {
    Course course = newCourse();
    Long sessionId = newSession(course, 5, 0);
    enroll(sessionId, 1L, "CANCELLED");
    enroll(sessionId, 2L, "WAITING");
    enroll(sessionId, 3L, "CONFIRMED");
    flushAndClear();

    CourseDetailResponse detail = facade.getCourse(course.getId());

    assertThat(detail.sessions().get(0).remainingSeats()).isEqualTo(4);
  }

  @Test
  void getCourse_noSessions_returnsEmpty() {
    Course course = newCourse();
    flushAndClear();

    CourseDetailResponse detail = facade.getCourse(course.getId());

    assertThat(detail.sessions()).isEmpty();
  }

  @Test
  void getCourse_unknown_throwsNotFound() {
    assertThatThrownBy(() -> facade.getCourse(Long.MAX_VALUE))
        .isInstanceOf(CourseNotFoundException.class);
  }

  @Test
  void getCourse_multipleSessions_countsInOneQuery() {
    Course course = newCourse();
    for (int i = 0; i < 4; i++) {
      Long sessionId = newSession(course, 5, i);
      enroll(sessionId, 1L, "CONFIRMED");
    }
    flushAndClear();
    Statistics statistics =
        entityManager
            .getEntityManager()
            .getEntityManagerFactory()
            .unwrap(SessionFactory.class)
            .getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();

    CourseDetailResponse detail = facade.getCourse(course.getId());

    assertThat(detail.sessions()).allSatisfy(s -> assertThat(s.remainingSeats()).isEqualTo(4));
    // 과정 조회는 findById(영속성 컨텍스트 조회), 회차 목록 JPQL 1회, enrollment 집계 JPQL 1회
    assertThat(statistics.getQueryExecutionCount()).isEqualTo(2);
    assertThat(statistics.getQueries()).anyMatch(q -> q.contains("Enrollment"));
  }
}
