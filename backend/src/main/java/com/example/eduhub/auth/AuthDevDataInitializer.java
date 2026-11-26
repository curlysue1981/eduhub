package com.example.eduhub.auth;

import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개발용 계정 3개를 넣는다 (D-50). dev 프로필에서만 동작하고, test 프로필에서는 빈으로 등록되지 않는다.
 *
 * <p>사원 테이블이 비어 있을 때만 넣는다. 비밀번호는 dev 전용 가짜 계정의 값이라 상수로 둔다. 로그에는 쓰지 않는다.
 */
@Component
@Profile("dev")
@Order(2)
public class AuthDevDataInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(AuthDevDataInitializer.class);

  /** dev 전용 가짜 계정의 공통 비밀번호 (D-50). 비밀 정보가 아니다. */
  private static final String DEV_PASSWORD = "dev-password";

  private record Account(String employeeNo, String name, EmployeeRole role) {}

  private static final List<Account> ACCOUNTS =
      List.of(
          new Account("E1001", "김사원", EmployeeRole.EMPLOYEE),
          new Account("E1002", "이사원", EmployeeRole.EMPLOYEE),
          new Account("A0001", "박관리", EmployeeRole.ADMIN));

  private final EmployeeRepository employeeRepository;
  private final PasswordEncoder passwordEncoder;

  public AuthDevDataInitializer(
      EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder) {
    this.employeeRepository = employeeRepository;
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (employeeRepository.count() > 0) {
      log.info("사원 데이터가 이미 있어 개발용 계정을 넣지 않습니다.");
      return;
    }
    int created = seed();
    log.info("개발용 계정 {}개를 넣었습니다 (비밀번호는 README 참고)", created);
  }

  /**
   * 개발용 계정을 넣는다. 같은 사번이 이미 있으면 그 계정은 건너뛴다.
   *
   * @return 새로 넣은 계정 수
   */
  int seed() {
    String hash = passwordEncoder.encode(DEV_PASSWORD);
    LocalDateTime now = LocalDateTime.now();
    int created = 0;
    for (Account account : ACCOUNTS) {
      if (employeeRepository.existsByEmployeeNo(account.employeeNo())) {
        continue;
      }
      employeeRepository.save(
          Employee.create(account.employeeNo(), account.name(), hash, account.role(), now));
      created++;
    }
    employeeRepository.flush();
    return created;
  }
}
