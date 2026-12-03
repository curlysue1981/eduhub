package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;

/** JwtConfig의 비밀키 길이 검사(D-46)와 HS256 서명·검증 왕복(D-44)을 확인한다. 키는 테스트 안에서 임의로 만든다. */
class JwtConfigTest {

  private static String randomSecret() {
    byte[] bytes = new byte[48];
    new SecureRandom().nextBytes(bytes);
    return Base64.getEncoder().encodeToString(bytes);
  }

  @Test
  void constructor_notBase64_throwsIllegalState() {
    assertThatThrownBy(() -> new JwtConfig("not base64 secret!"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("EDUHUB_JWT_SECRET이 올바른 Base64가 아닙니다.");
  }

  @Test
  void constructor_decodedShorterThan32Bytes_throwsIllegalState() {
    String secret31Bytes = Base64.getEncoder().encodeToString(new byte[31]);
    assertThatThrownBy(() -> new JwtConfig(secret31Bytes))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("EDUHUB_JWT_SECRET은 32바이트 이상이어야 합니다.");
  }

  @Test
  void constructor_decoded32Bytes_accepted() {
    String secret32Bytes = Base64.getEncoder().encodeToString(new byte[32]);
    assertThat(new JwtConfig(secret32Bytes).jwtDecoder()).isNotNull();
  }

  @Test
  void constructor_longPlainTextSecret_rejected() {
    // 예전 방식(문자열 그대로)의 긴 값은 Base64 문자가 아니면 거부된다
    assertThatThrownBy(() -> new JwtConfig("this-is-a-plain-text-secret-longer-than-32-bytes!"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("EDUHUB_JWT_SECRET이 올바른 Base64가 아닙니다.");
  }

  @Test
  void encodeThenDecode_roundTrip() {
    JwtConfig config = new JwtConfig(randomSecret());
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("eduhub")
            .subject("5")
            .claim("role", "ADMIN")
            .issuedAt(now)
            .expiresAt(now.plusSeconds(60))
            .build();

    String token =
        config
            .jwtEncoder()
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    Jwt decoded = config.jwtDecoder().decode(token);

    assertThat(decoded.getSubject()).isEqualTo("5");
    assertThat(decoded.getClaimAsString("role")).isEqualTo("ADMIN");
  }

  private static String encode(JwtConfig config, JwtClaimsSet claims) {
    return config
        .jwtEncoder()
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  @Test
  void decode_otherIssuer_rejected() {
    JwtConfig config = new JwtConfig(randomSecret());
    Instant now = Instant.now();
    String token =
        encode(
            config,
            JwtClaimsSet.builder()
                .issuer("other")
                .subject("5")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build());

    assertThatThrownBy(() -> config.jwtDecoder().decode(token))
        .isInstanceOf(JwtValidationException.class);
  }

  @Test
  void decode_noExp_rejected() {
    JwtConfig config = new JwtConfig(randomSecret());
    String token =
        encode(
            config,
            JwtClaimsSet.builder().issuer("eduhub").subject("5").issuedAt(Instant.now()).build());

    assertThatThrownBy(() -> config.jwtDecoder().decode(token))
        .isInstanceOf(JwtValidationException.class);
  }
}
