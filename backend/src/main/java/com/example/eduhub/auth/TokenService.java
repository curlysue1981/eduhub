package com.example.eduhub.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** 로그인한 사원의 JWT를 발급한다 (NFR-03, D-44). HS256, 시각은 {@code Clock}에서 얻는다. */
@Service
public class TokenService {

  static final String ISSUER = "eduhub";

  private final JwtEncoder jwtEncoder;
  private final Clock clock;
  private final long ttlMinutes;

  public TokenService(
      JwtEncoder jwtEncoder, Clock clock, @Value("${eduhub.jwt.ttl-minutes:60}") long ttlMinutes) {
    this.jwtEncoder = jwtEncoder;
    this.clock = clock;
    this.ttlMinutes = ttlMinutes;
  }

  /** 사원의 액세스 토큰을 발급한다. {@code sub}는 사원 ID다 (D-49). */
  public String issue(Employee employee) {
    Instant now = Instant.now(clock);
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(ISSUER)
            .subject(String.valueOf(employee.getId()))
            .claim("employeeNo", employee.getEmployeeNo())
            .claim("name", employee.getName())
            .claim("role", employee.getRole().name())
            .issuedAt(now)
            .expiresAt(now.plus(Duration.ofMinutes(ttlMinutes)))
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
  }

  /** 토큰 유효 시간(초). 로그인 응답의 {@code expiresIn}이다. */
  public long ttlSeconds() {
    return Duration.ofMinutes(ttlMinutes).toSeconds();
  }
}
