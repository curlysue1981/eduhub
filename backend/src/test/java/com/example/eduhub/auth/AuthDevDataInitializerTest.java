package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/** 개발용 계정이 스키마 제약을 통과해 저장되는지 확인한다. 실제 DB(D-24), 롤백. dev 빈이라 직접 만들어 호출한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class AuthDevDataInitializerTest {

  private static final List<String> NOS = List.of("E1001", "E1002", "A0001");

  @Autowired private EmployeeRepository employeeRepository;

  private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

  @Test
  void seed_createsThreeAccounts_withEncodedPassword() {
    // 공유 DB 상태와 무관하게 하려고 (롤백되는) 이 트랜잭션 안에서 세 사번을 먼저 지운다
    NOS.forEach(
        no -> employeeRepository.findByEmployeeNo(no).ifPresent(employeeRepository::delete));
    employeeRepository.flush();
    AuthDevDataInitializer initializer =
        new AuthDevDataInitializer(employeeRepository, passwordEncoder);

    assertThat(initializer.seed()).isEqualTo(3);

    NOS.forEach(no -> assertThat(employeeRepository.existsByEmployeeNo(no)).isTrue());
    Employee admin = employeeRepository.findByEmployeeNo("A0001").orElseThrow();
    assertThat(admin.getRole()).isEqualTo(EmployeeRole.ADMIN);
    assertThat(passwordEncoder.matches("dev-password", admin.getPasswordHash())).isTrue();
    assertThat(admin.getPasswordHash()).isNotEqualTo("dev-password");
    assertThat(employeeRepository.findByEmployeeNo("E1001").orElseThrow().getRole())
        .isEqualTo(EmployeeRole.EMPLOYEE);

    // 두 번째 호출은 같은 사번이 있으므로 아무것도 넣지 않는다
    assertThat(initializer.seed()).isZero();
  }
}
