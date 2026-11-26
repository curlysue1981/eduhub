package com.example.eduhub.auth;

import com.example.eduhub.common.security.ProblemAccessDeniedHandler;
import com.example.eduhub.common.security.ProblemAuthenticationEntryPoint;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * 경로별 접근 규칙과 JWT 검증 설정 (NFR-03, D-44, D-48).
 *
 * <p>토큰 파싱은 Spring Security 리소스 서버가 하고, 직접 만든 필터는 없다. 규칙 순서는 설계명세 "접근 규칙" 표와 같다.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfig {

  /** 토큰 없이 접근할 수 있는 공개 경로. permitAll 규칙과 토큰 무시 판정이 같은 목록을 쓴다. */
  private static final RequestMatcher PUBLIC_PATHS =
      new OrRequestMatcher(
          PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/login"),
          PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/v1/courses"),
          PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/v1/courses/**"),
          PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/health"),
          PathPatternRequestMatcher.withDefaults().matcher("/v3/api-docs/**"),
          PathPatternRequestMatcher.withDefaults().matcher("/swagger-ui/**"),
          PathPatternRequestMatcher.withDefaults().matcher("/swagger-ui.html"));

  /**
   * @throws Exception HttpSecurity 구성 중 오류가 났을 때
   */
  @Bean
  public SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      ProblemAuthenticationEntryPoint entryPoint,
      ProblemAccessDeniedHandler accessDeniedHandler)
      throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(PUBLIC_PATHS)
                    .permitAll()
                    .requestMatchers("/api/v1/admin/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated())
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .bearerTokenResolver(publicPathIgnoringResolver())
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter()))
                    .authenticationEntryPoint(entryPoint)
                    .accessDeniedHandler(accessDeniedHandler))
        .exceptionHandling(
            e -> e.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler));
    return http.build();
  }

  /** 공개 경로에서는 Authorization 헤더의 토큰을 무시한다. 잘못된 토큰이 공개 API를 막지 않게 한다. */
  private BearerTokenResolver publicPathIgnoringResolver() {
    DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();
    return request -> PUBLIC_PATHS.matches(request) ? null : delegate.resolve(request);
  }

  /** {@code role} 클레임을 {@code ROLE_} 접두사 권한으로 바꾼다. */
  private JwtAuthenticationConverter roleConverter() {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(
        jwt -> {
          String role = jwt.getClaimAsString("role");
          return role == null ? List.of() : List.of(new SimpleGrantedAuthority("ROLE_" + role));
        });
    return converter;
  }
}
