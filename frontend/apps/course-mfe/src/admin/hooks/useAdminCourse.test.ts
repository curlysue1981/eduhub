import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { courseAdminApi, courseApi } from '@eduhub/api-client';
import { useAdminCourse } from './useAdminCourse';

vi.mock('@eduhub/api-client', async (orig) => ({
  ...(await orig<typeof import('@eduhub/api-client')>()),
  courseApi: { getCourse: vi.fn() },
  courseAdminApi: {
    updateCourse: vi.fn(),
    closeCourse: vi.fn(),
    addSession: vi.fn(),
    updateSession: vi.fn(),
    closeRegistration: vi.fn(),
    endSession: vi.fn(),
  },
}));

const getCourse = vi.mocked(courseApi.getCourse);
const closeCourse = vi.mocked(courseAdminApi.closeCourse);
const addSession = vi.mocked(courseAdminApi.addSession);
const endSession = vi.mocked(courseAdminApi.endSession);

const session = {
  id: 10,
  startDate: '2026-12-01',
  place: '본사',
  capacity: 20,
  remainingSeats: 20,
  status: 'RECRUITING' as const,
};
const course = { id: 1, title: '자바 기초', category: '개발', status: 'OPEN' as const, sessions: [session] };

// 훅은 응답의 data만 쓰므로 나머지 Axios 응답 필드는 채우지 않는다
const ok = (data: unknown) => ({ data }) as never;

describe('useAdminCourse', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('과정 상세를 불러온다', async () => {
    getCourse.mockResolvedValue(ok(course));

    const { result } = renderHook(() => useAdminCourse(1));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.data).toEqual(course);
    expect(getCourse).toHaveBeenCalledWith({ id: 1 });
  });

  it('과정 종료 응답으로 화면 데이터를 바꾼다', async () => {
    getCourse.mockResolvedValue(ok(course));
    const closed = { ...course, status: 'CLOSED', sessions: [{ ...session, status: 'ENDED' }] };
    closeCourse.mockResolvedValue(ok(closed));
    const { result } = renderHook(() => useAdminCourse(1));
    await waitFor(() => expect(result.current.loading).toBe(false));

    await act(() => result.current.closeCourse());

    expect(closeCourse).toHaveBeenCalledWith({ courseId: 1 });
    expect(result.current.data).toEqual(closed);
  });

  it('회차를 추가하면 상세를 다시 읽는다', async () => {
    getCourse.mockResolvedValue(ok(course));
    addSession.mockResolvedValue(ok(session));
    const { result } = renderHook(() => useAdminCourse(1));
    await waitFor(() => expect(result.current.loading).toBe(false));

    const request = { startDate: '2026-12-10', place: '연수원', capacity: 5 };
    await act(() => result.current.addSession(request));

    expect(addSession).toHaveBeenCalledWith({ courseId: 1, sessionRequest: request });
    expect(getCourse).toHaveBeenCalledTimes(2);
  });

  it('동작이 실패하면 예외를 그대로 던진다', async () => {
    getCourse.mockResolvedValue(ok(course));
    endSession.mockRejectedValue(new Error('409'));
    const { result } = renderHook(() => useAdminCourse(1));
    await waitFor(() => expect(result.current.loading).toBe(false));

    await expect(result.current.endSession(10)).rejects.toThrow('409');
    expect(endSession).toHaveBeenCalledWith({ sessionId: 10 });
  });
});
