package com.example.eduhub.facade;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.enrollment.WaitingPolicy;

/** 상위 서비스(facade)의 409 오류 코드. 응답의 {@code code} 속성 값이다. */
public final class FacadeErrorCode {

  /** 정원을 줄이면 확정 수나 대기 수가 새 정원·새 대기 상한을 넘음 (D-12). */
  public static final String CAPACITY_TOO_SMALL = "CAPACITY_TOO_SMALL";

  private FacadeErrorCode() {}

  public static ConflictException capacityTooSmall(
      Long sessionId, long confirmed, long waiting, int newCapacity) {
    return new ConflictException(
        CAPACITY_TOO_SMALL,
        "정원을 줄일 수 없습니다. 확정 "
            + confirmed
            + "명, 대기 "
            + waiting
            + "명 / 새 정원 "
            + newCapacity
            + "명, 새 대기 상한 "
            + WaitingPolicy.limitOf(newCapacity)
            + "명. id="
            + sessionId);
  }
}
