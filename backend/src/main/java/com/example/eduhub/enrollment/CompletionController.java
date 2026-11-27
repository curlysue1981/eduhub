package com.example.eduhub.enrollment;

import com.example.eduhub.common.error.CodedProblemDetail;
import com.example.eduhub.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 수료 처리·수료 취소 API (FR-08, D-13, D-14, D-56, D-57). {@code /api/v1/admin/**}이라 ADMIN만 호출할 수 있다
 * (D-27, D-48).
 *
 * <p>Controller는 {@link CompletionService}만 호출한다. 요청 검증(@Valid)으로 빈 목록·500명 초과를 먼저 400으로 막는다
 * (D-59).
 */
@Tag(name = "CourseAdmin", description = "관리자 과정·회차 등록, 수정, 종료")
@RestController
@RequestMapping("/api/v1/admin/sessions/{sessionId}/completions")
@ApiResponse(
    responseCode = "400",
    description = "요청 값 오류(빈 목록, 500명 초과, 0 이하 ID)",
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
@ApiResponse(
    responseCode = "409",
    description =
        "처리할 수 없는 회차. 응답의 code: SESSION_NOT_ENDED(종료되지 않음, D-13), "
            + "SESSION_NOT_STARTED(시작일 전에 종료된 폐강 회차, D-57)",
    content =
        @Content(
            mediaType = "application/problem+json",
            schema = @Schema(implementation = CodedProblemDetail.class)))
public class CompletionController {

  private final CompletionService completionService;

  public CompletionController(CompletionService completionService) {
    this.completionService = completionService;
  }

  @Operation(
      summary = "수료 처리",
      description =
          "종료된 회차의 확정자를 수료(COMPLETED)로 바꾼다. 되는 사람만 처리하고 안 된 사람은 사유와 함께 돌려준다(부분 성공, D-56). "
              + "사유: ALREADY_COMPLETED, WAITING, CANCELLED, NOT_ENROLLED. 한 번에 최대 500명이다 (D-59).")
  @ApiResponse(responseCode = "200", description = "처리됨(processed 처리한 사원, failed 못 한 사원과 사유)")
  @PostMapping
  public CompletionResult complete(
      @PathVariable Long sessionId,
      @Valid @RequestBody CompletionRequest request,
      @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
    return completionService.complete(
        sessionId, request.employeeIds(), CurrentUser.from(jwt).employeeId());
  }

  @Operation(
      summary = "수료 취소",
      description =
          "수료(COMPLETED)를 확정(CONFIRMED)으로 되돌린다 (D-14). 부분 성공이다 (D-56). "
              + "사유: NOT_COMPLETED(확정 상태), WAITING, CANCELLED, NOT_ENROLLED. 회차 조건은 수료 처리와 같다 (D-57).")
  @ApiResponse(responseCode = "200", description = "처리됨(processed 처리한 사원, failed 못 한 사원과 사유)")
  @PostMapping("/cancel")
  public CompletionResult revertCompletion(
      @PathVariable Long sessionId,
      @Valid @RequestBody CompletionRequest request,
      @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
    return completionService.revertCompletion(
        sessionId, request.employeeIds(), CurrentUser.from(jwt).employeeId());
  }
}
