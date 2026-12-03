import { renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { courseApi } from '@eduhub/api-client';
import { useCourses } from './useCourses';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), courseApi: { getCourses: vi.fn() } }));

const getCourses = vi.mocked(courseApi.getCourses);

const page = {
  content: [{ id: 1, title: '자바 기초', category: '개발', status: 'OPEN' as const }],
  page: 0,
  size: 20,
  totalElements: 1,
};

describe('useCourses', () => {
  beforeEach(() => {
    getCourses.mockReset();
  });

  it('목록을 불러온다', async () => {
    getCourses.mockResolvedValue({ data: page } as Awaited<ReturnType<typeof courseApi.getCourses>>);

    const { result } = renderHook(() => useCourses({ keyword: '자바', category: '개발', page: 0, size: 20 }));

    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.data).toEqual(page);
    expect(result.current.error).toBeNull();
    expect(getCourses).toHaveBeenCalledWith({ keyword: '자바', category: '개발', page: 0, size: 20 });
  });

  it('빈 검색어와 전체 분류는 조건 없이, page는 받은 값 그대로 넘긴다', async () => {
    getCourses.mockResolvedValue({ data: page } as Awaited<ReturnType<typeof courseApi.getCourses>>);

    renderHook(() => useCourses({ keyword: '', category: '', page: 2, size: 10 }));

    await waitFor(() =>
      expect(getCourses).toHaveBeenCalledWith({ keyword: undefined, category: undefined, page: 2, size: 10 }),
    );
  });

  it('실패하면 error', async () => {
    getCourses.mockRejectedValue(new Error('Network Error'));

    const { result } = renderHook(() => useCourses({ keyword: '', category: '', page: 0, size: 20 }));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.error?.message).toBe('Network Error');
    expect(result.current.data).toBeNull();
  });
});
