package com.example.eduhub.course;

/** 과정 목록의 한 항목 (FR-01). */
public record CourseSummaryResponse(Long id, String title, String category, CourseStatus status) {

  public static CourseSummaryResponse from(Course course) {
    return new CourseSummaryResponse(
        course.getId(), course.getTitle(), course.getCategory(), course.getStatus());
  }
}
