import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useParams } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useCourses } from '../hooks/useCourses';
import CourseListPage from './CourseListPage';

vi.mock('../hooks/useCourses', () => ({ useCourses: vi.fn() }));

const mockedUseCourses = vi.mocked(useCourses);

const loaded = {
  data: {
    content: [
      { id: 1, title: '자바 기초', category: '개발', status: 'OPEN' as const },
      { id: 2, title: '신임 팀장 코칭', category: '리더십', status: 'OPEN' as const },
    ],
    page: 0,
    size: 20,
    totalElements: 2,
  },
  loading: false,
  error: null,
};

function DetailProbe() {
  return <div>상세 화면 {useParams().id}</div>;
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={['/']}>
      <Routes>
        <Route path="/" element={<CourseListPage />} />
        <Route path="/courses/:id" element={<DetailProbe />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('CourseListPage', () => {
  beforeEach(() => {
    mockedUseCourses.mockReset();
  });

  it('목록을 렌더링한다', () => {
    mockedUseCourses.mockReturnValue(loaded);

    renderPage();

    expect(screen.getByText('자바 기초')).toBeInTheDocument();
    expect(screen.getByText('신임 팀장 코칭')).toBeInTheDocument();
    expect(screen.getByText('리더십')).toBeInTheDocument();
    expect(mockedUseCourses).toHaveBeenCalledWith({ keyword: '', category: '', page: 0, size: 20 });
  });

  it('에러 메시지를 보여 준다', () => {
    mockedUseCourses.mockReturnValue({ data: null, loading: false, error: new Error('Network Error') });

    renderPage();

    expect(screen.getByRole('alert')).toHaveTextContent('과정 목록을 불러오지 못했습니다: Network Error');
  });

  it('불러오는 중에는 진행 표시를 보여 준다', () => {
    mockedUseCourses.mockReturnValue({ data: null, loading: true, error: null });

    renderPage();

    expect(screen.getByRole('progressbar')).toBeInTheDocument();
  });

  it('검색하면 첫 페이지로 돌아간다', async () => {
    mockedUseCourses.mockReturnValue({ ...loaded, data: { ...loaded.data, totalElements: 100 } });
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByRole('button', { name: /next page/i }));
    expect(mockedUseCourses).toHaveBeenLastCalledWith(expect.objectContaining({ page: 1 }));

    await user.type(screen.getByLabelText('과정명'), '자바');
    await user.click(screen.getByRole('button', { name: '검색' }));
    expect(mockedUseCourses).toHaveBeenLastCalledWith({ keyword: '자바', category: '', page: 0, size: 20 });
  });

  it('행을 누르면 상세로 이동한다', async () => {
    mockedUseCourses.mockReturnValue(loaded);
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByText('신임 팀장 코칭'));

    expect(screen.getByText('상세 화면 2')).toBeInTheDocument();
  });
});
