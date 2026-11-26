package com.example.eduhub.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** 로그인 요청 (NFR-03, D-45). */
public record LoginRequest(
    @Schema(description = "사번", example = "E1001") @NotBlank(message = "사번을 입력하세요.")
        String employeeNo,
    @Schema(description = "비밀번호") @NotBlank(message = "비밀번호를 입력하세요.") String password) {

  /** 비밀번호는 로그에 남지 않게 가린다. */
  @Override
  public String toString() {
    return "LoginRequest[employeeNo=" + employeeNo + ", password=***]";
  }
}
