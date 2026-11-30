import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { enrollmentApi } from '../api/clients';
import { tokenStore } from '../api/http';
import { renderWithProviders } from '../test/renderWithProviders';
import MyEnrollmentsPage from './MyEnrollmentsPage';

vi.mock('../api/clients', () => ({
  enrollmentApi: { getMyEnrollments: vi.fn(), cancelEnrollment: vi.fn() },
  authApi: { me: vi.fn(() => new Promise(() => {})), login: vi.fn() },
}));

const list = vi.mocked(enrollmentApi.getMyEnrollments);
const cancel = vi.mocked(enrollmentApi.cancelEnrollment);

function row(over: Record<string, unknown> = {}) {
  return {
    enrollmentId: 1,
    sessionId: 10,
    courseId: 5,
    courseTitle: '자바 기초',
    startDate: '2026-12-20',
    place: '본관 101',
    sessionStatus: 'RECRUITING',
    status: 'CONFIRMED',
    waitingNumber: null,
    appliedAt: '2026-11-01T09:30:00',
    cancellable: true,
    ...over,
  };
}

describe('MyEnrollmentsPage', () => {
  beforeEach(() => {
    list.mockReset();
    cancel.mockReset();
    localStorage.clear();
    tokenStore.set('t', { employeeId: 1, employeeNo: 'E1001', name: '김사원', role: 'EMPLOYEE' } as never);
  });

  it('처음에는 전체로 조회하고 과정 상세 링크를 보여 준다', async () => {
    list.mockResolvedValue({ data: [row()] } as never);
    renderWithProviders(<MyEnrollmentsPage />);

    expect(await screen.findByRole('link', { name: '자바 기초' })).toHaveAttribute('href', '/courses/5');
    expect(list).toHaveBeenCalledWith({ status: undefined });
    expect(screen.getByText('본관 101')).toBeInTheDocument();
  });

  it('탭을 누르면 해당 status로 조회한다', async () => {
    list.mockResolvedValue({ data: [] } as never);
    const user = userEvent.setup();
    renderWithProviders(<MyEnrollmentsPage />);
    await screen.findByText('신청 내역이 없습니다.');

    await user.click(screen.getByRole('tab', { name: '대기' }));

    await waitFor(() => expect(list).toHaveBeenLastCalledWith({ status: 'WAITING' }));
  });

  it('대기는 응답의 순번으로 "대기 N번"을 보여 준다', async () => {
    list.mockResolvedValue({ data: [row({ status: 'WAITING', waitingNumber: 3 })] } as never);
    renderWithProviders(<MyEnrollmentsPage />);

    expect(await screen.findByText('대기 3번')).toBeInTheDocument();
  });

  it('cancellable일 때만 취소 버튼을 보여 준다', async () => {
    list.mockResolvedValue({
      data: [
        row({ enrollmentId: 1, courseTitle: '가능', cancellable: true }),
        row({ enrollmentId: 2, courseTitle: '불가', cancellable: false }),
      ],
    } as never);
    renderWithProviders(<MyEnrollmentsPage />);

    await screen.findByRole('link', { name: '불가' });
    expect(screen.getAllByRole('button', { name: '신청 취소' })).toHaveLength(1);
  });

  it('취소 확인 후 API를 부르고 목록을 다시 불러온다', async () => {
    list.mockResolvedValueOnce({ data: [row()] } as never).mockResolvedValue({ data: [] } as never);
    cancel.mockResolvedValue({ data: {} } as never);
    const user = userEvent.setup();
    renderWithProviders(<MyEnrollmentsPage />);

    await user.click(await screen.findByRole('button', { name: '신청 취소' }));
    expect(cancel).not.toHaveBeenCalled();
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '취소하기' }));

    await waitFor(() => expect(cancel).toHaveBeenCalledWith({ enrollmentId: 1 }));
    expect(await screen.findByText('신청 내역이 없습니다.')).toBeInTheDocument();
    expect(list).toHaveBeenCalledTimes(2);
  });

  it('대화상자에서 닫기를 누르면 API를 부르지 않는다', async () => {
    list.mockResolvedValue({ data: [row()] } as never);
    const user = userEvent.setup();
    renderWithProviders(<MyEnrollmentsPage />);

    await user.click(await screen.findByRole('button', { name: '신청 취소' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '닫기' }));

    expect(cancel).not.toHaveBeenCalled();
  });

  it('취소 중에는 확인 버튼이 비활성이고 호출은 1회다', async () => {
    list.mockResolvedValue({ data: [row()] } as never);
    let resolve!: (v: unknown) => void;
    cancel.mockReturnValue(new Promise((r) => (resolve = r)) as never);
    const user = userEvent.setup();
    renderWithProviders(<MyEnrollmentsPage />);

    await user.click(await screen.findByRole('button', { name: '신청 취소' }));
    const confirm = within(screen.getByRole('dialog')).getByRole('button', { name: '취소하기' });
    await user.click(confirm);
    expect(confirm).toBeDisabled();
    fireEvent.click(confirm);
    expect(cancel).toHaveBeenCalledTimes(1);

    await act(async () => resolve({ data: {} }));
  });

  it('취소 오류는 detail을 보여 준다', async () => {
    list.mockResolvedValue({ data: [row()] } as never);
    cancel.mockRejectedValue({ response: { status: 409, data: { detail: '취소 기한이 지났습니다.' } } });
    const user = userEvent.setup();
    renderWithProviders(<MyEnrollmentsPage />);

    await user.click(await screen.findByRole('button', { name: '신청 취소' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '취소하기' }));

    expect(await screen.findByText('취소 기한이 지났습니다.')).toBeInTheDocument();
    // 실패해도 재조회하고, 오류 문구는 유지되며, 탭을 바꾸면 사라진다
    await waitFor(() => expect(list).toHaveBeenCalledTimes(2));
    expect(screen.getByText('취소 기한이 지났습니다.')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await user.click(screen.getByRole('tab', { name: '확정' }));
    await waitFor(() => expect(screen.queryByText('취소 기한이 지났습니다.')).not.toBeInTheDocument());
  });

  it('취소 후 재조회가 실패하면 기존 목록은 두고 새로 고침 실패를 알린다', async () => {
    list
      .mockResolvedValueOnce({ data: [row()] } as never)
      .mockRejectedValue({ response: { status: 500, data: { detail: '서버 오류' } } });
    cancel.mockResolvedValue({ data: {} } as never);
    const user = userEvent.setup();
    renderWithProviders(<MyEnrollmentsPage />);

    await user.click(await screen.findByRole('button', { name: '신청 취소' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '취소하기' }));

    expect(await screen.findByText(/목록을 새로 고치지 못했습니다/)).toHaveTextContent('서버 오류');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByRole('link', { name: '자바 기초' })).toBeInTheDocument();
  });

  it('빈 목록이면 안내 문구를 보여 준다', async () => {
    list.mockResolvedValue({ data: [] } as never);
    renderWithProviders(<MyEnrollmentsPage />);

    expect(await screen.findByText('신청 내역이 없습니다.')).toBeInTheDocument();
  });

  it('조회 오류는 detail을 보여 준다', async () => {
    list.mockRejectedValue({ response: { status: 500, data: { detail: '서버 오류' } } });
    renderWithProviders(<MyEnrollmentsPage />);

    expect(await screen.findByText('서버 오류')).toBeInTheDocument();
  });

  it('탭을 바꾸면 늦게 도착한 이전 탭 응답이 새 탭 결과를 덮지 않는다', async () => {
    let resolveAll!: (v: unknown) => void;
    list.mockImplementation((params) =>
      params?.status === 'WAITING'
        ? (Promise.resolve({ data: [row({ courseTitle: '대기 과정', status: 'WAITING', waitingNumber: 1 })] }) as never)
        : (new Promise((r) => (resolveAll = r)) as never),
    );
    const user = userEvent.setup();
    renderWithProviders(<MyEnrollmentsPage />);

    await user.click(screen.getByRole('tab', { name: '대기' }));
    expect(await screen.findByRole('link', { name: '대기 과정' })).toBeInTheDocument();

    await act(async () => resolveAll({ data: [row({ courseTitle: '전체 과정' })] }));

    expect(screen.queryByRole('link', { name: '전체 과정' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: '대기 과정' })).toBeInTheDocument();
  });

  it('다른 탭에서 계정이 바뀌면 이전 사용자의 목록을 지우고 다시 조회한다 (D-67)', async () => {
    list.mockResolvedValueOnce({ data: [row({ courseTitle: '김사원 과정' })] } as never);
    renderWithProviders(<MyEnrollmentsPage />);
    expect(await screen.findByRole('link', { name: '김사원 과정' })).toBeInTheDocument();

    list.mockResolvedValueOnce({ data: [row({ enrollmentId: 9, courseTitle: '이사원 과정' })] } as never);
    act(() => {
      tokenStore.set('t2', { employeeId: 2, employeeNo: 'E1002', name: '이사원', role: 'EMPLOYEE' } as never);
      window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.user' }));
    });

    expect(await screen.findByRole('link', { name: '이사원 과정' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: '김사원 과정' })).not.toBeInTheDocument();
    expect(list).toHaveBeenCalledTimes(2);
  });
});
