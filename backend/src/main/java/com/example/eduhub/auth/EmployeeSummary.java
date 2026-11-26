package com.example.eduhub.auth;

/** 사원 요약(사번·이름). 비밀번호 해시 등은 담지 않는다 (FR-08, D-58). */
public record EmployeeSummary(Long employeeId, String employeeNo, String name) {}
