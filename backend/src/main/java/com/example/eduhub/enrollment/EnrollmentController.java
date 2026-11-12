package com.example.eduhub.enrollment;

import com.example.eduhub.common.error.CodedProblemDetail;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 수강 신청 API (FR-04, FR-05, FR-06). 인증(D-16)이 생기기 전까지 신청자는 {@code X-Employee-Id} 헤더로 받는다 (D-32).
 *
 * <p>Controller는 Service만 호출한다. 정원 확인과 락은 {@link EnrollmentService}가 맡는다 (NFR-01).
 */
@Tag(name = "Enrollment", description = "수강 신청")
@RestController
@RequestMapping("/api/v1")
public class EnrollmentController {

  private final EnrollmentService enrollmentService;

  public EnrollmentController(EnrollmentService enrollmentService) {
    this.enrollmentService = enrollmentService;
  }

  // TODO(NFR-03): D-16 인증 구현 시 X-Employee-Id 대신 로그인 사용자로 바꾼다 (D-32).
  // X-Employee-Id는 누구나 위조할 수 있는 임시 헤더다. 운영 배포 금지.
  @Operation(
      summary = "수강 신청",
      description =
          "정원이 남으면 확정(CONFIRMED), 정원이 찼고 대기 상한 안이면 대기(WAITING)로 등록하고 대기 순번(waitingNumber)을 준다 (D-05, D-35). "
              + "시작일 당일부터는 신청할 수 없다 (D-30).")
  @ApiResponse(responseCode = "201", description = "신청됨(확정 또는 대기)")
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
              + "ENROLLMENT_PERIOD_OVER(신청 기간 지남), ALREADY_ENROLLED(이미 신청함), WAITLIST_FULL(정원과 대기 모두 참)",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @PostMapping("/sessions/{sessionId}/enrollments")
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

  // TODO(NFR-03): D-16 인증 구현 시 X-Employee-Id 대신 로그인 사용자로 바꾼다 (D-32).
  // X-Employee-Id는 누구나 위조할 수 있는 임시 헤더다. 운영 배포 금지.
  @Operation(
      summary = "수강 신청 조회",
      description = "본인 신청 하나를 조회한다. 대기 중이면 현재 대기 순번을 준다 (D-04, D-36).")
  @ApiResponse(responseCode = "200", description = "조회됨")
  @ApiResponse(
      responseCode = "400",
      description = "X-Employee-Id 헤더가 없거나 숫자가 아니거나 0 이하",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "신청이 없거나 본인 신청이 아님",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/enrollments/{enrollmentId}")
  public EnrollmentResponse getEnrollment(
      @PathVariable Long enrollmentId,
      @Parameter(
              in = ParameterIn.HEADER,
              description = "임시 사원 ID. 1 이상. 위조 가능한 임시 헤더(D-32)이므로 운영 배포 금지")
          @RequestHeader("X-Employee-Id")
          @Positive
          Long employeeId) {
    return enrollmentService.get(enrollmentId, employeeId);
  }

  // TODO(NFR-03): D-16 인증 구현 시 X-Employee-Id 대신 로그인 사용자로 바꾼다 (D-32).
  // X-Employee-Id는 누구나 위조할 수 있는 임시 헤더다. 운영 배포 금지.
  @Operation(
      summary = "수강 신청 취소",
      description =
          "본인의 확정·대기 신청을 취소한다(D-01). 회차 시작일 전날까지 가능(D-02). "
              + "확정을 취소하면 모집 중 회차에서 대기 1순위가 자동 확정된다(D-06, D-08). "
              + "응답의 waitingNumber는 null이다.")
  @ApiResponse(responseCode = "200", description = "취소됨")
  @ApiResponse(
      responseCode = "400",
      description = "X-Employee-Id 헤더가 없거나 숫자가 아니거나 0 이하",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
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
      @PathVariable Long enrollmentId,
      @Parameter(
              in = ParameterIn.HEADER,
              description = "임시 사원 ID. 1 이상. 위조 가능한 임시 헤더(D-32)이므로 운영 배포 금지")
          @RequestHeader("X-Employee-Id")
          @Positive
          Long employeeId) {
    return enrollmentService.cancel(enrollmentId, employeeId);
  }
}
