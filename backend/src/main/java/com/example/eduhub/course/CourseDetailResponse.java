package com.example.eduhub.course;

import java.util.List;
import java.util.Map;

/** 과정 상세와 회차 목록 (FR-02). */
public record CourseDetailResponse(
    Long id,
    String title,
    String category,
    String description,
    CourseStatus status,
    List<SessionResponse> sessions) {

  public static CourseDetailResponse of(Course course, List<CourseSession> sessions) {
    return new CourseDetailResponse(
        course.getId(),
        course.getTitle(),
        course.getCategory(),
        course.getDescription(),
        course.getStatus(),
        sessions.stream().map(SessionResponse::from).toList());
  }

  /**
   * 회차별 확정 신청 수를 반영해 남은 자리를 계산한 사본을 돌려준다 (D-33). 남은 자리는 {@code max(0, 정원 - 확정 수)}이고, Map에 없는 회차는 확정
   * 0건으로 본다.
   *
   * @param confirmedBySessionId 회차 ID별 확정 신청 수
   */
  public CourseDetailResponse withConfirmedCounts(Map<Long, Long> confirmedBySessionId) {
    List<SessionResponse> updated =
        sessions.stream()
            .map(
                s -> {
                  long confirmed = confirmedBySessionId.getOrDefault(s.id(), 0L);
                  return s.withRemainingSeats((int) Math.max(0L, s.capacity() - confirmed));
                })
            .toList();
    return new CourseDetailResponse(id, title, category, description, status, updated);
  }
}
