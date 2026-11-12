import type { CourseDetailResponse } from '@eduhub/api-client';
import { useEffect, useState } from 'react';
import { courseApi } from '../api/courseApi';

export interface UseCourseResult {
  data: CourseDetailResponse | null;
  loading: boolean;
  /** 과정이 없을 때(404) true. 이때 error는 null이다 */
  notFound: boolean;
  error: Error | null;
}

function statusOf(e: unknown): number | undefined {
  if (typeof e === 'object' && e !== null && 'response' in e) {
    return (e as { response?: { status?: number } }).response?.status;
  }
  return undefined;
}

/** 과정 상세와 회차를 조회한다 (FR-02). 종료된 과정도 조회된다 (D-25). */
export function useCourse(id: number): UseCourseResult {
  const [result, setResult] = useState<UseCourseResult>({
    data: null,
    loading: true,
    notFound: false,
    error: null,
  });

  useEffect(() => {
    // 응답이 늦게 도착한 이전 요청의 결과로 화면을 덮어쓰지 않는다
    let ignore = false;
    setResult({ data: null, loading: true, notFound: false, error: null });

    courseApi
      .getCourse({ id })
      .then((response) => {
        if (!ignore) setResult({ data: response.data, loading: false, notFound: false, error: null });
      })
      .catch((e: unknown) => {
        if (ignore) return;
        if (statusOf(e) === 404) {
          setResult({ data: null, loading: false, notFound: true, error: null });
        } else {
          setResult({
            data: null,
            loading: false,
            notFound: false,
            error: e instanceof Error ? e : new Error(String(e)),
          });
        }
      });

    return () => {
      ignore = true;
    };
  }, [id]);

  return result;
}
