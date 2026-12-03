import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { courseApi } from '@eduhub/api-client';
import { useCourse } from './useCourse';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), courseApi: { getCourse: vi.fn() } }));

const getCourse = vi.mocked(courseApi.getCourse);
type GetCourseResponse = Awaited<ReturnType<typeof courseApi.getCourse>>;

const detail = {
  id: 1,
  title: '자바 기초',
  category: '개발',
  description: '자바 입문',
  status: 'OPEN' as const,
  sessions: [
    { id: 10, startDate: '2026-12-01', place: '본사 3층', capacity: 20, remainingSeats: 20, status: 'RECRUITING' as const },
  ],
};

describe('useCourse', () => {
  beforeEach(() => {
    getCourse.mockReset();
  });

  it('상세를 불러온다', async () => {
    getCourse.mockResolvedValue({ data: detail } as GetCourseResponse);

    const { result } = renderHook(() => useCourse(1));

    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.data).toEqual(detail);
    expect(result.current.notFound).toBe(false);
    expect(result.current.error).toBeNull();
    expect(getCourse).toHaveBeenCalledWith({ id: 1 });
  });

  it('404면 notFound', async () => {
    getCourse.mockRejectedValue(Object.assign(new Error('Request failed with status code 404'), { response: { status: 404 } }));

    const { result } = renderHook(() => useCourse(999));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.notFound).toBe(true);
    expect(result.current.error).toBeNull();
    expect(result.current.data).toBeNull();
  });

  it('그 밖의 실패는 error', async () => {
    getCourse.mockRejectedValue(new Error('Network Error'));

    const { result } = renderHook(() => useCourse(1));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.error?.message).toBe('Network Error');
    expect(result.current.notFound).toBe(false);
  });

  it('id가 바뀌면 다시 조회한다', async () => {
    getCourse.mockResolvedValue({ data: detail } as GetCourseResponse);

    const { rerender } = renderHook(({ id }) => useCourse(id), { initialProps: { id: 1 } });
    await waitFor(() => expect(getCourse).toHaveBeenCalledWith({ id: 1 }));

    rerender({ id: 2 });
    await waitFor(() => expect(getCourse).toHaveBeenCalledWith({ id: 2 }));
  });

  it('reload는 로딩 표시 없이 다시 조회하고 data를 갱신한다', async () => {
    getCourse.mockResolvedValue({ data: detail } as GetCourseResponse);
    const { result } = renderHook(() => useCourse(1));
    await waitFor(() => expect(result.current.loading).toBe(false));

    const updated = { ...detail, title: '자바 심화' };
    getCourse.mockResolvedValue({ data: updated } as GetCourseResponse);
    const seen: boolean[] = [];
    act(() => result.current.reload());
    seen.push(result.current.loading);
    await waitFor(() => expect(result.current.data).toEqual(updated));

    expect(getCourse).toHaveBeenCalledTimes(2);
    expect(seen).toEqual([false]);
    expect(result.current.loading).toBe(false);
  });

  it('reload가 실패하면 기존 data를 유지한다', async () => {
    getCourse.mockResolvedValueOnce({ data: detail } as GetCourseResponse);
    const { result } = renderHook(() => useCourse(1));
    await waitFor(() => expect(result.current.loading).toBe(false));

    getCourse.mockRejectedValueOnce(new Error('Network Error'));
    act(() => result.current.reload());
    await waitFor(() => expect(getCourse).toHaveBeenCalledTimes(2));
    await act(async () => {});

    expect(result.current.data).toEqual(detail);
    expect(result.current.error).toBeNull();
    expect(result.current.loading).toBe(false);
  });

  it('reload 직후 id가 바뀌면 다른 과정은 로딩부터 다시 시작한다', async () => {
    getCourse.mockResolvedValue({ data: detail } as GetCourseResponse);
    const { result, rerender } = renderHook(({ id }) => useCourse(id), { initialProps: { id: 1 } });
    await waitFor(() => expect(result.current.loading).toBe(false));

    let resolve!: (v: GetCourseResponse) => void;
    getCourse.mockReturnValue(new Promise<GetCourseResponse>((r) => (resolve = r)) as never);
    act(() => {
      result.current.reload();
    });
    rerender({ id: 2 });

    await waitFor(() => expect(getCourse).toHaveBeenCalledWith({ id: 2 }));
    expect(result.current.loading).toBe(true);
    expect(result.current.data).toBeNull();
    await act(async () => resolve({ data: { ...detail, id: 2 } } as GetCourseResponse));
    expect(result.current.data?.id).toBe(2);
  });
});
