package com.example.eduhub.common.error;

/** 요청한 자원이 없을 때 던진다. {@link GlobalExceptionHandler}가 404로 바꾼다. 도메인별로 상속해 쓴다. */
public abstract class NotFoundException extends RuntimeException {

  protected NotFoundException(String message) {
    super(message);
  }
}
