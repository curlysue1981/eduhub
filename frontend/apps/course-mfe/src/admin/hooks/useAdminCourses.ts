import type { GetAdminCoursesStatusEnum, PageResponseCourseSummaryResponse } from '@eduhub/api-client';
import { useEffect, useState } from 'react';
import { courseAdminApi } from '../../api/courseApi';

export interface UseAdminCoursesParams {
  /** 제목 검색어 (부분 일치). 빈 문자열이면 조건 없음 */
  keyword: string;
  /** 과정 상태. 빈 문자열이면 전체 (종료 과정 포함, D-27) */
  status: GetAdminCoursesStatusEnum | '';
  /** 페이지 번호. 0부터 시작 */
  page: number;
  size: number;
}

export interface UseAdminCoursesResult {
  data: PageResponseCourseSummaryResponse | null;
  loading: boolean;
  error: Error | null;
}

/** 관리자 과정 목록을 조회한다 (FR-03). 입력이 바뀔 때마다 다시 조회한다. */
export function useAdminCourses({ keyword, status, page, size }: UseAdminCoursesParams): UseAdminCoursesResult {
  const [result, setResult] = useState<UseAdminCoursesResult>({ data: null, loading: true, error: null });

  useEffect(() => {
    // 응답이 늦게 도착한 이전 요청의 결과로 화면을 덮어쓰지 않는다
    let ignore = false;
    setResult((prev) => ({ ...prev, loading: true, error: null }));

    courseAdminApi
      .getAdminCourses({ keyword: keyword || undefined, status: status || undefined, page, size })
      .then((response) => {
        if (!ignore) setResult({ data: response.data, loading: false, error: null });
      })
      .catch((e: unknown) => {
        if (!ignore) {
          setResult({ data: null, loading: false, error: e instanceof Error ? e : new Error(String(e)) });
        }
      });

    return () => {
      ignore = true;
    };
  }, [keyword, status, page, size]);

  return result;
}
