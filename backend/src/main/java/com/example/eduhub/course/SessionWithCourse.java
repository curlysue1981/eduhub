package com.example.eduhub.course;

import java.time.LocalDate;

/** 회차와 과정 제목을 합친 읽기용 값 (FR-08). 엔티티를 다른 패키지에 노출하지 않으려고 쓴다. */
public record SessionWithCourse(
    Long sessionId,
    Long courseId,
    String courseTitle,
    LocalDate startDate,
    String place,
    int capacity,
    SessionStatus status,
    boolean completable) {

  /** 종료된 회차인지 (D-13). */
  public boolean isEnded() {
    return status == SessionStatus.ENDED;
  }

  static SessionWithCourse of(CourseSession s) {
    return new SessionWithCourse(
        s.getId(),
        s.getCourse().getId(),
        s.getCourse().getTitle(),
        s.getStartDate(),
        s.getPlace(),
        s.getCapacity(),
        s.getStatus(),
        s.isCompletable());
  }
}
