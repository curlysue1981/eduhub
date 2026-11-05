package com.example.eduhub.course;

import java.time.LocalDate;

/**
 * 과정 상세의 회차 (FR-02).
 *
 * @param remainingSeats 남은 자리. 신청 기능이 아직 없어 지금은 정원과 같다. 3주차에 확정 신청 수를 뺀다
 */
public record SessionResponse(
    Long id,
    LocalDate startDate,
    String place,
    int capacity,
    int remainingSeats,
    SessionStatus status) {

  public static SessionResponse from(CourseSession session) {
    return new SessionResponse(
        session.getId(),
        session.getStartDate(),
        session.getPlace(),
        session.getCapacity(),
        session.getCapacity(),
        session.getStatus());
  }
}
