import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { renderWithProviders } from '../test/renderWithProviders';
import { type UseCourseResult, useCourse } from '../hooks/useCourse';
import CourseDetailPage, { type RenderSessionAction } from './CourseDetailPage';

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
  reload: vi.fn(),
};

const openCourse: UseCourseResult = {
  ...loaded,
  data: { ...loaded.data, status: 'OPEN' },
};

const slot: RenderSessionAction = (s, ctx) => (
  <button type="button" onClick={ctx.onChanged}>
    {`슬롯 ${s.id}`}
  </button>
);

function renderAt(path: string, renderSessionAction?: RenderSessionAction) {
  return renderWithProviders(
    <Routes>
      <Route path="/" element={<div>목록 화면</div>} />
      <Route path="/courses/:id" element={<CourseDetailPage renderSessionAction={renderSessionAction} />} />
    </Routes>,
    { route: path },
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

  it('슬롯이 있으면 운영 중인 과정의 신청 열과 회차별 슬롯 내용을 보여 준다', () => {
    mockedUseCourse.mockReturnValue(openCourse);

    renderAt('/courses/1', slot);

    const table = screen.getByRole('table', { name: '회차 목록' });
    expect(within(table).getByRole('columnheader', { name: '신청' })).toBeInTheDocument();
    expect(within(table).getByRole('button', { name: '슬롯 10' })).toBeInTheDocument();
    expect(within(table).getByRole('button', { name: '슬롯 11' })).toBeInTheDocument();
  });

  it('슬롯이 없으면 신청 열이 없다', () => {
    mockedUseCourse.mockReturnValue(openCourse);

    renderAt('/courses/1');

    const table = screen.getByRole('table', { name: '회차 목록' });
    expect(within(table).queryByRole('columnheader', { name: '신청' })).not.toBeInTheDocument();
  });

  it('슬롯의 onChanged를 부르면 상세를 다시 불러온다', async () => {
    const reload = vi.fn();
    mockedUseCourse.mockReturnValue({ ...openCourse, reload });
    const user = userEvent.setup();
    renderAt('/courses/1', slot);

    await user.click(screen.getByRole('button', { name: '슬롯 10' }));

    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('종료된 과정은 슬롯이 있어도 신청 열이 없다 (D-25)', () => {
    mockedUseCourse.mockReturnValue(loaded);

    renderAt('/courses/1', slot);

    const table = screen.getByRole('table', { name: '회차 목록' });
    expect(within(table).queryByRole('columnheader', { name: '신청' })).not.toBeInTheDocument();
    expect(within(table).queryByRole('button', { name: /^슬롯/ })).not.toBeInTheDocument();
  });

  it('종료된 회차는 남은 자리에 숫자 대신 종료를 보여 준다 (D-62)', () => {
    mockedUseCourse.mockReturnValue({
      ...openCourse,
      data: {
        ...openCourse.data,
        sessions: [{ id: 12, startDate: '2026-01-05', place: '본사', capacity: 20, remainingSeats: 5, status: 'ENDED' }],
      },
    });

    renderAt('/courses/1');

    const row = within(screen.getByRole('table', { name: '회차 목록' })).getAllByRole('row')[1];
    expect(within(row).queryByText('5')).not.toBeInTheDocument();
    // 남은 자리 칸과 상태 칩이 "종료". 비활성 신청 버튼의 "종료"는 EnrollButton.test에서 확인한다
    expect(within(row).getAllByText('종료')).toHaveLength(2);
  });

  it('회차가 없으면 안내 문구를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ ...loaded, data: { ...loaded.data, sessions: [] } });

    renderAt('/courses/1');

    expect(screen.getByText('등록된 회차가 없습니다.')).toBeInTheDocument();
  });

  it('불러오는 중에는 진행 표시를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ ...loaded, data: null, loading: true });

    renderAt('/courses/1');

    expect(screen.getByRole('progressbar')).toBeInTheDocument();
  });

  it('과정이 없으면(404) 안내를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ ...loaded, data: null, notFound: true });

    renderAt('/courses/999');

    expect(screen.getByRole('alert')).toHaveTextContent('과정을 찾을 수 없습니다.');
  });

  it('id가 숫자가 아니면 조회하지 않고 안내를 보여 준다', () => {
    renderAt('/courses/abc');

    expect(mockedUseCourse).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent('과정을 찾을 수 없습니다.');
  });

  it('에러 메시지를 보여 준다', () => {
    mockedUseCourse.mockReturnValue({ ...loaded, data: null, error: new Error('Network Error') });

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
