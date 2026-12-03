import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';
import { authApi, tokenStore } from '@eduhub/api-client';
import { renderWithProviders } from './test/renderWithProviders';

// remote 모듈은 가짜 화면으로 대체한다. 새로 마운트되는지(= key가 바뀌었는지)를 마운트 번호로 확인한다.
const mounts = vi.hoisted(() => ({ my: 0, roster: 0 }));

vi.mock('@eduhub/api-client', async (orig) => ({
  ...(await orig<typeof import('@eduhub/api-client')>()),
  authApi: { login: vi.fn(), me: vi.fn() },
}));
vi.mock('courseMfe/AdminRoutes', () => ({ default: () => <div>관리 화면</div> }));
vi.mock('courseMfe/CourseListPage', () => ({ default: () => <div>목록 화면</div> }));
// 상세 화면은 슬롯만 확인한다: 첫 회차(id 10, 모집 중)의 슬롯 내용을 그리고, onChanged 호출 여부를 문구로 보여 준다
vi.mock('courseMfe/CourseDetailPage', async () => {
  const { useState } = await import('react');
  return {
    default: function FakeCourseDetailPage({
      renderSessionAction,
    }: {
      renderSessionAction?: (s: unknown, c: { onChanged: () => void }) => ReactNode;
    }) {
      const [reloaded, setReloaded] = useState(false);
      return (
        <div>
          {renderSessionAction?.({ id: 10, status: 'RECRUITING' }, { onChanged: () => setReloaded(true) })}
          {reloaded && <span>다시 불러옴</span>}
        </div>
      );
    },
  };
});
// 신청 버튼: shell이 넘긴 sessionId·sessionStatus·loggedIn을 그리고, 클릭하면 onEnrolled를 부른다.
// 결과 문구는 자체 상태(key가 바뀌면 사라져야 함)
vi.mock('enrollmentMfe/EnrollButton', async () => {
  const { Link } = await import('react-router-dom');
  const { useState } = await import('react');
  return {
    default: function FakeEnrollButton({
      loggedIn,
      sessionId,
      sessionStatus,
      onEnrolled,
    }: {
      loggedIn: boolean;
      sessionId: number;
      sessionStatus: string;
      onEnrolled?: () => void;
    }) {
      const [done, setDone] = useState(false);
      if (!loggedIn) return <Link to="/login">로그인 후 신청</Link>;
      return (
        <div>
          <span>{`회차 ${sessionId} / ${sessionStatus}`}</span>
          <button
            type="button"
            onClick={() => {
              setDone(true);
              onEnrolled?.();
            }}
          >
            신청
          </button>
          {done && <span>신청이 확정되었습니다.</span>}
        </div>
      );
    },
  };
});
vi.mock('enrollmentMfe/MyEnrollmentsPage', async () => {
  const { useState } = await import('react');
  return {
    default: function FakeMyEnrollmentsPage() {
      const [n] = useState(() => ++mounts.my);
      return <h1>{`내 신청 내역 #${n}`}</h1>;
    },
  };
});
vi.mock('enrollmentMfe/RosterPage', async () => {
  const { useState } = await import('react');
  return {
    default: function FakeRosterPage() {
      const [n] = useState(() => ++mounts.roster);
      const [checked, setChecked] = useState(false);
      return (
        <div>
          <h1>{`회차 명단 #${n}`}</h1>
          <input type="checkbox" aria-label="선택" checked={checked} onChange={(e) => setChecked(e.target.checked)} />
        </div>
      );
    },
  };
});

