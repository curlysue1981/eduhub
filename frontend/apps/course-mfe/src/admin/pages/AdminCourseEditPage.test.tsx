import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { type UseAdminCourseResult, useAdminCourse } from '../hooks/useAdminCourse';
import AdminCourseEditPage from './AdminCourseEditPage';

vi.mock('../hooks/useAdminCourse', () => ({ useAdminCourse: vi.fn() }));

const mockedUseAdminCourse = vi.mocked(useAdminCourse);

function hookResult(overrides: Partial<UseAdminCourseResult> = {}): UseAdminCourseResult {
  return {
    data: {
      id: 1,
      title: '자바 기초',
      category: '개발',
      description: '설명',
      status: 'OPEN',
      sessions: [
        { id: 10, startDate: '2026-12-01', place: '본사 3층', capacity: 20, remainingSeats: 20, status: 'RECRUITING' },
        { id: 11, startDate: '2026-10-01', place: '연수원', capacity: 10, remainingSeats: 10, status: 'ENDED' },
      ],
    },
    loading: false,
    error: null,
    updateCourse: vi.fn().mockResolvedValue(undefined),
    closeCourse: vi.fn().mockResolvedValue(undefined),
    addSession: vi.fn().mockResolvedValue(undefined),
    updateSession: vi.fn().mockResolvedValue(undefined),
    closeRegistration: vi.fn().mockResolvedValue(undefined),
    endSession: vi.fn().mockResolvedValue(undefined),
    ...overrides,
  };
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={['/admin/courses/1']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <Routes>
        <Route path="/admin/courses/:courseId" element={<AdminCourseEditPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('AdminCourseEditPage', () => {
  beforeEach(() => {
    mockedUseAdminCourse.mockReset();
  });

  it('과정 정보와 회차를 보여 주고, 종료된 회차에는 관리 버튼이 없다', () => {
    mockedUseAdminCourse.mockReturnValue(hookResult());

    renderPage();

    expect(mockedUseAdminCourse).toHaveBeenCalledWith(1);
    expect(screen.getByLabelText(/과정명/)).toHaveValue('자바 기초');
    const rows = screen.getAllByRole('row');
    expect(within(rows[1]).getByRole('button', { name: '마감' })).toBeInTheDocument();
    expect(within(rows[2]).queryByRole('button')).toBeNull();
  });

  it('모든 회차(종료 포함)에 명단 링크가 있다', () => {
    mockedUseAdminCourse.mockReturnValue(hookResult());

    renderPage();

    const rows = screen.getAllByRole('row');
    expect(within(rows[1]).getByRole('link', { name: '명단' })).toHaveAttribute('href', '/admin/sessions/10/roster');
    expect(within(rows[2]).getByRole('link', { name: '명단' })).toHaveAttribute('href', '/admin/sessions/11/roster');
  });

  it('과정 정보를 저장한다', async () => {
    const result = hookResult();
    mockedUseAdminCourse.mockReturnValue(result);
    const user = userEvent.setup();
    renderPage();

    await user.clear(screen.getByLabelText(/과정명/));
    await user.type(screen.getByLabelText(/과정명/), '자바 심화');
    await user.click(screen.getByRole('button', { name: '저장' }));

    expect(result.updateCourse).toHaveBeenCalledWith({ title: '자바 심화', category: '개발', description: '설명' });
    expect(await screen.findByText('저장했습니다.')).toBeInTheDocument();
  });

  it('확인 후 과정을 종료한다', async () => {
    const result = hookResult();
    mockedUseAdminCourse.mockReturnValue(result);
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByRole('button', { name: '과정 종료' }));
    const dialog = screen.getByRole('dialog');
    expect(dialog).toHaveTextContent('아직 종료되지 않은 회차도 모두 종료');
    await user.click(within(dialog).getByRole('button', { name: '과정 종료' }));

    expect(result.closeCourse).toHaveBeenCalled();
  });

  it('회차 종료가 실패하면 서버 메시지를 보여 준다', async () => {
    const result = hookResult({
      endSession: vi.fn().mockRejectedValue({ response: { data: { detail: '이미 종료된 회차입니다. id=10' } } }),
    });
    mockedUseAdminCourse.mockReturnValue(result);
    const user = userEvent.setup();
    renderPage();

    await user.click(within(screen.getAllByRole('row')[1]).getByRole('button', { name: '종료' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '종료' }));

    expect(result.endSession).toHaveBeenCalledWith(10);
    expect(await screen.findByText('이미 종료된 회차입니다. id=10')).toBeInTheDocument();
  });

  it('종료된 과정은 수정·회차 추가·종료를 막는다 (D-29)', () => {
    const base = hookResult();
    mockedUseAdminCourse.mockReturnValue({ ...base, data: { ...base.data!, status: 'CLOSED', sessions: [] } });

    renderPage();

    expect(screen.getByText('종료된 과정은 수정하거나 회차를 추가할 수 없습니다.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '과정 종료' })).toBeDisabled();
    expect(screen.getByRole('button', { name: '회차 추가' })).toBeDisabled();
    expect(screen.getByRole('button', { name: '저장' })).toBeDisabled();
  });
});
