package com.example.eduhub.course;

import java.time.LocalDate;

/**
 * 과정 상세의 회차 (FR-02).
 *
 * @param remainingSeats 남은 자리. facade에서 확정 신청 수를 빼서 계산한다(D-33). 관리자 상세는 아직 정원 그대로다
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

  /** 남은 자리만 바꾼 사본을 돌려준다 (D-33). */
  public SessionResponse withRemainingSeats(int remainingSeats) {
    return new SessionResponse(id, startDate, place, capacity, remainingSeats, status);
  }
}