describe('App 라우팅', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.me).mockReset();
  });

  it('비로그인이 /admin/courses에 가면 로그인 화면으로 간다', () => {
    renderWithProviders(<App />, { route: '/admin/courses' });
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByText('관리 화면')).not.toBeInTheDocument();
  });

  it('비로그인이 /my/enrollments에 가면 로그인 화면으로 간다', () => {
    renderWithProviders(<App />, { route: '/my/enrollments' });
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: /내 신청 내역/ })).not.toBeInTheDocument();
  });

  it('사원이 /admin/courses에 가면 안내 문구를 본다', () => {
    const me = { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderWithProviders(<App />, { route: '/admin/courses' });
    expect(screen.getByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.queryByText('관리 화면')).not.toBeInTheDocument();
  });

  it('비로그인이 명단 화면에 가면 로그인 화면으로 간다', () => {
    renderWithProviders(<App />, { route: '/admin/sessions/10/roster' });
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByText('관리 화면')).not.toBeInTheDocument();
  });

  it('사원이 명단 화면에 가면 안내 문구를 본다', () => {
    const me = { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderWithProviders(<App />, { route: '/admin/sessions/10/roster' });
    expect(screen.getByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: /회차 명단/ })).not.toBeInTheDocument();
  });

  it('관리자는 관리 화면을 본다', async () => {
    const me = { employeeId: 1, employeeNo: 'A0001', name: '관리자', role: 'ADMIN' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderWithProviders(<App />, { route: '/admin/courses' });
    expect(await screen.findByText('관리 화면')).toBeInTheDocument();
  });

  it('비로그인이 / 에 가면 목록 remote 화면과 상단 바가 보인다', async () => {
    renderWithProviders(<App />, { route: '/' });
    expect(await screen.findByText('목록 화면')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '교육과정' })).toBeInTheDocument();
  });

  it('비로그인이 상세에 가면 신청 슬롯에 로그인 후 신청 링크가 보인다 (loggedIn 전달)', async () => {
    renderWithProviders(<App />, { route: '/courses/1' });
    expect(await screen.findByRole('link', { name: '로그인 후 신청' })).toHaveAttribute('href', '/login');
    expect(screen.queryByRole('button', { name: '신청' })).not.toBeInTheDocument();
  });

  it('로그인했으면 상세 슬롯에 신청 버튼이 보인다', async () => {
    const me = { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderWithProviders(<App />, { route: '/courses/1' });
    expect(await screen.findByRole('button', { name: '신청' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: '로그인 후 신청' })).not.toBeInTheDocument();
  });

  it('shell이 회차 id·상태를 신청 버튼에 넘기고, 신청 후 onChanged를 호출한다', async () => {
    const me = { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    const user = userEvent.setup();
    renderWithProviders(<App />, { route: '/courses/1' });

    expect(await screen.findByText('회차 10 / RECRUITING')).toBeInTheDocument();
    expect(screen.queryByText('다시 불러옴')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: '신청' }));

    expect(await screen.findByText('다시 불러옴')).toBeInTheDocument();
  });

  describe('다른 탭에서 계정이 바뀌면 (D-67, D-70)', () => {
    const kim = { employeeId: 1, employeeNo: 'E1001', name: '김사원', role: 'EMPLOYEE' };
    const lee = { employeeId: 2, employeeNo: 'E1002', name: '이사원', role: 'EMPLOYEE' };
    const admin1 = { employeeId: 1, employeeNo: 'A0001', name: '관리자', role: 'ADMIN' };
    const admin2 = { employeeId: 2, employeeNo: 'A0002', name: '관리자2', role: 'ADMIN' };

    beforeEach(() => {
      mounts.my = 0;
      mounts.roster = 0;
    });

    function switchTo(user: object) {
      act(() => {
        tokenStore.set('t2', user as never);
        window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.user' }));
      });
    }

    it('이전 사용자의 신청 결과 문구가 상세에서 사라진다', async () => {
      tokenStore.set('t', kim as never);
      vi.mocked(authApi.me).mockResolvedValue({ data: kim } as never);
      const user = userEvent.setup();
      renderWithProviders(<App />, { route: '/courses/1' });
      await user.click(await screen.findByRole('button', { name: '신청' }));
      expect(await screen.findByText('신청이 확정되었습니다.')).toBeInTheDocument();

      switchTo(lee);

      await waitFor(() => expect(screen.queryByText('신청이 확정되었습니다.')).not.toBeInTheDocument());
      expect(screen.getByRole('button', { name: '신청' })).toBeEnabled();
    });

    it('내 신청 내역 화면은 새로 마운트된다', async () => {
      tokenStore.set('t', kim as never);
      vi.mocked(authApi.me).mockResolvedValue({ data: kim } as never);
      renderWithProviders(<App />, { route: '/my/enrollments' });
      expect(await screen.findByRole('heading', { name: '내 신청 내역 #1' })).toBeInTheDocument();

      switchTo(lee);

      expect(await screen.findByRole('heading', { name: '내 신청 내역 #2' })).toBeInTheDocument();
      expect(screen.queryByRole('heading', { name: '내 신청 내역 #1' })).not.toBeInTheDocument();
    });

    it('회차 명단 화면은 선택을 비우고 새로 마운트된다', async () => {
      tokenStore.set('t', admin1 as never);
      vi.mocked(authApi.me).mockResolvedValue({ data: admin1 } as never);
      const user = userEvent.setup();
      renderWithProviders(<App />, { route: '/admin/sessions/10/roster' });
      await user.click(await screen.findByRole('checkbox', { name: '선택' }));
      expect(screen.getByRole('checkbox', { name: '선택' })).toBeChecked();

      switchTo(admin2);

      expect(await screen.findByRole('heading', { name: '회차 명단 #2' })).toBeInTheDocument();
      expect(screen.getByRole('checkbox', { name: '선택' })).not.toBeChecked();
    });
  });
});
