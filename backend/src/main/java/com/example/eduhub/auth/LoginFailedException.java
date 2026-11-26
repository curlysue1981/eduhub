package com.example.eduhub.auth;

import com.example.eduhub.common.error.UnauthorizedException;

/** 로그인에 실패했을 때 던진다. 사번이 없든 비밀번호가 틀리든 같은 메시지·코드다 (D-45). 401 {@code LOGIN_FAILED}. */
public class LoginFailedException extends UnauthorizedException {

  public static final String CODE = "LOGIN_FAILED";

  public LoginFailedException() {
    super(CODE, "사번 또는 비밀번호가 올바르지 않습니다.");
  }
}
