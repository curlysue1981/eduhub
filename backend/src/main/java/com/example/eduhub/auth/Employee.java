package com.example.eduhub.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Nationalized;

/** 사원 계정 (NFR-03, D-45, D-49). 비밀번호는 BCrypt 해시만 가진다. 신청의 사원 ID는 이 엔티티의 id이며 FK는 걸지 않는다. */
@Entity
@Table(name = "employee")
public class Employee {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "employee_no", nullable = false, length = 20)
  private String employeeNo;

  @Nationalized
  @Column(nullable = false, length = 50)
  private String name;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private EmployeeRole role;

  @Column(name = "created_at", nullable = false)
  private LocalDateTime createdAt;

  protected Employee() {}

  private Employee(
      String employeeNo,
      String name,
      String passwordHash,
      EmployeeRole role,
      LocalDateTime createdAt) {
    this.employeeNo = employeeNo;
    this.name = name;
    this.passwordHash = passwordHash;
    this.role = role;
    this.createdAt = createdAt;
  }

  /** 사원을 만든다 (D-45). {@code passwordHash}는 이미 해시된 값이어야 한다. */
  public static Employee create(
      String employeeNo, String name, String passwordHash, EmployeeRole role, LocalDateTime now) {
    return new Employee(employeeNo, name, passwordHash, role, now);
  }

  public Long getId() {
    return id;
  }

  public String getEmployeeNo() {
    return employeeNo;
  }

  public String getName() {
    return name;
  }

  /** 해시는 같은 패키지(로그인 검증)에서만 읽는다. */
  String getPasswordHash() {
    return passwordHash;
  }

  public EmployeeRole getRole() {
    return role;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
