package com.example.eduhub.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;

/** 컨트롤러 테스트용 토큰 도우미. 실제 서명 없이 {@code jwt()}로 인증된 사용자를 만든다 (NFR-03). */
public final class TestAuth {

  private TestAuth() {}

  public static JwtRequestPostProcessor employee(long id) {
    return token(id, "EMPLOYEE");
  }

  public static JwtRequestPostProcessor admin(long id) {
    return token(id, "ADMIN");
  }

  private static JwtRequestPostProcessor token(long id, String role) {
    return jwt()
        .jwt(
            j ->
                j.subject(String.valueOf(id))
                    .claim("role", role)
                    .claim("employeeNo", "T" + id)
                    .claim("name", "테스트" + id))
        .authorities(new SimpleGrantedAuthority("ROLE_" + role));
  }
}
