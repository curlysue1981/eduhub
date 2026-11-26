package com.example.eduhub.course;

import com.example.eduhub.common.api.PageResponse;
import com.example.eduhub.common.error.CodedProblemDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 과정·회차 관리 API (FR-03). 인증(D-16)이 생기기 전까지 권한 검사를 하지 않는다 (D-27). 과정 상세는 {@code GET
 * /api/v1/courses/{id}}를 같이 쓴다. 회차 수정은 facade {@code SessionAdminController}(D-37)가 맡는다.
 *
 * <p>모든 작업은 400(요청 값 오류), 404(과정·회차 없음), 409(상태 충돌) 오류를 ProblemDetail로 돌려줄 수 있다.
 */
@Tag(name = "CourseAdmin", description = "관리자 과정·회차 등록, 수정, 종료")
@RestController
@RequestMapping("/api/v1/admin")
@ApiResponse(
    responseCode = "400",
    description = "요청 값 오류",
    content =
        @Content(
            mediaType = "application/problem+json",
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "404",
    description = "과정이나 회차가 없음",
    content =
        @Content(
            mediaType = "application/problem+json",
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "409",
    description = "현재 상태에서 할 수 없는 작업 (종료된 과정·회차 등)",
    content =
        @Content(
            mediaType = "application/problem+json",
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "401",
    description = "토큰 없음·위조·만료(code=UNAUTHORIZED)",
    content =
        @Content(
            mediaType = "application/problem+json",
            schema = @Schema(implementation = CodedProblemDetail.class)))
@ApiResponse(
    responseCode = "403",
    description = "관리자 권한 필요(code=FORBIDDEN)",
    content =
        @Content(
            mediaType = "application/problem+json",
            schema = @Schema(implementation = CodedProblemDetail.class)))
public class CourseAdminController {

  private final CourseAdminService courseAdminService;
  private final CourseQueryService courseQueryService;

  public CourseAdminController(
      CourseAdminService courseAdminService, CourseQueryService courseQueryService) {
    this.courseAdminService = courseAdminService;
    this.courseQueryService = courseQueryService;
  }

  @Operation(
      summary = "관리자 과정 목록",
      description =
          "종료된 과정을 포함해 페이지 단위로 조회한다 (D-27). 제목은 부분 일치. "
              + "page는 0부터, size 기본 20·최대 100, 기본 정렬 id,desc (정렬 허용 필드: id, title)")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping("/courses")
  public PageResponse<CourseSummaryResponse> getAdminCourses(
      @Parameter(description = "제목 검색어 (부분 일치)") @RequestParam(required = false) String keyword,
      @Parameter(description = "과정 상태. 비우면 전체") @RequestParam(required = false) CourseStatus status,
      @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC)
          Pageable pageable) {
    return courseQueryService.findCoursesForAdmin(keyword, status, pageable);
  }

  @Operation(summary = "과정 등록", description = "운영 중 상태로 등록한다 (D-22).")
  @ApiResponse(responseCode = "201", description = "등록됨")
  @PostMapping("/courses")
  @ResponseStatus(HttpStatus.CREATED)
  public CourseDetailResponse createCourse(@Valid @RequestBody CourseRequest request) {
    return courseAdminService.createCourse(request);
  }

  @Operation(summary = "과정 수정", description = "종료된 과정은 수정할 수 없다 (D-29).")
  @ApiResponse(responseCode = "200", description = "수정됨")
  @PutMapping("/courses/{courseId}")
  public CourseDetailResponse updateCourse(
      @PathVariable Long courseId, @Valid @RequestBody CourseRequest request) {
    return courseAdminService.updateCourse(courseId, request);
  }

  @Operation(summary = "과정 종료", description = "과정을 종료하고 아직 종료되지 않은 회차도 모두 종료한다 (D-10).")
  @ApiResponse(responseCode = "200", description = "종료됨")
  @PostMapping("/courses/{courseId}/close")
  public CourseDetailResponse closeCourse(@PathVariable Long courseId) {
    return courseAdminService.closeCourse(courseId);
  }

  @Operation(
      summary = "회차 등록",
      description = "모집 중 회차를 추가한다. 시작일은 오늘 이후여야 하고, 종료된 과정에는 추가할 수 없다 (D-29).")
  @ApiResponse(responseCode = "201", description = "등록됨")
  @PostMapping("/courses/{courseId}/sessions")
  @ResponseStatus(HttpStatus.CREATED)
  public SessionResponse addSession(
      @PathVariable Long courseId, @Valid @RequestBody SessionRequest request) {
    return courseAdminService.addSession(courseId, request);
  }

  @Operation(summary = "회차 신청 마감", description = "모집 중 → 신청 마감 (D-07).")
  @ApiResponse(responseCode = "200", description = "마감됨")
  @PostMapping("/sessions/{sessionId}/close-registration")
  public SessionResponse closeRegistration(@PathVariable Long sessionId) {
    return courseAdminService.closeRegistration(sessionId);
  }

  @Operation(summary = "회차 종료", description = "모집 중이나 신청 마감 회차를 종료한다. 신청 상태는 바꾸지 않는다 (D-09).")
  @ApiResponse(responseCode = "200", description = "종료됨")
  @PostMapping("/sessions/{sessionId}/end")
  public SessionResponse endSession(@PathVariable Long sessionId) {
    return courseAdminService.endSession(sessionId);
  }
}
