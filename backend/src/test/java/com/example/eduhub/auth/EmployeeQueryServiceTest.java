package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 사원 요약 조회(FR-08, D-58)를 개발 SQL Server(D-24)에서 확인한다. 테스트 데이터는 롤백된다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
class EmployeeQueryServiceTest {

  @Autowired private EmployeeQueryService service;
  @Autowired private EmployeeRepository employeeRepository;

  private Employee newEmployee(String name) {
    String no = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    return employeeRepository.saveAndFlush(
        Employee.create(no, name, "hash", EmployeeRole.EMPLOYEE, LocalDateTime.now()));
  }

  @Test
  void findSummaries_manyIds_returnsAllInOneMap() {
    Employee a = newEmployee("김사원");
    Employee b = newEmployee("이사원");

    Map<Long, EmployeeSummary> result = service.findSummaries(List.of(a.getId(), b.getId()));

    assertThat(result).hasSize(2);
    assertThat(result.get(a.getId()))
        .isEqualTo(new EmployeeSummary(a.getId(), a.getEmployeeNo(), "김사원"));
    assertThat(result.get(b.getId()).name()).isEqualTo("이사원");
  }

  @Test
  void findSummaries_unknownId_isAbsentFromMap() {
    Employee a = newEmployee("김사원");
    Long unknown = 2_000_000_000_000L;

    Map<Long, EmployeeSummary> result = service.findSummaries(List.of(a.getId(), unknown));

    assertThat(result).containsOnlyKeys(a.getId());
  }

  @Test
  void findSummaries_empty_returnsEmptyMap() {
    assertThat(service.findSummaries(List.of())).isEmpty();
  }

  @Test
  void findSummaries_moreThanParameterLimitUnknownIds_returnsEmptyMap() {
    List<Long> ids = new ArrayList<>();
    for (long i = 0; i < 2_500; i++) {
      ids.add(9_000_000_000L + i);
    }

    assertThat(service.findSummaries(ids)).isEmpty();
  }

  @Test
  void findSummaries_employeesInDifferentChunks_bothReturned() {
    Employee a = newEmployee("김사원");
    Employee b = newEmployee("이사원");
    List<Long> ids = new ArrayList<>();
    for (long i = 0; i < 2_000; i++) {
      ids.add(9_000_000_000L + i);
    }
    ids.set(0, a.getId());
    ids.set(1_500, b.getId());

    assertThat(service.findSummaries(ids)).containsOnlyKeys(a.getId(), b.getId());
  }
}
