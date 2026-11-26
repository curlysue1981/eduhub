package com.example.eduhub.facade;

import com.example.eduhub.course.CourseDetailResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 과정 상세 조회 API (FR-02, D-33). 남은 자리 계산 때문에 facade에 둔다. */
@Tag(name = "Course", description = "교육과정 조회")
@RestController
@RequestMapping("/api/v1/courses")
public class CourseDetailController {

  private final CourseDetailFacade courseDetailFacade;

  public CourseDetailController(CourseDetailFacade courseDetailFacade) {
    this.courseDetailFacade = courseDetailFacade;
  }

  @Operation(summary = "과정 상세 조회", description = "과정 정보와 회차 목록(시작일 순)을 조회한다. 종료된 과정도 조회된다.")
  @SecurityRequirements()
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @ApiResponse(
      responseCode = "404",
      description = "과정이 없음",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/{id}")
  public CourseDetailResponse getCourse(@PathVariable Long id) {
    return courseDetailFacade.getCourse(id);
  }
}
