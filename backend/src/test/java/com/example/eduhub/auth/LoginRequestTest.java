package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** LoginRequest.toString이 비밀번호를 노출하지 않는지 확인한다. */
class LoginRequestTest {

  @Test
  void toString_masksPassword() {
    String text = new LoginRequest("E1001", "secret-pw").toString();

    assertThat(text).contains("E1001").contains("password=***").doesNotContain("secret-pw");
  }
}
