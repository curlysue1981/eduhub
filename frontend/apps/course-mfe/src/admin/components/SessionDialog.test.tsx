import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { today } from '../labels';
import SessionDialog from './SessionDialog';

const PAST = '2000-01-01';

describe('SessionDialog', () => {
  it('새 회차 값을 저장하고 닫는다', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    const onClose = vi.fn();
    const user = userEvent.setup();
    render(<SessionDialog open onClose={onClose} onSubmit={onSubmit} />);

    fireEvent.change(screen.getByLabelText(/시작일/), { target: { value: today() } });
    await user.type(screen.getByLabelText(/장소/), ' 본사 3층 ');
    await user.type(screen.getByLabelText(/정원/), '20');
    await user.click(screen.getByRole('button', { name: '저장' }));

    expect(onSubmit).toHaveBeenCalledWith({ startDate: today(), place: '본사 3층', capacity: 20 });
    expect(onClose).toHaveBeenCalled();
  });

  it('오늘 이전 시작일은 막는다 (D-29)', () => {
    render(<SessionDialog open onClose={vi.fn()} onSubmit={vi.fn()} />);

    fireEvent.change(screen.getByLabelText(/시작일/), { target: { value: PAST } });

    expect(screen.getByText('오늘 이전 날짜는 고를 수 없습니다.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '저장' })).toBeDisabled();
  });

  it('수정할 때 이미 지난 시작일을 그대로 두면 저장할 수 있다 (D-29)', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    const user = userEvent.setup();
    render(
      <SessionDialog
        open
        initial={{ startDate: PAST, place: '본사', capacity: 20 }}
        onClose={vi.fn()}
        onSubmit={onSubmit}
      />,
    );

    await user.clear(screen.getByLabelText(/정원/));
    await user.type(screen.getByLabelText(/정원/), '30');
    await user.click(screen.getByRole('button', { name: '저장' }));

    expect(onSubmit).toHaveBeenCalledWith({ startDate: PAST, place: '본사', capacity: 30 });
  });

  it('정원이 1 미만이면 막는다', async () => {
    const user = userEvent.setup();
    render(<SessionDialog open onClose={vi.fn()} onSubmit={vi.fn()} />);

    await user.type(screen.getByLabelText(/정원/), '0');

    expect(screen.getByText('1~500 사이의 정수를 입력하세요.')).toBeInTheDocument();
  });

  it('정원이 500을 넘으면 막고 500은 통과한다 (D-61)', async () => {
    const user = userEvent.setup();
    render(<SessionDialog open onClose={vi.fn()} onSubmit={vi.fn()} />);

    await user.type(screen.getByLabelText(/정원/), '501');
    expect(screen.getByText('1~500 사이의 정수를 입력하세요.')).toBeInTheDocument();

    await user.clear(screen.getByLabelText(/정원/));
    await user.type(screen.getByLabelText(/정원/), '500');
    expect(screen.queryByText('1~500 사이의 정수를 입력하세요.')).toBeNull();
  });

  it('저장이 실패하면 메시지를 보여 주고 닫지 않는다', async () => {
    const onSubmit = vi.fn().mockRejectedValue({ response: { data: { detail: '종료된 회차는 수정할 수 없습니다. id=10' } } });
    const onClose = vi.fn();
    const user = userEvent.setup();
    render(
      <SessionDialog
        open
        initial={{ startDate: today(), place: '본사', capacity: 20 }}
        onClose={onClose}
        onSubmit={onSubmit}
      />,
    );

    await user.click(screen.getByRole('button', { name: '저장' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('종료된 회차는 수정할 수 없습니다. id=10');
    expect(onClose).not.toHaveBeenCalled();
  });
});
