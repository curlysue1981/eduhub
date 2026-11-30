import { act, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { enrollmentApi } from '../api/clients';
import { tokenStore } from '../api/http';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { AuthProvider } from '../auth/AuthContext';
import { renderWithProviders } from '../test/renderWithProviders';
import { EnrollButton } from './EnrollButton';

vi.mock('../api/clients', () => ({
  enrollmentApi: { applyEnrollment: vi.fn() },
  authApi: { me: vi.fn(() => new Promise(() => {})), login: vi.fn() },
}));

const apply = vi.mocked(enrollmentApi.applyEnrollment);

function LocationState() {
  const l = useLocation();
  return <div data-testid="loc">{`${l.pathname}|${(l.state as { from?: string } | null)?.from ?? ''}`}</div>;
}

function login() {
  tokenStore.set('t', { employeeId: 1, employeeNo: 'E1001', name: '김사원', role: 'EMPLOYEE' } as never);
}

describe('EnrollButton', () => {
  beforeEach(() => {
    apply.mockReset();
    localStorage.clear();
  });

  it('비로그인이면 로그인 후 신청 링크를 보여 준다', () => {
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="RECRUITING" />);

    expect(screen.getByRole('link', { name: '로그인 후 신청' })).toHaveAttribute('href', '/login');
  });

  it('로그인 링크는 현재 경로를 from으로 넘긴다', async () => {
    const user = userEvent.setup();
    renderWithProviders(
      <>
        <EnrollButton sessionId={10} sessionStatus="RECRUITING" />
        <LocationState />
      </>,
      { route: '/courses/1?tab=sessions' },
    );

    await user.click(screen.getByRole('link', { name: '로그인 후 신청' }));

    expect(screen.getByTestId('loc')).toHaveTextContent('/login|/courses/1?tab=sessions');
  });

  it('응답을 기다리는 동안 버튼이 비활성이고 클릭 1회에 호출 1회다', async () => {
    login();
    let resolve!: (v: unknown) => void;
    apply.mockReturnValue(new Promise((r) => (resolve = r)) as never);
    const user = userEvent.setup();
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="RECRUITING" />);

    await user.click(screen.getByRole('button', { name: '신청' }));
    expect(screen.getByRole('button', { name: '신청' })).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: '신청' }));
    expect(apply).toHaveBeenCalledTimes(1);

    await act(async () => resolve({ data: { status: 'CONFIRMED', waitingNumber: null } }));
    expect(await screen.findByText('신청이 확정되었습니다.')).toBeInTheDocument();
  });

  it('신청 후 회차가 마감으로 바뀌어도 결과 문구가 남는다', async () => {
    login();
    apply.mockResolvedValue({ data: { status: 'CONFIRMED', waitingNumber: null } } as never);
    const user = userEvent.setup();
    const { rerender } = renderWithProviders(<EnrollButton sessionId={10} sessionStatus="RECRUITING" />);
    await user.click(screen.getByRole('button', { name: '신청' }));
    await screen.findByText('신청이 확정되었습니다.');

    rerender(
      <MemoryRouter>
        <AuthProvider>
          <EnrollButton sessionId={10} sessionStatus="REGISTRATION_CLOSED" />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('button', { name: '신청 마감' })).toBeDisabled();
    expect(screen.getByText('신청이 확정되었습니다.')).toBeInTheDocument();
  });

  it('모집 중이 아니면 비활성이다', () => {
    login();
    const { unmount } = renderWithProviders(<EnrollButton sessionId={10} sessionStatus="REGISTRATION_CLOSED" />);
    expect(screen.getByRole('button', { name: '신청 마감' })).toBeDisabled();
    unmount();
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="ENDED" />);
    expect(screen.getByRole('button', { name: '종료' })).toBeDisabled();
  });

  it('비로그인이어도 모집 중이 아니면 로그인 링크 없이 비활성이다', () => {
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="REGISTRATION_CLOSED" />);

    expect(screen.queryByRole('link', { name: '로그인 후 신청' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: '신청 마감' })).toBeDisabled();
  });

  it('확정되면 확정 문구를 보여 주고 onEnrolled를 부른다', async () => {
    login();
    apply.mockResolvedValue({ data: { status: 'CONFIRMED', waitingNumber: null } } as never);
    const onEnrolled = vi.fn();
    const user = userEvent.setup();
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="RECRUITING" onEnrolled={onEnrolled} />);

    await user.click(screen.getByRole('button', { name: '신청' }));

    expect(await screen.findByText('신청이 확정되었습니다.')).toBeInTheDocument();
    expect(apply).toHaveBeenCalledWith({ sessionId: 10 });
    expect(onEnrolled).toHaveBeenCalledTimes(1);
  });

  it('대기이면 응답의 순번을 보여 준다', async () => {
    login();
    apply.mockResolvedValue({ data: { status: 'WAITING', waitingNumber: 3 } } as never);
    const user = userEvent.setup();
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="RECRUITING" />);

    await user.click(screen.getByRole('button', { name: '신청' }));

    expect(await screen.findByText('대기 3번으로 등록되었습니다.')).toBeInTheDocument();
  });

  it('409 detail을 그대로 보여 주고 onEnrolled는 부르지 않는다', async () => {
    login();
    apply.mockRejectedValue({ response: { status: 409, data: { detail: '이미 신청한 회차입니다.' } } });
    const onEnrolled = vi.fn();
    const user = userEvent.setup();
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="RECRUITING" onEnrolled={onEnrolled} />);

    await user.click(screen.getByRole('button', { name: '신청' }));

    expect(await screen.findByText('이미 신청한 회차입니다.')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: '신청' })).toBeEnabled());
    expect(onEnrolled).not.toHaveBeenCalled();
  });

  it('다른 탭에서 계정이 바뀌면 이전 사용자의 결과 문구가 사라진다 (D-67)', async () => {
    login();
    apply.mockResolvedValue({ data: { status: 'CONFIRMED' } } as never);
    const user = userEvent.setup();
    renderWithProviders(<EnrollButton sessionId={10} sessionStatus="RECRUITING" />);
    await user.click(screen.getByRole('button', { name: '신청' }));
    expect(await screen.findByText('신청이 확정되었습니다.')).toBeInTheDocument();

    act(() => {
      tokenStore.set('t2', { employeeId: 2, employeeNo: 'E1002', name: '이사원', role: 'EMPLOYEE' } as never);
      window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.user' }));
    });

    await waitFor(() => expect(screen.queryByText('신청이 확정되었습니다.')).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: '신청' })).toBeEnabled();
  });
});
