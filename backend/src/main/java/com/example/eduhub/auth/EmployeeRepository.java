package com.example.eduhub.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 사원 저장소 (NFR-03). */
public interface EmployeeRepository extends JpaRepository<Employee, Long> {

  Optional<Employee> findByEmployeeNo(String employeeNo);

  boolean existsByEmployeeNo(String employeeNo);
}
