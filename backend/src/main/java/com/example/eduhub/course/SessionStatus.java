package com.example.eduhub.course;

/** 회차 상태 (D-07). 모집 중 → 신청 마감 → 종료 순서로만 바뀐다. */
public enum SessionStatus {
  /** 모집 중. 신청을 받는다. */
  RECRUITING,
  /** 신청 마감. 새 신청을 받지 않는다. */
  REGISTRATION_CLOSED,
  /** 종료. */
  ENDED
}
