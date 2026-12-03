import type { PageResponseCourseSummaryResponse } from '@eduhub/api-client';
import { useEffect, useState } from 'react';
import { courseApi } from '@eduhub/api-client';

export interface UseCoursesParams {
  /** 제목 검색어 (부분 일치). 빈 문자열이면 조건 없음 */
  keyword: string;
  /** 분류 (완전 일치). 빈 문자열이면 전체 */
  category: string;
  /** 페이지 번호. 0부터 시작하며 그대로 API에 넘긴다 */
  page: number;
  size: number;
}

export interface UseCoursesResult {
  data: PageResponseCourseSummaryResponse | null;
  loading: boolean;
  error: Error | null;
}

/** 운영 중인 과정 목록을 조회한다 (FR-01). 입력이 바뀔 때마다 다시 조회한다. */
export function useCourses({ keyword, category, page, size }: UseCoursesParams): UseCoursesResult {
  const [result, setResult] = useState<UseCoursesResult>({ data: null, loading: true, error: null });

  useEffect(() => {
    // 응답이 늦게 도착한 이전 요청의 결과로 화면을 덮어쓰지 않는다
    let ignore = false;
    setResult((prev) => ({ ...prev, loading: true, error: null }));

    courseApi
      .getCourses({
        keyword: keyword || undefined,
        category: category || undefined,
        page,
        size,
      })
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
  }, [keyword, category, page, size]);

  return result;
}
