import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { courseAdminApi } from '@eduhub/api-client';
import AdminCourseNewPage from './AdminCourseNewPage';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), courseAdminApi: { createCourse: vi.fn() } }));

const createCourse = vi.mocked(courseAdminApi.createCourse);

describe('AdminCourseNewPage', () => {
  it('등록하면 새 과정의 수정 화면으로 간다', async () => {
    createCourse.mockResolvedValue({ data: { id: 42 } } as Awaited<ReturnType<typeof courseAdminApi.createCourse>>);
    const user = userEvent.setup();
    render(
      <MemoryRouter initialEntries={['/admin/courses/new']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <Routes>
          <Route path="/admin/courses/new" element={<AdminCourseNewPage />} />
          <Route path="/admin/courses/42" element={<div>42 수정 화면</div>} />
        </Routes>
      </MemoryRouter>,
    );

    await user.type(screen.getByLabelText(/과정명/), '자바 기초');
    await user.type(screen.getByLabelText(/분류/), '개발');
    await user.click(screen.getByRole('button', { name: '등록' }));

    expect(createCourse).toHaveBeenCalledWith({
      courseRequest: { title: '자바 기초', category: '개발', description: undefined },
    });
    expect(await screen.findByText('42 수정 화면')).toBeInTheDocument();
  }, 15_000); // 폼 입력이 많아 전체 실행 부하에서 기본 5초를 넘길 수 있다
});
