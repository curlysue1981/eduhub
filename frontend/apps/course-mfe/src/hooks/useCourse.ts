import type { CourseDetailResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { courseApi } from '@eduhub/api-client';

export interface UseCourseResult {
  data: CourseDetailResponse | null;
  loading: boolean;
  /** 과정이 없을 때(404) true. 이때 error는 null이다 */
  notFound: boolean;
  error: Error | null;
  /**
   * 상세를 다시 불러온다. 로딩 상태로 되돌리지 않고 조용히 갱신한다 (신청 후 남은 자리 갱신용).
   * 조용한 갱신이 실패하면 기존 화면을 그대로 두므로 남은 자리가 오래된 값일 수 있다.
   */
  reload: () => void;
}

type CourseState = Omit<UseCourseResult, 'reload'>;

function statusOf(e: unknown): number | undefined {
  if (typeof e === 'object' && e !== null && 'response' in e) {
    return (e as { response?: { status?: number } }).response?.status;
  }
  return undefined;
}

/** 과정 상세와 회차를 조회한다 (FR-02). 종료된 과정도 조회된다 (D-25). */
export function useCourse(id: number): UseCourseResult {
  const [result, setResult] = useState<CourseState>({
    data: null,
    loading: true,
    notFound: false,
    error: null,
  });
  const [tick, setTick] = useState(0);
  // reload가 요청된 과정 id. 이 id와 같은 과정을 다시 불러올 때만 조용히 처리한다
  const silentId = useRef<number | null>(null);

  const reload = useCallback(() => {
    silentId.current = id;
    setTick((t) => t + 1);
  }, [id]);

  useEffect(() => {
    // 응답이 늦게 도착한 이전 요청의 결과로 화면을 덮어쓰지 않는다
    let ignore = false;
    const quiet = silentId.current === id;
    silentId.current = null;
    // 다시 불러오기(reload)는 로딩 표시로 바꾸지 않는다. 화면(신청 결과 문구)이 사라지면 안 된다
    if (!quiet) setResult({ data: null, loading: true, notFound: false, error: null });

    courseApi
      .getCourse({ id })
      .then((response) => {
        if (!ignore) setResult({ data: response.data, loading: false, notFound: false, error: null });
      })
      .catch((e: unknown) => {
        if (ignore) return;
        // 조용한 갱신이 실패하면 기존 화면을 그대로 둔다
        if (quiet) return;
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
  }, [id, tick]);

  return { ...result, reload };
}
