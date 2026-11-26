package com.example.eduhub.course;

import com.example.eduhub.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 과정 조회 API (FR-01, FR-02). */
@Tag(name = "Course", description = "교육과정 조회")
@RestController
@RequestMapping("/api/v1/courses")
public class CourseController {

  private final CourseQueryService courseQueryService;

  public CourseController(CourseQueryService courseQueryService) {
    this.courseQueryService = courseQueryService;
  }

  @Operation(
      summary = "과정 목록 조회",
      description =
          "운영 중인 과정을 페이지 단위로 조회한다. 제목은 부분 일치, 분류는 완전 일치. "
              + "page는 0부터, size 기본 20·최대 100, 기본 정렬 id,desc (정렬 허용 필드: id, title)")
  @SecurityRequirements()
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @ApiResponse(
      responseCode = "400",
      description = "허용되지 않은 정렬 필드",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping
  public PageResponse<CourseSummaryResponse> getCourses(
      @Parameter(description = "제목 검색어 (부분 일치)") @RequestParam(required = false) String keyword,
      @Parameter(description = "분류 (완전 일치)") @RequestParam(required = false) String category,
      @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC)
          Pageable pageable) {
    return courseQueryService.findCourses(keyword, category, pageable);
  }
}
