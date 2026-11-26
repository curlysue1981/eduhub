package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

/** 개발 SQL Server(D-24)에서 사원 저장·조회와 사번 유니크 제약을 확인한다. 테스트 데이터는 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class EmployeeRepositoryTest {

  @Autowired private EmployeeRepository employeeRepository;
  @Autowired private TestEntityManager entityManager;

  private static String uniqueNo() {
    return "T" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
  }

  @Test
  void save_thenFindByEmployeeNo_returnsEmployee() {
    String no = uniqueNo();
    employeeRepository.save(
        Employee.create(no, "김사원", "hash-value", EmployeeRole.ADMIN, LocalDateTime.now()));
    entityManager.flush();
    entityManager.clear();

    Employee found = employeeRepository.findByEmployeeNo(no).orElseThrow();

    assertThat(found.getId()).isNotNull();
    assertThat(found.getName()).isEqualTo("김사원");
    assertThat(found.getPasswordHash()).isEqualTo("hash-value");
    assertThat(found.getRole()).isEqualTo(EmployeeRole.ADMIN);
    assertThat(found.getCreatedAt()).isNotNull();
    assertThat(employeeRepository.existsByEmployeeNo(no)).isTrue();
  }

  @Test
  void save_duplicateEmployeeNo_throwsDataIntegrityViolation() {
    String no = uniqueNo();
    employeeRepository.saveAndFlush(
        Employee.create(no, "첫째", "h1", EmployeeRole.EMPLOYEE, LocalDateTime.now()));

    assertThatThrownBy(
            () ->
                employeeRepository.saveAndFlush(
                    Employee.create(no, "둘째", "h2", EmployeeRole.EMPLOYEE, LocalDateTime.now())))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void findByEmployeeNo_unknown_returnsEmpty() {
    assertThat(employeeRepository.findByEmployeeNo(uniqueNo())).isEmpty();
  }
}
