package com.example.eduhub.auth;

import com.example.eduhub.common.security.CurrentUser;

/** 로그인한 사용자 정보 (NFR-03). */
public record UserResponse(Long employeeId, String employeeNo, String name, String role) {

  /** 토큰에서 얻은 사용자로 만든다. */
  public static UserResponse from(CurrentUser user) {
    return new UserResponse(user.employeeId(), user.employeeNo(), user.name(), user.role());
  }

  /** 사원 엔티티로 만든다. */
  public static UserResponse from(Employee employee) {
    return new UserResponse(
        employee.getId(), employee.getEmployeeNo(), employee.getName(), employee.getRole().name());
  }
}
