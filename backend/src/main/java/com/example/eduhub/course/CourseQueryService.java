package com.example.eduhub.course;

import com.example.eduhub.common.api.PageResponse;
import com.example.eduhub.common.error.BadRequestException;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 과정 조회 (FR-01, FR-02). */
@Service
@Transactional(readOnly = true)
public class CourseQueryService {

  /** 목록 정렬에 허용하는 필드. */
  static final Set<String> SORTABLE_FIELDS = Set.of("id", "title");

  private final CourseRepository courseRepository;
  private final CourseSessionRepository courseSessionRepository;

  public CourseQueryService(
      CourseRepository courseRepository, CourseSessionRepository courseSessionRepository) {
    this.courseRepository = courseRepository;
    this.courseSessionRepository = courseSessionRepository;
  }

  /**
   * 운영 중인 과정을 검색한다 (FR-01, D-25). 제목은 부분 일치(D-20), 분류는 완전 일치(D-26).
   *
   * @param keyword 제목 검색어. null이거나 공백이면 조건 없음
   * @param category 분류. null이거나 공백이면 조건 없음
   * @throws BadRequestException 허용되지 않은 정렬 필드일 때
   */
  public PageResponse<CourseSummaryResponse> findCourses(
      String keyword, String category, Pageable pageable) {
    validateSort(pageable.getSort());
    return PageResponse.from(
        courseRepository.search(
            CourseStatus.OPEN, toTitlePattern(keyword), trimToNull(category), pageable),
        CourseSummaryResponse::from);
  }

  /**
   * 관리자용 과정 목록. 종료된 과정도 포함한다 (D-27). 제목은 부분 일치(D-20).
   *
   * @param keyword 제목 검색어. null이거나 공백이면 조건 없음
   * @param status 과정 상태. null이면 모든 상태
   * @throws BadRequestException 허용되지 않은 정렬 필드일 때
   */
  public PageResponse<CourseSummaryResponse> findCoursesForAdmin(
      String keyword, CourseStatus status, Pageable pageable) {
    validateSort(pageable.getSort());
    return PageResponse.from(
        courseRepository.search(status, toTitlePattern(keyword), null, pageable),
        CourseSummaryResponse::from);
  }

  /**
   * 과정 상세와 회차를 조회한다 (FR-02). 종료된 과정도 조회된다 (D-25).
   *
   * @throws CourseNotFoundException 과정이 없을 때
   */
  public CourseDetailResponse getCourse(Long id) {
    Course course =
        courseRepository.findById(id).orElseThrow(() -> new CourseNotFoundException(id));
    List<CourseSession> sessions =
        courseSessionRepository.findByCourse_IdOrderByStartDateAscIdAsc(id);
    return CourseDetailResponse.of(course, sessions);
  }

  /**
   * 회차를 과정과 함께 한 번의 조회로 읽는다 (FR-08). 엔티티 대신 읽기용 값을 돌려준다.
   *
   * @throws SessionNotFoundException 회차가 없을 때
   */
  public SessionWithCourse getSessionWithCourse(Long sessionId) {
    return courseSessionRepository
        .findWithCourseById(sessionId)
        .map(SessionWithCourse::of)
        .orElseThrow(() -> new SessionNotFoundException(sessionId));
  }

  private static void validateSort(Sort sort) {
    for (Sort.Order order : sort) {
      if (!SORTABLE_FIELDS.contains(order.getProperty())) {
        throw new BadRequestException(
            "정렬할 수 없는 필드입니다: " + order.getProperty() + " (허용: id, title)");
      }
    }
  }

  private static String toTitlePattern(String keyword) {
    String trimmed = trimToNull(keyword);
    return trimmed == null ? null : "%" + escapeLike(trimmed) + "%";
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.strip();
    return trimmed.isEmpty() ? null : trimmed;
  }

  /** SQL Server LIKE의 특수 문자(\, %, _, [)를 \로 이스케이프한다. 검색어를 문자 그대로 찾기 위해서다. */
  static String escapeLike(String value) {
    StringBuilder sb = new StringBuilder(value.length());
    for (char c : value.toCharArray()) {
      if (c == '\\' || c == '%' || c == '_' || c == '[') {
        sb.append('\\');
      }
      sb.append(c);
    }
    return sb.toString();
  }
}
