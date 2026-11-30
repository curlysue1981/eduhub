import type { MyEnrollmentResponseStatusEnum } from '@eduhub/api-client';

/** 신청 상태 라벨 (FR-07) */
export const ENROLLMENT_STATUS_LABEL: Record<MyEnrollmentResponseStatusEnum, string> = {
  CONFIRMED: '확정',
  WAITING: '대기',
  CANCELLED: '취소',
  COMPLETED: '수료',
};

/** 수료·수료 취소 실패 사유 라벨 (D-56, 작업 6에서 사용) */
export const COMPLETION_FAILURE_LABEL: Record<string, string> = {
  ALREADY_COMPLETED: '이미 수료',
  NOT_COMPLETED: '수료 상태가 아님',
  WAITING: '대기 중',
  CANCELLED: '취소됨',
  NOT_ENROLLED: '신청 없음',
};
