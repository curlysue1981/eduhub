import type { CourseSummaryResponseStatusEnum, SessionResponseStatusEnum } from '@eduhub/api-client';

/** 과정 상태 표시 이름 (D-22). */
export const COURSE_STATUS_LABEL: Record<CourseSummaryResponseStatusEnum, string> = {
  OPEN: '운영 중',
  CLOSED: '종료',
};

/** 회차 상태 표시 이름 (D-07). */
export const SESSION_STATUS_LABEL: Record<SessionResponseStatusEnum, string> = {
  RECRUITING: '모집 중',
  REGISTRATION_CLOSED: '신청 마감',
  ENDED: '종료',
};

/** 오늘 날짜(로컬 기준)를 yyyy-MM-dd로 돌려준다. 회차 시작일 입력의 최솟값으로 쓴다 (D-29). */
export function today(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}
