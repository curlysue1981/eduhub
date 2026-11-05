package com.example.eduhub.common.error;

/** 요청 값이 허용 범위를 벗어났을 때 던진다. {@link GlobalExceptionHandler}가 400으로 바꾼다. */
public class BadRequestException extends RuntimeException {

  public BadRequestException(String message) {
    super(message);
  }
}
