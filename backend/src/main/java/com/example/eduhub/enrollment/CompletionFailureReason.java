package com.example.eduhub.enrollment;

/** 수료·수료 취소에서 처리하지 못한 사유 (FR-08, D-56). */
public enum CompletionFailureReason {
  /** 이미 수료 (수료 처리 시). */
  ALREADY_COMPLETED,
  /** 수료 아님, 확정 상태 (수료 취소 시). */
  NOT_COMPLETED,
  /** 대기 신청이라 교육 대상 아님. */
  WAITING,
  /** 취소된 신청만 있음. */
  CANCELLED,
  /** 이 회차에 신청 없음. */
  NOT_ENROLLED
}
