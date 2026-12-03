package com.example.eduhub.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * JWT 서명·검증 빈 (NFR-03, D-44, D-46).
 *
 * <p>HS256 공유 비밀키만 쓴다. 비밀키는 {@code EDUHUB_JWT_SECRET}(Base64)를 디코드한 값이다. 올바른 Base64가 아니거나 디코드 결과가
 * 32바이트 미만이면 애플리케이션이 뜨지 않는다.
 */
@Configuration
public class JwtConfig {

  private static final int MIN_SECRET_BYTES = 32;

  private final SecretKey key;

  /**
   * @param secret 서명용 비밀키를 Base64로 인코딩한 문자열(디코드 결과 32바이트 이상)
   * @throws IllegalStateException 올바른 Base64가 아니거나 디코드 결과가 32바이트 미만일 때
   */
  public JwtConfig(@Value("${eduhub.jwt.secret}") String secret) {
    byte[] bytes;
    try {
      bytes = Base64.getDecoder().decode(secret.strip());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("EDUHUB_JWT_SECRET이 올바른 Base64가 아닙니다.", e);
    }
    if (bytes.length < MIN_SECRET_BYTES) {
      throw new IllegalStateException("EDUHUB_JWT_SECRET은 32바이트 이상이어야 합니다.");
    }
    this.key = new SecretKeySpec(bytes, "HmacSHA256");
  }

  @Bean
  public JwtEncoder jwtEncoder() {
    return new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  @Bean
  public JwtDecoder jwtDecoder() {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(TokenService.ISSUER),
            new JwtClaimValidator<Object>(JwtClaimNames.EXP, exp -> exp != null)));
    return decoder;
  }
}
