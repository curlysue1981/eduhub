package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** 신청 상태 전이 (FR-06, D-01, D-06). */
class EnrollmentTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 9, 0);

  @Test
  void cancel_confirmed_becomesCancelled() {
    Enrollment e = Enrollment.confirm(1L, 1001L, NOW);

    e.cancel();

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
  }

  @Test
  void cancel_waiting_becomesCancelled() {
    Enrollment e = Enrollment.waitlist(1L, 1001L, NOW);

    e.cancel();

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
  }

  @Test
  void cancel_cancelled_throwsIllegalState() {
    Enrollment e = Enrollment.confirm(1L, 1001L, NOW);
    e.cancel();

    assertThatThrownBy(e::cancel).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void promote_waiting_becomesConfirmed_keepsAppliedAt() {
    Enrollment e = Enrollment.waitlist(1L, 1001L, NOW);

    e.promote();

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(e.getAppliedAt()).isEqualTo(NOW);
  }

  @Test
  void promote_confirmed_throwsIllegalState() {
    Enrollment e = Enrollment.confirm(1L, 1001L, NOW);

    assertThatThrownBy(e::promote).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void complete_confirmed_becomesCompleted() {
    Enrollment e = Enrollment.confirm(1L, 1001L, NOW);

    e.complete();

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void complete_waiting_throws() {
    Enrollment e = Enrollment.waitlist(1L, 1001L, NOW);

    assertThatThrownBy(e::complete).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void revertCompletion_completed_becomesConfirmed() {
    Enrollment e = Enrollment.confirm(1L, 1001L, NOW);
    e.complete();

    e.revertCompletion();

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void revertCompletion_confirmed_throws() {
    Enrollment e = Enrollment.confirm(1L, 1001L, NOW);

    assertThatThrownBy(e::revertCompletion).isInstanceOf(IllegalStateException.class);
  }
}
