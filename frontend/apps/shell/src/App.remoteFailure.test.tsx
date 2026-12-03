import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Link } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';
import { renderWithProviders } from './test/renderWithProviders';

// 목록 remote(course-mfe)와 신청 버튼 remote(enrollment-mfe)를 불러오지 못하는 상황. 상세 화면 자체는 열린다.
vi.mock('courseMfe/CourseListPage', () => {
  throw new Error('Failed to fetch dynamically imported module: courseMfe');
});
vi.mock('courseMfe/CourseDetailPage', () => ({
  default: ({
    renderSessionAction,
  }: {
    renderSessionAction?: (s: unknown, c: { onChanged: () => void }) => React.ReactNode;
  }) => (
    <div>
      <p>상세 화면</p>
      {renderSessionAction?.({ id: 10, status: 'RECRUITING' }, { onChanged: () => {} })}
    </div>
  ),
}));
vi.mock('courseMfe/AdminRoutes', () => ({ default: () => <div /> }));
vi.mock('enrollmentMfe/EnrollButton', () => {
  throw new Error('Failed to fetch dynamically imported module: enrollmentMfe');
});
vi.mock('enrollmentMfe/MyEnrollmentsPage', () => ({ default: () => <div /> }));
vi.mock('enrollmentMfe/RosterPage', () => ({ default: () => <div /> }));

const MESSAGE = '화면을 불러오지 못했습니다. 잠시 후 다시 시도하세요.';
const BUTTON_MESSAGE = '신청 버튼을 불러오지 못했습니다';

describe('remote 로딩 실패', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.spyOn(console, 'error').mockImplementation(() => {});
  });

  it('목록 remote가 실패해도 상단 바는 그대로고 목록 자리에만 안내가 뜬다', async () => {
    renderWithProviders(<App />, { route: '/' });
    expect(await screen.findByText(MESSAGE)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '교육과정' })).toBeInTheDocument();
  });

  it('신청 버튼 remote가 실패해도 상세는 보인다', async () => {
    renderWithProviders(<App />, { route: '/courses/1' });
    expect(await screen.findByText(BUTTON_MESSAGE)).toBeInTheDocument();
    expect(screen.getByText('상세 화면')).toBeInTheDocument();
    // 큰 Alert 대신 짧은 문구만 나온다
    expect(screen.queryByText(MESSAGE)).not.toBeInTheDocument();
  });

  it('목록이 실패한 뒤 다른 경로로 이동하면 실패 상태가 남지 않고 상세가 정상 렌더된다', async () => {
    const user = userEvent.setup();
    renderWithProviders(
      <>
        <App />
        <Link to="/courses/1">상세로</Link>
      </>,
      { route: '/' },
    );
    expect(await screen.findByText(MESSAGE)).toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: '상세로' }));

    expect(await screen.findByText('상세 화면')).toBeInTheDocument();
    // 상세 화면 자체의 실패 안내는 없고, 신청 버튼 슬롯만 짧은 문구로 실패한다
    expect(await screen.findByText(BUTTON_MESSAGE)).toBeInTheDocument();
    expect(screen.queryByText(MESSAGE)).not.toBeInTheDocument();
  });
});
