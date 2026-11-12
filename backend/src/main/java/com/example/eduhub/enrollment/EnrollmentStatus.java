package com.example.eduhub.enrollment;

/** 수강 신청 상태 (FR-04~08). 확정·대기만 중복 신청 금지 대상이다(D-03). */
public enum EnrollmentStatus {
  CONFIRMED,
  WAITING,
  CANCELLED,
  COMPLETED
}
