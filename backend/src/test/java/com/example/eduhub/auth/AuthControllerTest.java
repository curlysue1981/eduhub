package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.ThreadLocalRandom;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 실제 SecurityConfig·JwtConfig로 로그인과 /me, 401 형식을 확인한다 (NFR-03, D-44, D-45). 테스트 데이터는 롤백된다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthControllerTest {

  private static final String PASSWORD = "pw-" + ThreadLocalRandom.current().nextInt(1_000_000);

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private EmployeeRepository employeeRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JwtEncoder jwtEncoder;

  private static String uniqueNo() {
    return "T" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
  }

  private Employee saveEmployee(String no) {
    return employeeRepository.saveAndFlush(
        Employee.create(
            no,
            "김사원",
            passwordEncoder.encode(PASSWORD),
            EmployeeRole.EMPLOYEE,
            LocalDateTime.now()));
  }

  private static String loginBody(String no, String password) {
    return "{\"employeeNo\":\"" + no + "\",\"password\":\"" + password + "\"}";
  }

  @Test
  void login_thenMe_returnsSameUser() throws Exception {
    String no = uniqueNo();
    Employee saved = saveEmployee(no);

    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(no, PASSWORD)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.expiresIn").value(3600))
            .andExpect(jsonPath("$.user.employeeNo").value(no))
            .andExpect(jsonPath("$.user.role").value("EMPLOYEE"))
            .andReturn();
    JsonNode body = objectMapper.readTree(login.getResponse().getContentAsString());
    String token = body.get("accessToken").asText();

    mockMvc
        .perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.employeeId").value(saved.getId()))
        .andExpect(jsonPath("$.employeeNo").value(no))
        .andExpect(jsonPath("$.name").value("김사원"))
        .andExpect(jsonPath("$.role").value("EMPLOYEE"));
  }

  @Test
  void login_wrongPassword_401LoginFailed() throws Exception {
    String no = uniqueNo();
    saveEmployee(no);

    mockMvc
        .perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(no, "wrong")))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
        .andExpect(jsonPath("$.detail").value("사번 또는 비밀번호가 올바르지 않습니다."));
  }

  @Test
  void login_unknownEmployeeNo_401LoginFailed() throws Exception {
    String no = uniqueNo();
    saveEmployee(no);

    String wrongPassword =
        mockMvc
            .perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(no, "wrong")))
            .andExpect(status().isUnauthorized())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String unknownNo =
        mockMvc
            .perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(uniqueNo(), PASSWORD)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    JsonNode a = objectMapper.readTree(wrongPassword);
    JsonNode b = objectMapper.readTree(unknownNo);
    for (String key : new String[] {"status", "code", "detail", "title", "type"}) {
      assertThat(b.get(key)).as(key).isEqualTo(a.get(key));
    }
  }

  @Test
  void login_blankEmployeeNo_400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody("", PASSWORD)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void me_noToken_401() throws Exception {
    mockMvc
        .perform(get("/api/v1/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().exists("WWW-Authenticate"))
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  @Test
  void me_forgedToken_401() throws Exception {
    mockMvc
        .perform(get("/api/v1/me").header("Authorization", "Bearer abc.def.ghi"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  @Test
  void me_expiredToken_401() throws Exception {
    Employee saved = saveEmployee(uniqueNo());
    Clock twoHoursAgo = Clock.fixed(Instant.now().minusSeconds(2 * 3600), ZoneId.of("Asia/Seoul"));
    String expired = new TokenService(jwtEncoder, twoHoursAgo, 60).issue(saved);
    assertThat(expired).isNotBlank();

    mockMvc
        .perform(get("/api/v1/me").header("Authorization", "Bearer " + expired))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  private String loginToken(String no) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(no, PASSWORD)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).get("accessToken").asText();
  }

  private Employee saveEmployee(String no, EmployeeRole role) {
    return employeeRepository.saveAndFlush(
        Employee.create(no, "관리자", passwordEncoder.encode(PASSWORD), role, LocalDateTime.now()));
  }

  @Test
  void adminApi_realAdminToken_200() throws Exception {
    String no = uniqueNo();
    saveEmployee(no, EmployeeRole.ADMIN);

    mockMvc
        .perform(get("/api/v1/admin/courses").header("Authorization", "Bearer " + loginToken(no)))
        .andExpect(status().isOk());
  }

  @Test
  void adminApi_realEmployeeToken_403() throws Exception {
    String no = uniqueNo();
    saveEmployee(no);

    mockMvc
        .perform(get("/api/v1/admin/courses").header("Authorization", "Bearer " + loginToken(no)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void me_tokenSignedWithOtherKey_401() throws Exception {
    byte[] other = new byte[32];
    new SecureRandom().nextBytes(other);
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("eduhub")
            .subject("1")
            .claim("role", "ADMIN")
            .issuedAt(now)
            .expiresAt(now.plusSeconds(600))
            .build();
    String token =
        new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(other, "HmacSHA256")))
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();

    mockMvc
        .perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  @Test
  void forgedToken_onPublicCourses_200() throws Exception {
    mockMvc
        .perform(get("/api/v1/courses").header("Authorization", "Bearer abc.def.ghi"))
        .andExpect(status().isOk());
  }

  @Test
  void forgedToken_onLogin_200() throws Exception {
    String no = uniqueNo();
    saveEmployee(no);

    mockMvc
        .perform(
            post("/api/v1/auth/login")
                .header("Authorization", "Bearer abc.def.ghi")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(no, PASSWORD)))
        .andExpect(status().isOk());
  }

  @Test
  void forgedToken_onMe_stillRejected401() throws Exception {
    mockMvc
        .perform(get("/api/v1/me").header("Authorization", "Bearer abc.def.ghi"))
        .andExpect(status().isUnauthorized());
  }
}
