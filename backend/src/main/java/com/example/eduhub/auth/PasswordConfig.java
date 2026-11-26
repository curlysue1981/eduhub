package com.example.eduhub.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 비밀번호 해시 빈 (NFR-03, D-45). 웹과 무관하므로 웹이 아닌 컨텍스트에서도 등록된다. 웹 조건이 붙은 {@code SecurityConfig}와 분리했다. */
@Configuration
public class PasswordConfig {

  @Bean
  public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }
}
