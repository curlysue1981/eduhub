package com.example.eduhub.common.error;

/** 요청이 자원의 현재 상태와 맞지 않을 때 던진다(예: 종료된 과정 수정). {@link GlobalExceptionHandler}가 409로 바꾼다. */
public class ConflictException extends RuntimeException {

  public ConflictException(String message) {
    super(message);
  }
}
