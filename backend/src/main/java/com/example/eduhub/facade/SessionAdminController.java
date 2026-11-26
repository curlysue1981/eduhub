package com.example.eduhub.facade;

import com.example.eduhub.common.error.CodedProblemDetail;
import com.example.eduhub.course.SessionRequest;
import com.example.eduhub.course.SessionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 회차 수정 API (FR-03, FR-05). 회차 수정은 신청 수를 알아야 해서 course가 아닌 facade에 둔다(D-37). 인증(D-16)이 생기기 전까지
 * 권한 검사를 하지 않는다 (D-27).
 *
 * <p>400(요청 값 오류), 404(회차 없음), 409(상태 충돌, 정원 축소 불가) 오류를 ProblemDetail로 돌려줄 수 있다.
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
public class SessionAdminController {

  private final SessionAdminFacade sessionAdminFacade;

  public SessionAdminController(SessionAdminFacade sessionAdminFacade) {
    this.sessionAdminFacade = sessionAdminFacade;
  }

  @Operation(
      summary = "회차 수정",
      description =
          "시작일, 장소, 정원을 바꾼다. 종료된 회차는 수정할 수 없고, 시작일을 바꾸면 오늘 이후여야 한다 (D-29). "
              + "정원을 줄이면 확정 수와 대기 수가 새 정원·새 대기 상한 안이어야 한다 (D-12). "
              + "정원을 늘리면 모집 중 회차에서 대기자를 순서대로 자동 승급한다(D-11).")
  @ApiResponse(responseCode = "200", description = "수정됨")
  @ApiResponse(
      responseCode = "409",
      description = "현재 상태에서 할 수 없는 작업. 종료된 회차 수정 또는 정원 축소 불가(code CAPACITY_TOO_SMALL, D-12)",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @PutMapping("/sessions/{sessionId}")
  public SessionResponse updateSession(
      @PathVariable Long sessionId, @Valid @RequestBody SessionRequest request) {
    return sessionAdminFacade.updateSession(sessionId, request);
  }
}
