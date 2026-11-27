package com.example.eduhub.auth;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 사원 저장소 (NFR-03). */
public interface EmployeeRepository extends JpaRepository<Employee, Long> {

  Optional<Employee> findByEmployeeNo(String employeeNo);

  boolean existsByEmployeeNo(String employeeNo);

  /** 사번·이름만 읽는 프로젝션 조회. 비밀번호 해시는 읽지 않는다 (FR-08, D-58). */
  @Query(
      "select new com.example.eduhub.auth.EmployeeSummary(e.id, e.employeeNo, e.name)"
          + " from Employee e where e.id in :ids")
  List<EmployeeSummary> findSummariesByIdIn(@Param("ids") Collection<Long> ids);
}
