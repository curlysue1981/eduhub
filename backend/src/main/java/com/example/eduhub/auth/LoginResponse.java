package com.example.eduhub.auth;

/** 로그인 응답 (NFR-03, D-44). {@code expiresIn}은 초 단위다. */
public record LoginResponse(
    String accessToken, String tokenType, long expiresIn, UserResponse user) {

  static final String BEARER = "Bearer";

  public static LoginResponse of(String accessToken, long expiresIn, UserResponse user) {
    return new LoginResponse(accessToken, BEARER, expiresIn, user);
  }
}
