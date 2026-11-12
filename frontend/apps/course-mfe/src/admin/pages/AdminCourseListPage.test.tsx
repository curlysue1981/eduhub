import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useAdminCourses } from '../hooks/useAdminCourses';
import AdminCourseListPage from './AdminCourseListPage';

vi.mock('../hooks/useAdminCourses', () => ({ useAdminCourses: vi.fn() }));

const mockedUseAdminCourses = vi.mocked(useAdminCourses);

const loaded = {
  data: {
    content: [
      { id: 1, title: '자바 기초', category: '개발', status: 'OPEN' as const },
      { id: 2, title: '오피스 2016 활용', category: '직무공통', status: 'CLOSED' as const },
    ],
    page: 0,
    size: 20,
    totalElements: 2,
  },
  loading: false,
  error: null,
};

function renderPage() {
  return render(
    <MemoryRouter initialEntries={['/admin/courses']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <Routes>
        <Route path="/admin/courses" element={<AdminCourseListPage />} />
        <Route path="/admin/courses/:courseId" element={<div>수정 화면</div>} />
        <Route path="/admin/courses/new" element={<div>등록 화면</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('AdminCourseListPage', () => {
  beforeEach(() => {
    mockedUseAdminCourses.mockReset();
  });

  it('종료된 과정도 상태와 함께 보여 준다', () => {
    mockedUseAdminCourses.mockReturnValue(loaded);

    renderPage();

    const rows = screen.getAllByRole('row');
    expect(within(rows[1]).getByText('운영 중')).toBeInTheDocument();
    expect(within(rows[2]).getByText('종료')).toBeInTheDocument();
    expect(mockedUseAdminCourses).toHaveBeenCalledWith({ keyword: '', status: '', page: 0, size: 20 });
  });

  it('상태를 고르면 첫 페이지부터 다시 조회한다', async () => {
    mockedUseAdminCourses.mockReturnValue({ ...loaded, data: { ...loaded.data, totalElements: 100 } });
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByRole('button', { name: /next page/i }));
    await user.click(screen.getByRole('combobox', { name: '상태' }));
    await user.click(screen.getByRole('option', { name: '종료' }));

    expect(mockedUseAdminCourses).toHaveBeenLastCalledWith({ keyword: '', status: 'CLOSED', page: 0, size: 20 });
  });

  it('행을 누르면 수정 화면으로 간다', async () => {
    mockedUseAdminCourses.mockReturnValue(loaded);
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByText('자바 기초'));
    expect(screen.getByText('수정 화면')).toBeInTheDocument();
  });

  it('등록 버튼은 등록 화면으로 간다', async () => {
    mockedUseAdminCourses.mockReturnValue(loaded);
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByRole('link', { name: '과정 등록' }));
    expect(screen.getByText('등록 화면')).toBeInTheDocument();
  });
});
