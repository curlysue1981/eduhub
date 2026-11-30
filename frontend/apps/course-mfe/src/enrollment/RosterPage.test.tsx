import { act, cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { courseAdminApi } from '../api/courseApi';
import { tokenStore } from '../api/http';
import { renderWithProviders } from '../test/renderWithProviders';
import RosterPage from './RosterPage';

vi.mock('../api/clients', () => ({
  authApi: { me: vi.fn(() => new Promise(() => {})), login: vi.fn() },
  enrollmentApi: {},
}));
vi.mock('../api/courseApi', () => ({
  courseAdminApi: { getRoster: vi.fn(), complete: vi.fn(), revertCompletion: vi.fn() },
  courseApi: {},
}));

const getRoster = vi.mocked(courseAdminApi.getRoster);
const complete = vi.mocked(courseAdminApi.complete);
const revert = vi.mocked(courseAdminApi.revertCompletion);

function entry(over: Record<string, unknown> = {}) {
  return {
    enrollmentId: 1,
    employeeId: 101,
    employeeNo: 'E1001',
    name: '김사원',
    status: 'CONFIRMED',
    appliedAt: '2026-11-01T09:30:00',
    waitingNumber: null,
    ...over,
  };
}

function roster(over: Record<string, unknown> = {}) {
  return {
    sessionId: 10,
    courseId: 5,
    courseTitle: '자바 기초',
    startDate: '2026-11-01',
    place: '본관 101',
    capacity: 20,
    sessionStatus: 'ENDED',
    completionAvailable: true,
    enrolled: [
      entry(),
      entry({ enrollmentId: 2, employeeId: 102, employeeNo: 'E1002', name: '이사원', status: 'COMPLETED' }),
      entry({ enrollmentId: 3, employeeId: 103, employeeNo: null, name: null }),
    ],
    waiting: [entry({ enrollmentId: 4, employeeId: 104, employeeNo: 'E1004', name: '박대기', status: 'WAITING', waitingNumber: 2 })],
    ...over,
  };
}

function renderPage(route = '/admin/sessions/10/roster') {
  return renderWithProviders(
    <Routes>
      <Route path="/admin/sessions/:sessionId/roster" element={<RosterPage />} />
    </Routes>,
    { route },
  );
}

describe('RosterPage', () => {
  beforeEach(() => {
    getRoster.mockReset();
    complete.mockReset();
    revert.mockReset();
    localStorage.clear();
    tokenStore.set('t', { employeeId: 1, employeeNo: 'A0001', name: '관리자', role: 'ADMIN' } as never);
  });

  it('머리, 신청자, 대기자(응답의 순번)를 보여 준다', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    renderPage();

    expect(await screen.findByRole('link', { name: '자바 기초' })).toHaveAttribute('href', '/admin/courses/5');
    expect(getRoster).toHaveBeenCalledWith({ sessionId: 10 });
    expect(screen.getByText(/정원 20명/)).toBeInTheDocument();
    expect(screen.getByText('E1001')).toBeInTheDocument();
    expect(screen.getByText('수료')).toBeInTheDocument();
    // 계정 없는 사원은 "-"
    const noAccountRow = screen.getAllByRole('row')[3];
    expect(within(noAccountRow).getAllByText('-')).toHaveLength(2);
    const waitingRow = screen.getByText('박대기').closest('tr')!;
    expect(within(waitingRow).getByText('2')).toBeInTheDocument();
  });

  it('머리 체크박스로 전체 선택하고 선택한 ID로 한 번 수료 처리한다', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    complete.mockResolvedValue({ data: { processed: [101, 102, 103], failed: [] } } as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');
    expect(screen.getByRole('button', { name: '수료 처리' })).toBeDisabled();

    await user.click(screen.getByRole('checkbox', { name: '전체 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 처리' }));

    expect(complete).toHaveBeenCalledTimes(1);
    expect(complete).toHaveBeenCalledWith({ sessionId: 10, completionRequest: { employeeIds: [101, 102, 103] } });
    expect(await screen.findByText('3명을 수료 처리했습니다.')).toBeInTheDocument();
  });

  it('부분 성공이면 실패한 사람과 사유를 정확히 대응해 보여 주고, 다시 불러오며 선택을 해제한다', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    complete.mockResolvedValue({
      data: { processed: [101], failed: [{ employeeId: 102, reason: 'ALREADY_COMPLETED' }, { employeeId: 103, reason: 'CANCELLED' }] },
    } as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');

    await user.click(screen.getByRole('checkbox', { name: '전체 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 처리' }));

    expect(await screen.findByText('1명을 수료 처리했습니다.')).toBeInTheDocument();
    expect(screen.getByText('E1002 이사원: 이미 수료')).toBeInTheDocument();
    expect(screen.getByText('- -: 취소됨')).toBeInTheDocument();
    await waitFor(() => expect(getRoster).toHaveBeenCalledTimes(2));
    expect(screen.getByRole('checkbox', { name: '전체 선택' })).not.toBeChecked();
    expect(screen.getByRole('button', { name: '수료 처리' })).toBeDisabled();
  });

  it('처리 중에는 두 버튼이 비활성이고 중복 요청하지 않는다', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    let finish: (v: unknown) => void = () => {};
    complete.mockReturnValue(new Promise((r) => (finish = r)) as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');

    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 처리' }));

    expect(screen.getByRole('button', { name: '수료 처리' })).toBeDisabled();
    expect(screen.getByRole('button', { name: '수료 취소' })).toBeDisabled();
    finish({ data: { processed: [101], failed: [] } });
    expect(await screen.findByText('1명을 수료 처리했습니다.')).toBeInTheDocument();
    expect(complete).toHaveBeenCalledTimes(1);
  });

  it('수료 취소는 revertCompletion을 부르고 결과를 보여 준다', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    revert.mockResolvedValue({ data: { processed: [], failed: [{ employeeId: 101, reason: 'NOT_COMPLETED' }] } } as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');

    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 취소' }));

    expect(revert).toHaveBeenCalledWith({ sessionId: 10, completionRequest: { employeeIds: [101] } });
    expect(await screen.findByText('0명의 수료를 취소했습니다.')).toBeInTheDocument();
    expect(screen.getByText('E1001 김사원: 수료 상태가 아님')).toBeInTheDocument();
  });

  it('completionAvailable이 false면 두 버튼이 비활성이고 안내를 보여 준다', async () => {
    getRoster.mockResolvedValue({ data: roster({ completionAvailable: false }) } as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');

    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));

    expect(screen.getByRole('button', { name: '수료 처리' })).toBeDisabled();
    expect(screen.getByRole('button', { name: '수료 취소' })).toBeDisabled();
    expect(
      screen.getByText('종료된 회차에서만 수료 처리할 수 있습니다. 시작일 전에 종료(폐강)된 회차는 수료할 수 없습니다.'),
    ).toBeInTheDocument();
  });

  it('409는 detail을 보여 주고 명단을 다시 불러온다', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    complete.mockRejectedValue({ response: { data: { detail: '종료된 회차에서만 수료 처리할 수 있습니다. id=10' } } });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');

    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 처리' }));

    expect(await screen.findByText('종료된 회차에서만 수료 처리할 수 있습니다. id=10')).toBeInTheDocument();
    await waitFor(() => expect(getRoster).toHaveBeenCalledTimes(2));
  });

  it('다시 불러온 명단에 없는 사람은 선택에서 빠진다', async () => {
    getRoster.mockResolvedValueOnce({ data: roster() } as never);
    getRoster.mockResolvedValueOnce({ data: roster({ enrolled: [entry({ employeeId: 102, employeeNo: 'E1002', name: '이사원' })] }) } as never);
    complete.mockResolvedValue({ data: { processed: [], failed: [] } } as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');

    // 101 선택 후 102만 남은 명단으로 갱신되면 101은 보내지 않는다
    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));
    await user.click(screen.getByRole('checkbox', { name: 'E1002 이사원 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 처리' }));
    await waitFor(() => expect(screen.queryByText('E1001')).toBeNull());

    expect(complete).toHaveBeenCalledWith({ sessionId: 10, completionRequest: { employeeIds: [101, 102] } });
    expect(screen.getByRole('button', { name: '수료 처리' })).toBeDisabled();
  });

  it('다시 불러오기가 실패하면 알린다', async () => {
    getRoster.mockResolvedValueOnce({ data: roster() } as never);
    getRoster.mockRejectedValueOnce({ response: { data: { detail: '서버 오류' } } });
    complete.mockResolvedValue({ data: { processed: [101], failed: [] } } as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');

    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 처리' }));

    expect(await screen.findByText(/명단을 새로 고치지 못했습니다/)).toHaveTextContent('서버 오류');
    expect(screen.getByText('E1001')).toBeInTheDocument();
  });

  it('회차 ID가 올바르지 않으면 호출하지 않고 안내한다', () => {
    renderPage('/admin/sessions/abc/roster');

    expect(screen.getByText('잘못된 회차입니다.')).toBeInTheDocument();
    expect(getRoster).not.toHaveBeenCalled();
  });

  it('처리 중 화면을 떠나도 끝난 뒤 명단을 다시 불러오지 않는다', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    let finish: (v: unknown) => void = () => {};
    complete.mockReturnValue(new Promise((r) => (finish = r)) as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');
    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '수료 처리' }));

    cleanup();
    finish({ data: { processed: [101], failed: [] } });
    await new Promise((r) => setTimeout(r, 20));

    expect(getRoster).toHaveBeenCalledTimes(1);
  });

  it('404는 detail을 보여 준다', async () => {
    getRoster.mockRejectedValue({ response: { status: 404, data: { detail: '회차를 찾을 수 없습니다. id=10' } } });
    renderPage();

    expect(await screen.findByText('회차를 찾을 수 없습니다. id=10')).toBeInTheDocument();
  });

  it('다른 탭에서 계정이 바뀌면 선택과 결과를 비우고 명단을 다시 조회한다 (D-67)', async () => {
    getRoster.mockResolvedValue({ data: roster() } as never);
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('E1001');
    await user.click(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' }));
    expect(screen.getByRole('button', { name: '수료 처리' })).toBeEnabled();

    act(() => {
      tokenStore.set('t2', { employeeId: 2, employeeNo: 'A0002', name: '관리자2', role: 'ADMIN' } as never);
      window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.user' }));
    });

    await waitFor(() => expect(getRoster).toHaveBeenCalledTimes(2));
    await screen.findByText('E1001');
    expect(screen.getByRole('checkbox', { name: 'E1001 김사원 선택' })).not.toBeChecked();
    expect(screen.getByRole('button', { name: '수료 처리' })).toBeDisabled();
  });
});
