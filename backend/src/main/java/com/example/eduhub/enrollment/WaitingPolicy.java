package com.example.eduhub.enrollment;

/** 대기 규칙을 한 곳에 둔다 (FR-05). 신청 시 검사(D-35)와 정원 축소 검사(D-12, D-37)가 함께 쓴다. */
public final class WaitingPolicy {

  private WaitingPolicy() {}

  /**
   * 대기 상한은 정원의 50% 내림이다 (D-05). 정수 나눗셈이 곧 내림이다.
   *
   * <p>예: 정원 5 → 2, 정원 1 → 0(대기 불가).
   *
   * @param capacity 현재 정원
   * @return 대기 상한
   */
  public static int limitOf(int capacity) {
    return capacity / 2;
  }
}
