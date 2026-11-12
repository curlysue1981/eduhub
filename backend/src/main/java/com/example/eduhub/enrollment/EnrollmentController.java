package com.example.eduhub.enrollment;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 수강 신청 API (FR-04). 인증(D-16)이 생기기 전까지 신청자는 {@code X-Employee-Id} 헤더로 받는다 (D-32).
 *
 * <p>Controller는 Service만 호출한다. 정원 확인과 락은 {@link EnrollmentService}가 맡는다 (NFR-01).
 */
@Tag(name = "Enrollment", description = "수강 신청")
@RestController
@RequestMapping("/api/v1/sessions")
public class EnrollmentController {

  private final EnrollmentService enrollmentService;

  public EnrollmentController(EnrollmentService enrollmentService) {
    this.enrollmentService = enrollmentService;
  }

  // TODO(NFR-03): D-16 인증 구현 시 X-Employee-Id 대신 로그인 사용자로 바꾼다 (D-32).
  // X-Employee-Id는 누구나 위조할 수 있는 임시 헤더다. 운영 배포 금지.
  @Operation(
      summary = "수강 신청",
      description = "회차에 신청한다. 정원이 남으면 확정(CONFIRMED)으로 등록한다. 시작일 당일부터는 신청할 수 없다 (D-30).")
  @ApiResponse(responseCode = "201", description = "신청됨")
  @ApiResponse(
      responseCode = "400",
      description = "X-Employee-Id 헤더가 없거나 숫자가 아니거나 0 이하",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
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
              + "ENROLLMENT_PERIOD_OVER(신청 기간 지남), ALREADY_ENROLLED(이미 신청함), SESSION_FULL(정원 참)",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{sessionId}/enrollments")
  @ResponseStatus(HttpStatus.CREATED)
  public EnrollmentResponse applyEnrollment(
      @PathVariable Long sessionId,
      @Parameter(
              in = ParameterIn.HEADER,
              description = "임시 사원 ID. 1 이상. 위조 가능한 임시 헤더(D-32)이므로 운영 배포 금지")
          @RequestHeader("X-Employee-Id")
          @Positive
          Long employeeId) {
    return enrollmentService.apply(sessionId, employeeId);
  }
}
