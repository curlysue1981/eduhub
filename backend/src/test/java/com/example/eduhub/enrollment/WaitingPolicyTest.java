package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 대기 상한 규칙(D-05)을 확인하는 단위 테스트. */
class WaitingPolicyTest {

  @Test
  void limitOf_halfRoundedDown() {
    assertThat(WaitingPolicy.limitOf(1)).isZero();
    assertThat(WaitingPolicy.limitOf(2)).isEqualTo(1);
    assertThat(WaitingPolicy.limitOf(5)).isEqualTo(2);
    assertThat(WaitingPolicy.limitOf(10)).isEqualTo(5);
  }
}
