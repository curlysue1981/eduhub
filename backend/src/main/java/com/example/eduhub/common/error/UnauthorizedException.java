package com.example.eduhub.common.error;

/**
 * 인증에 실패했을 때 컨트롤러 단계에서 던진다(예: 로그인 실패, D-45). {@link GlobalExceptionHandler}가 401로 바꾼다.
 *
 * <p>토큰 검증 실패 같은 필터 단계 401은 {@code ProblemAuthenticationEntryPoint}가 맡는다. 응답의 ProblemDetail에 {@code
 * code} 속성으로 사유 코드가 실린다.
 */
public abstract class UnauthorizedException extends RuntimeException {

  private final String code;

  protected UnauthorizedException(String code, String message) {
    super(message);
    this.code = code;
  }

  /** 오류 코드. */
  public String getCode() {
    return code;
  }
}
