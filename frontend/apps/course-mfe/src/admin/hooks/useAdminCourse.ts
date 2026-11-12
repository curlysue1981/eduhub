import type { CourseDetailResponse, CourseRequest, SessionRequest } from '@eduhub/api-client';
import { useCallback, useEffect, useState } from 'react';
import { courseAdminApi, courseApi } from '../../api/courseApi';

export interface UseAdminCourseResult {
  data: CourseDetailResponse | null;
  loading: boolean;
  /** 조회 실패 */
  error: Error | null;
  /** 과정 정보를 수정한다. 실패하면 예외를 그대로 던지므로 화면이 메시지를 보여 준다 */
  updateCourse: (request: CourseRequest) => Promise<void>;
  /** 과정을 종료한다. 미종료 회차도 함께 종료된다 (D-10) */
  closeCourse: () => Promise<void>;
  addSession: (request: SessionRequest) => Promise<void>;
  updateSession: (sessionId: number, request: SessionRequest) => Promise<void>;
  closeRegistration: (sessionId: number) => Promise<void>;
  endSession: (sessionId: number) => Promise<void>;
}

/**
 * 관리자 과정 상세(회차 포함)와 수정·종료 동작 (FR-03).
 * 조회는 임직원과 같은 상세 API를 쓰고(종료 과정도 조회됨, D-25), 변경 후에는 상세를 다시 읽어 회차 상태까지 맞춘다.
 */
export function useAdminCourse(courseId: number): UseAdminCourseResult {
  const [data, setData] = useState<CourseDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<Error | null>(null);

  const reload = useCallback(async () => {
    const response = await courseApi.getCourse({ id: courseId });
    setData(response.data);
  }, [courseId]);

  useEffect(() => {
    let ignore = false;
    setLoading(true);
    setError(null);
    courseApi
      .getCourse({ id: courseId })
      .then((response) => {
        if (!ignore) setData(response.data);
      })
      .catch((e: unknown) => {
        if (!ignore) setError(e instanceof Error ? e : new Error(String(e)));
      })
      .finally(() => {
        if (!ignore) setLoading(false);
      });
    return () => {
      ignore = true;
    };
  }, [courseId]);

  const updateCourse = useCallback(
    async (request: CourseRequest) => {
      const response = await courseAdminApi.updateCourse({ courseId, courseRequest: request });
      setData(response.data);
    },
    [courseId],
  );

  const closeCourse = useCallback(async () => {
    const response = await courseAdminApi.closeCourse({ courseId });
    setData(response.data);
  }, [courseId]);

  const addSession = useCallback(
    async (request: SessionRequest) => {
      await courseAdminApi.addSession({ courseId, sessionRequest: request });
      await reload();
    },
    [courseId, reload],
  );

  const updateSession = useCallback(
    async (sessionId: number, request: SessionRequest) => {
      await courseAdminApi.updateSession({ sessionId, sessionRequest: request });
      await reload();
    },
    [reload],
  );

  const closeRegistration = useCallback(
    async (sessionId: number) => {
      await courseAdminApi.closeRegistration({ sessionId });
      await reload();
    },
    [reload],
  );

  const endSession = useCallback(
    async (sessionId: number) => {
      await courseAdminApi.endSession({ sessionId });
      await reload();
    },
    [reload],
  );

  return {
    data,
    loading,
    error,
    updateCourse,
    closeCourse,
    addSession,
    updateSession,
    closeRegistration,
    endSession,
  };
}
