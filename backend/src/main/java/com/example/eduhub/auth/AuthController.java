package com.example.eduhub.auth;

import com.example.eduhub.common.error.CodedProblemDetail;
import com.example.eduhub.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인과 현재 사용자 API (NFR-03, D-44, D-47). */
@Tag(name = "Auth", description = "로그인과 현재 사용자")
@RestController
@RequestMapping("/api/v1")
public class AuthController {

  private final AuthService authService;

  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  @Operation(
      summary = "로그인",
      description = "사번과 비밀번호로 로그인하고 Bearer 액세스 토큰을 받는다. 사번이 없든 비밀번호가 틀리든 같은 401(LOGIN_FAILED)이다.")
  @SecurityRequirements()
  @ApiResponse(responseCode = "200", description = "로그인 성공")
  @ApiResponse(
      responseCode = "400",
      description = "요청 값 오류",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "401",
      description = "로그인 실패(code=LOGIN_FAILED)",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @PostMapping("/auth/login")
  public LoginResponse login(@Valid @RequestBody LoginRequest request) {
    return authService.login(request);
  }

  @Operation(summary = "현재 사용자 조회", description = "토큰의 클레임에서 현재 사용자를 돌려준다(DB 조회 없음).")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @ApiResponse(
      responseCode = "401",
      description = "토큰 없음·위조·만료(code=UNAUTHORIZED)",
      content =
          @Content(
              mediaType = "application/problem+json",
              schema = @Schema(implementation = CodedProblemDetail.class)))
  @GetMapping("/me")
  public UserResponse me(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
    return UserResponse.from(CurrentUser.from(jwt));
  }
}
