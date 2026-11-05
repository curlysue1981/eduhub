package com.example.eduhub.course;

/** 과정 상태 (D-22). 운영 중 → 종료 순서로만 바뀐다. */
public enum CourseStatus {
  /** 운영 중. 과정을 등록하면 이 상태가 된다. */
  OPEN,
  /** 종료. */
  CLOSED
}
