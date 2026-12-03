import type { GetMyEnrollmentsStatusEnum, MyEnrollmentResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { enrollmentApi } from '@eduhub/api-client';

export type EnrollmentStatusFilter = GetMyEnrollmentsStatusEnum | undefined;

export interface UseMyEnrollmentsResult {
  data: MyEnrollmentResponse[] | null;
  loading: boolean;
  error: unknown;
  /** 조용한 갱신(reload)이 실패했을 때의 오류. 이때 data는 갱신 전 값이라 낡았을 수 있다 */
  refreshError: unknown;
  /** 같은 필터로 다시 불러온다. 목록을 비우지 않고 조용히 갱신한다 */
  reload: () => void;
}

/** 내 신청 내역 조회 (FR-07). status를 생략하면 전체다. */
export function useMyEnrollments(status: EnrollmentStatusFilter): UseMyEnrollmentsResult {
  const [state, setState] = useState<Omit<UseMyEnrollmentsResult, 'reload'>>({
    data: null,
    loading: true,
    error: null,
    refreshError: null,
  });
  const [tick, setTick] = useState(0);
  // reload가 요청된 필터. 같은 필터를 다시 불러올 때만 조용히 처리한다
  const silentFor = useRef<{ status: EnrollmentStatusFilter } | null>(null);

  const reload = useCallback(() => {
    silentFor.current = { status };
    setTick((t) => t + 1);
  }, [status]);

  useEffect(() => {
    // 탭을 바꾼 뒤 늦게 도착한 이전 응답이 새 탭의 결과를 덮지 않게 한다
    let ignore = false;
    const quiet = silentFor.current !== null && silentFor.current.status === status;
    silentFor.current = null;
    if (!quiet) setState({ data: null, loading: true, error: null, refreshError: null });

    enrollmentApi
      .getMyEnrollments({ status })
      .then((res) => {
        if (!ignore) setState({ data: res.data, loading: false, error: null, refreshError: null });
      })
      .catch((e: unknown) => {
        if (ignore) return;
        // 조용한 갱신이 실패하면 기존 목록은 두고 오류를 따로 알린다
        if (quiet) {
          setState((prev) => ({ ...prev, refreshError: e }));
          return;
        }
        setState({ data: null, loading: false, error: e, refreshError: null });
      });

    return () => {
      ignore = true;
    };
  }, [status, tick]);

  return { ...state, reload };
}
