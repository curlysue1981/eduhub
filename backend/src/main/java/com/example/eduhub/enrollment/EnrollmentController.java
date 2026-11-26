package com.example.eduhub.enrollment;

import com.example.eduhub.common.error.CodedProblemDetail;
import com.example.eduhub.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 수강 신청 API (FR-04, FR-05, FR-06). 신청자는 토큰의 사원이다 (NFR-03, D-32).
 *
 * <p>Controller는 Service만 호출한다. 정원 확인과 락은 {@link EnrollmentService}가 맡는다 (NFR-01).
 */
@Tag(name = "Enrollment", description = "수강 신청")
@RestController
@RequestMapping("/api/v1")
public class EnrollmentController {

  private final EnrollmentService enrollmentService;
  private final MyEnrollmentQueryService myEnrollmentQueryService;

  public EnrollmentController(
      EnrollmentService enrollmentService, MyEnrollmentQueryService myEnrollmentQueryService) {
    this.enrollmentService = enrollmentService;
    this.myEnrollmentQueryService = myEnrollmentQueryService;
  }

  @Operation(
      summary = "수강 신청",
      description =
          "정원이 남으면 확정(CONFIRMED), 정원이 찼고 대기 상한 안이면 대기(WAITING)로 등록하고 대기 순번(waitingNumber)을 준다 (D-05, D-35). "
              + "시작일 당일부터는 신청할 수 없다 (D-30).")
  @ApiResponse(responseCode = "201", description = "신청됨(확정 또는 대기)")
  @ApiResponse(
      responseCode = "400",
      description = "경로 변수 형식 오류",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "401",
      description = "토큰이 없거나 유효하지 않음",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "회차가 없음",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description =
          "신청할 수 없음. 응답의 code: SESSION_NOT_RECRUITING(모집 중 아님), "
              + "ENROLLMENT_PERIOD_OVER(신청 기간 지남), ALREADY_ENROLLED(이미 신청함), WAITLIST_FULL(정원과 대기 모두 참)",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @PostMapping("/sessions/{sessionId}/enrollments")
  @ResponseStatus(HttpStatus.CREATED)
  public EnrollmentResponse applyEnrollment(
      @PathVariable Long sessionId, @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
    return enrollmentService.apply(sessionId, CurrentUser.from(jwt).employeeId());
  }

  @Operation(
      summary = "수강 신청 조회",
      description = "본인 신청 하나를 조회한다. 대기 중이면 현재 대기 순번을 준다 (D-04, D-36).")
  @ApiResponse(responseCode = "200", description = "조회됨")
  @ApiResponse(
      responseCode = "400",
      description = "경로 변수 형식 오류",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "401",
      description = "토큰이 없거나 유효하지 않음",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "신청이 없거나 본인 신청이 아님",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/enrollments/{enrollmentId}")
  public EnrollmentResponse getEnrollment(
      @PathVariable Long enrollmentId, @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
    return enrollmentService.get(enrollmentId, CurrentUser.from(jwt).employeeId());
  }

  @Operation(
      summary = "수강 신청 취소",
      description =
          "본인의 확정·대기 신청을 취소한다(D-01). 회차 시작일 전날까지 가능(D-02). "
              + "확정을 취소하면 모집 중 회차에서 대기 1순위가 자동 확정된다(D-06, D-08). "
              + "응답의 waitingNumber는 null이다.")
  @ApiResponse(responseCode = "200", description = "취소됨")
  @ApiResponse(
      responseCode = "400",
      description = "경로 변수 형식 오류",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "401",
      description = "토큰이 없거나 유효하지 않음",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "신청이 없거나 본인 신청이 아님",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "취소할 수 없음. 응답의 code: NOT_CANCELLABLE(이미 취소·수료), CANCEL_PERIOD_OVER(취소 기간 지남)",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @PostMapping("/enrollments/{enrollmentId}/cancel")
  public EnrollmentResponse cancelEnrollment(
      @PathVariable Long enrollmentId, @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
    return enrollmentService.cancel(enrollmentId, CurrentUser.from(jwt).employeeId());
  }

  @Operation(
      summary = "내 신청 내역",
      description =
          "토큰의 사원 본인의 신청(확정·대기·취소·수료)을 최근 신청순으로 전부 준다. 페이지는 없다 (D-53, D-54). "
              + "대기이면 waitingNumber에 현재 순번을 주고(D-34), cancellable은 확정·대기이고 회차 시작일이 오늘 이후일 때 true다 (D-55).")
  @ApiResponse(
      responseCode = "200",
      description = "조회됨(없으면 빈 배열)",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = MyEnrollmentResponse.class))))
  @ApiResponse(
      responseCode = "400",
      description = "status 값이 올바르지 않음",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "401",
      description = "토큰이 없거나 유효하지 않음",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @GetMapping("/me/enrollments")
  public List<MyEnrollmentResponse> getMyEnrollments(
      @Parameter(description = "신청 상태 필터(CONFIRMED, WAITING, CANCELLED, COMPLETED). 생략하면 전체")
          @RequestParam(required = false)
          EnrollmentStatus status,
      @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
    return myEnrollmentQueryService.find(CurrentUser.from(jwt).employeeId(), status);
  }
}
