package com.example.eduhub.support;

import com.example.eduhub.auth.SecurityConfig;
import com.example.eduhub.common.security.ProblemAccessDeniedHandler;
import com.example.eduhub.common.security.ProblemAuthenticationEntryPoint;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * {@code @WebMvcTest}에 실제 접근 규칙(SecurityConfig)과 401·403 핸들러를 붙인다 (NFR-03).
 *
 * <p>{@code JwtConfig}는 가져오지 않으므로 비밀키 없이 돈다. {@code jwt()} 토큰은 디코더를 거치지 않아 디코더는 껍데기다.
 */
@TestConfiguration
@Import({
  SecurityConfig.class,
  ProblemAuthenticationEntryPoint.class,
  ProblemAccessDeniedHandler.class
})
public class WebMvcSecurityTestConfig {

  @Bean
  JwtDecoder jwtDecoder() {
    return Mockito.mock(JwtDecoder.class);
  }
}
