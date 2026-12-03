import { renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { courseAdminApi } from '@eduhub/api-client';
import { useAdminCourses } from './useAdminCourses';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), courseAdminApi: { getAdminCourses: vi.fn() } }));

const getAdminCourses = vi.mocked(courseAdminApi.getAdminCourses);
type Response = Awaited<ReturnType<typeof courseAdminApi.getAdminCourses>>;

const page = {
  content: [{ id: 1, title: '자바 기초', category: '개발', status: 'CLOSED' as const }],
  page: 0,
  size: 20,
  totalElements: 1,
};

describe('useAdminCourses', () => {
  beforeEach(() => {
    getAdminCourses.mockReset();
  });

  it('상태 필터와 검색어를 넘겨 목록을 불러온다', async () => {
    getAdminCourses.mockResolvedValue({ data: page } as Response);

    const { result } = renderHook(() => useAdminCourses({ keyword: '자바', status: 'CLOSED', page: 1, size: 20 }));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.data).toEqual(page);
    expect(getAdminCourses).toHaveBeenCalledWith({ keyword: '자바', status: 'CLOSED', page: 1, size: 20 });
  });

  it('빈 검색어와 전체 상태는 조건 없이 넘긴다', async () => {
    getAdminCourses.mockResolvedValue({ data: page } as Response);

    renderHook(() => useAdminCourses({ keyword: '', status: '', page: 0, size: 20 }));

    await waitFor(() =>
      expect(getAdminCourses).toHaveBeenCalledWith({ keyword: undefined, status: undefined, page: 0, size: 20 }),
    );
  });

  it('실패하면 error', async () => {
    getAdminCourses.mockRejectedValue(new Error('Network Error'));

    const { result } = renderHook(() => useAdminCourses({ keyword: '', status: '', page: 0, size: 20 }));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.error?.message).toBe('Network Error');
  });
});
