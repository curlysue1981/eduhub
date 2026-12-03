import type { CompletionResult, RosterResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { courseAdminApi } from '@eduhub/api-client';

export interface UseRosterResult {
  data: RosterResponse | null;
  loading: boolean;
  error: unknown;
  /** 조용한 갱신(reload)이 실패했을 때의 오류. 이때 data는 갱신 전 값이라 낡았을 수 있다 */
  refreshError: unknown;
  /** 명단을 다시 불러온다. 화면을 비우지 않고 조용히 갱신한다 */
  reload: () => void;
  /** 수료 처리(한 번의 요청). 요청 자체가 실패하면 예외를 던진다. 개별 실패는 결과의 failed에 있다 (D-56) */
  complete: (employeeIds: number[]) => Promise<CompletionResult>;
  /** 수료 취소(한 번의 요청). complete와 같다 */
  revertCompletion: (employeeIds: number[]) => Promise<CompletionResult>;
}

/** 회차 명단 조회와 수료·수료 취소 (FR-08). 수료 가능 여부(completionAvailable)는 서버가 정한다. */
export function useRoster(sessionId: number): UseRosterResult {
  const [state, setState] = useState<Omit<UseRosterResult, 'reload' | 'complete' | 'revertCompletion'>>({
    data: null,
    loading: true,
    error: null,
    refreshError: null,
  });
  const [tick, setTick] = useState(0);
  // reload가 요청된 회차. 같은 회차를 다시 불러올 때만 조용히 처리한다
  const silentFor = useRef<number | null>(null);

  const reload = useCallback(() => {
    silentFor.current = sessionId;
    setTick((t) => t + 1);
  }, [sessionId]);

  useEffect(() => {
    // 늦게 도착한 이전 응답이 최신 결과를 덮지 않게 한다
    let ignore = false;
    const quiet = silentFor.current === sessionId;
    silentFor.current = null;
    if (!quiet) setState({ data: null, loading: true, error: null, refreshError: null });

    courseAdminApi
      .getRoster({ sessionId })
      .then((res) => {
        if (!ignore) setState({ data: res.data, loading: false, error: null, refreshError: null });
      })
      .catch((e: unknown) => {
        if (ignore) return;
        if (quiet) {
          setState((prev) => ({ ...prev, refreshError: e }));
          return;
        }
        setState({ data: null, loading: false, error: e, refreshError: null });
      });

    return () => {
      ignore = true;
    };
  }, [sessionId, tick]);

  const complete = useCallback(
    async (employeeIds: number[]) => (await courseAdminApi.complete({ sessionId, completionRequest: { employeeIds } })).data,
    [sessionId],
  );
  const revertCompletion = useCallback(
    async (employeeIds: number[]) =>
      (await courseAdminApi.revertCompletion({ sessionId, completionRequest: { employeeIds } })).data,
    [sessionId],
  );

  return { ...state, reload, complete, revertCompletion };
}
