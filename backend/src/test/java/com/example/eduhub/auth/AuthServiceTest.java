package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 실제 DB(D-24)와 실제 JwtEncoder로 로그인 성공·실패를 확인한다 (NFR-03, D-45). 테스트 데이터는 롤백된다. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthServiceTest {

  private static final String PASSWORD = "pw-" + ThreadLocalRandom.current().nextInt(1_000_000);

  @Autowired private AuthService authService;
  @Autowired private EmployeeRepository employeeRepository;
  @Autowired private PasswordEncoder passwordEncoder;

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

  @Test
  void login_correct_returnsTokenAndUser() {
    String no = uniqueNo();
    Employee saved = saveEmployee(no);

    LoginResponse response = authService.login(new LoginRequest(no, PASSWORD));

    assertThat(response.accessToken()).isNotBlank();
    assertThat(response.tokenType()).isEqualTo("Bearer");
    assertThat(response.expiresIn()).isEqualTo(3600);
    assertThat(response.user().employeeId()).isEqualTo(saved.getId());
    assertThat(response.user().employeeNo()).isEqualTo(no);
    assertThat(response.user().name()).isEqualTo("김사원");
    assertThat(response.user().role()).isEqualTo("EMPLOYEE");
  }

  @Test
  void login_wrongPassword_throwsLoginFailed() {
    String no = uniqueNo();
    saveEmployee(no);

    assertThatThrownBy(() -> authService.login(new LoginRequest(no, "wrong")))
        .isInstanceOf(LoginFailedException.class)
        .hasMessage("사번 또는 비밀번호가 올바르지 않습니다.");
  }

  @Test
  void login_unknownEmployeeNo_throwsLoginFailed() {
    assertThatThrownBy(() -> authService.login(new LoginRequest(uniqueNo(), PASSWORD)))
        .isInstanceOf(LoginFailedException.class)
        .hasMessage("사번 또는 비밀번호가 올바르지 않습니다.");
  }
}
