package com.example.eduhub.common.security;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 토큰에서 얻은 현재 사용자 (NFR-03, D-32, D-49).
 *
 * <p>도메인 패키지는 사용자를 이 타입으로만 받는다. {@code employeeId}는 토큰의 {@code sub}이고 신청의 사원 ID다.
 */
public record CurrentUser(Long employeeId, String employeeNo, String name, String role) {

  private static final String ADMIN = "ADMIN";

  /**
   * 토큰의 클레임으로 현재 사용자를 만든다.
   *
   * @throws IllegalStateException {@code sub}가 없거나 숫자가 아닐 때
   */
  public static CurrentUser from(Jwt jwt) {
    String subject = jwt.getSubject();
    long id;
    try {
      id = Long.parseLong(subject);
    } catch (NumberFormatException e) {
      throw new IllegalStateException("토큰의 sub가 사원 ID(숫자)가 아닙니다.");
    }
    return new CurrentUser(
        id,
        jwt.getClaimAsString("employeeNo"),
        jwt.getClaimAsString("name"),
        jwt.getClaimAsString("role"));
  }

  public boolean isAdmin() {
    return ADMIN.equals(role);
  }
}
