import { renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { courseApi } from '../api/courseApi';
import { useCourse } from './useCourse';

vi.mock('../api/courseApi', () => ({
  courseApi: { getCourse: vi.fn() },
}));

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
});
