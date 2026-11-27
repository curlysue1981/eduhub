package com.example.eduhub.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** 회차 엔티티의 종료 시각(D-60), 수료 가능 판정(D-57), 정원 상한(D-61)을 확인한다. DB 없이 돈다. */
class CourseSessionTest {

  private static final LocalDate START = LocalDate.of(2026, 11, 12);

  private CourseSession session() {
    return CourseSession.create(Course.create("제목", "개발", null), START, "본사", 10);
  }

  @Test
  void end_recordsEndedAt() {
    CourseSession s = session();
    LocalDateTime at = LocalDateTime.of(2026, 11, 12, 18, 0);

    s.end(at);

    assertThat(s.getStatus()).isEqualTo(SessionStatus.ENDED);
    assertThat(s.getEndedAt()).isEqualTo(at);
  }

  @Test
  void end_nullEndedAt_throwsIllegalArgument() {
    assertThatThrownBy(() -> session().end(null)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void isCompletable_endedOnStartDate_true() {
    CourseSession s = session();
    s.end(START.atTime(0, 0));

    assertThat(s.isCompletable()).isTrue();
  }

  @Test
  void isCompletable_endedAfterStartDate_true() {
    CourseSession s = session();
    s.end(START.plusDays(1).atTime(9, 0));

    assertThat(s.isCompletable()).isTrue();
  }

  @Test
  void isCompletable_endedBeforeStartDate_false() {
    CourseSession s = session();
    s.end(START.minusDays(1).atTime(23, 59));

    assertThat(s.isCompletable()).isFalse();
  }

  @Test
  void isCompletable_notEnded_false() {
    assertThat(session().isCompletable()).isFalse();
  }

  @Test
  void create_capacity500_ok() {
    CourseSession s = CourseSession.create(Course.create("제목", "개발", null), START, "본사", 500);

    assertThat(s.getCapacity()).isEqualTo(500);
  }

  @Test
  void create_capacity501_throwsIllegalArgument() {
    assertThatThrownBy(
            () -> CourseSession.create(Course.create("제목", "개발", null), START, "본사", 501))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void update_capacity501_throwsIllegalArgument() {
    CourseSession s = session();

    assertThatThrownBy(() -> s.update(START, "본사", 501))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
