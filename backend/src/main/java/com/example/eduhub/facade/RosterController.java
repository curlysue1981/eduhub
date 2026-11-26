package com.example.eduhub.facade;

import com.example.eduhub.common.error.CodedProblemDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 회차 명단 API (FR-08, D-58). 사원 정보(auth)를 합치므로 facade에 둔다. {@code /api/v1/admin/**}이라 ADMIN만 호출할
 * 수 있다 (D-27, D-48).
 */
@Tag(name = "CourseAdmin", description = "관리자 과정·회차 등록, 수정, 종료")
@RestController
@RequestMapping("/api/v1/admin/sessions/{sessionId}/roster")
@ApiResponse(
    responseCode = "400",
    description = "경로 변수 형식 오류",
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
public class RosterController {

  private final RosterFacade rosterFacade;

  public RosterController(RosterFacade rosterFacade) {
    this.rosterFacade = rosterFacade;
  }

  @Operation(
      summary = "회차 명단",
      description =
          "회차의 확정·수료자(enrolled, 신청순)와 대기자(waiting, 대기 순번 순)를 사번·이름과 함께 준다. 취소 신청은 넣지 않는다. "
              + "completionAvailable이 true일 때만 수료 처리할 수 있다 (D-13, D-57).")
  @ApiResponse(responseCode = "200", description = "조회됨")
  @GetMapping
  public RosterResponse getRoster(@PathVariable Long sessionId) {
    return rosterFacade.roster(sessionId);
  }
}
