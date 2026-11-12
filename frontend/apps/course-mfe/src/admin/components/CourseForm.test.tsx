import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import CourseForm from './CourseForm';

describe('CourseForm', () => {
  it('앞뒤 공백을 지우고 빈 설명은 빼서 저장한다. 분류는 목록에 없는 값도 된다', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    const user = userEvent.setup();
    render(<CourseForm submitLabel="등록" onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText(/과정명/), '  자바 기초 ');
    await user.type(screen.getByLabelText(/분류/), '새 분류');
    await user.click(screen.getByRole('button', { name: '등록' }));

    expect(onSubmit).toHaveBeenCalledWith({ title: '자바 기초', category: '새 분류', description: undefined });
  }, 15_000); // Autocomplete에 한글을 입력하는 테스트라 전체 실행 부하에서 기본 5초를 넘길 수 있다

  it('필수 값이 비어 있으면 저장할 수 없다', () => {
    render(<CourseForm submitLabel="등록" onSubmit={vi.fn()} />);

    expect(screen.getByRole('button', { name: '등록' })).toBeDisabled();
  });

  it('저장이 실패하면 ProblemDetail의 detail을 보여 준다', async () => {
    const onSubmit = vi.fn().mockRejectedValue({ response: { data: { detail: '종료된 과정은 수정할 수 없습니다. id=1' } } });
    const user = userEvent.setup();
    render(
      <CourseForm
        initial={{ title: '자바', category: '개발', description: '' }}
        submitLabel="저장"
        onSubmit={onSubmit}
      />,
    );

    await user.click(screen.getByRole('button', { name: '저장' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('종료된 과정은 수정할 수 없습니다. id=1');
  });

  it('disabled면 입력과 저장을 막는다', () => {
    render(
      <CourseForm
        initial={{ title: '자바', category: '개발', description: '' }}
        submitLabel="저장"
        disabled
        onSubmit={vi.fn()}
      />,
    );

    expect(screen.getByLabelText(/과정명/)).toBeDisabled();
    expect(screen.getByRole('button', { name: '저장' })).toBeDisabled();
  });
});
