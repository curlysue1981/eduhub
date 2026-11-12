import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { type UseCourseResult, useCourse } from '../hooks/useCourse';
import CourseDetailPage from './CourseDetailPage';

vi.mock('../hooks/useCourse', () => ({ useCourse: vi.fn() }));

const mockedUseCourse = vi.mocked(useCourse);

const loaded: UseCourseResult = {
  data: {
    id: 1,
    title: '자바 기초',
    category: '개발',
    description: '자바 입문 과정',
    status: 'CLOSED',
    sessions: [
      { id: 10, startDate: '2026-12-01', place: '본사 3층', capacity: 20, remainingSeats: 17, status: 'RECRUITING' },
      { id: 11, startDate: '2027-01-05', place: '온라인', capacity: 30, remainingSeats: 0, status: 'REGISTRATION_CLOSED' },
    ],
  },
  loading: false,
  notFound: false,
  error: null,
};

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/" element={<div>목록 화면</div>} />
        <Route path="/courses/:id" element={<CourseDetailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('CourseDetailPage', () => {
  beforeEach(() => {
    mockedUseCourse.mockReset();
  });

  it('과정 정보와 회차의 일정·장소·정원·남은 자리를 보여 준다', () => {
    mockedUseCourse.mockReturnValue(loaded);

    renderAt('/courses/1');

    expect(mockedUseCourse).toHaveBeenCalledWith(1);
    expect(screen.getByRole('heading', { name: '자바 기초' })).toBeInTheDocument();
    expect(screen.getByText('개발')).toBeInTheDocument();
    expect(screen.getByText('자바 입문 과정')).toBeInTheDocument();
    // 종료된 과정도 상세를 보여 준다 (D-25)
    expect(screen.getAllByText('종료')[0]).toBeInTheDocument();

    const rows = within(screen.getByRole('table', { name: '회차 목록' })).getAllByRole('row');
    expect(rows).toHaveLength(3);
    const first = within(rows[1]);
    expect(first.getByText('2026-12-01')).toBeInTheDocument();
    expect(first.getByText('본사 3층')).toBeInTheDocument();
    expect(first.getByText('20')).toBeInTheDocument();
    expect(first.getByText('17')).toBeInTheDocument();
    expect(first.getByText('모집 중')).toBeInTheDocument();
    expect(within(rows[2]).getByText('신청 마감')).toBeInTheDocument();
  });

  it('회차가 없으면 안내 문구를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ ...loaded, data: { ...loaded.data, sessions: [] } });

    renderAt('/courses/1');

    expect(screen.getByText('등록된 회차가 없습니다.')).toBeInTheDocument();
  });

  it('불러오는 중에는 진행 표시를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ data: null, loading: true, notFound: false, error: null });

    renderAt('/courses/1');

    expect(screen.getByRole('progressbar')).toBeInTheDocument();
  });

  it('과정이 없으면(404) 안내를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ data: null, loading: false, notFound: true, error: null });

    renderAt('/courses/999');

    expect(screen.getByRole('alert')).toHaveTextContent('과정을 찾을 수 없습니다.');
  });

  it('id가 숫자가 아니면 조회하지 않고 안내를 보여 준다', () => {
    renderAt('/courses/abc');

    expect(mockedUseCourse).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent('과정을 찾을 수 없습니다.');
  });

  it('에러 메시지를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ data: null, loading: false, notFound: false, error: new Error('Network Error') });

    renderAt('/courses/1');

    expect(screen.getByRole('alert')).toHaveTextContent('과정을 불러오지 못했습니다: Network Error');
  });

  it('목록으로 버튼을 누르면 목록으로 돌아간다', async () => {
    mockedUseCourse.mockReturnValue(loaded);
    const user = userEvent.setup();
    renderAt('/courses/1');

    await user.click(screen.getByRole('link', { name: '← 목록으로' }));

    expect(screen.getByText('목록 화면')).toBeInTheDocument();
  });
});
