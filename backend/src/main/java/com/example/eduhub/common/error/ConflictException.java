package com.example.eduhub.common.error;

/**
 * 요청이 자원의 현재 상태와 맞지 않을 때 던진다(예: 종료된 과정 수정). {@link GlobalExceptionHandler}가 409로 바꾼다.
 *
 * <p>클라이언트가 원인을 구분해야 하면 {@code code}를 함께 준다. 응답의 ProblemDetail에 {@code code} 속성으로 실린다.
 */
public class ConflictException extends RuntimeException {

  private final String code;

  public ConflictException(String message) {
    this(null, message);
  }

  public ConflictException(String code, String message) {
    super(message);
    this.code = code;
  }

  /** 오류 코드. 없으면 null. */
  public String getCode() {
    return code;
  }
}
