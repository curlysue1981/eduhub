import { render, screen } from '@testing-library/react';
import { lazy } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import RemoteBoundary from './RemoteBoundary';

describe('RemoteBoundary', () => {
  it('remote 화면을 불러오지 못하면 그 자리에 안내 문구를 보여 준다', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const Broken = lazy(() => Promise.reject(new Error('Failed to fetch remoteEntry.js')));
    render(
      <MemoryRouter>
        <div>
          <p>상단 바</p>
          <RemoteBoundary>
            <Broken />
          </RemoteBoundary>
        </div>
      </MemoryRouter>,
    );

    expect(await screen.findByText('화면을 불러오지 못했습니다. 잠시 후 다시 시도하세요.')).toBeInTheDocument();
    expect(screen.getByText('상단 바')).toBeInTheDocument();
  });

  it('정상이면 화면을 그린다', async () => {
    const Ok = lazy(() => Promise.resolve({ default: () => <p>정상 화면</p> }));
    render(
      <MemoryRouter>
        <RemoteBoundary>
          <Ok />
        </RemoteBoundary>
      </MemoryRouter>,
    );
    expect(await screen.findByText('정상 화면')).toBeInTheDocument();
  });

  it('errorFallback을 주면 실패 시 기본 문구 대신 그것을 보여 준다', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const Broken = lazy(() => Promise.reject(new Error('fail')));
    render(
      <MemoryRouter>
        <RemoteBoundary errorFallback={<span>짧은 실패</span>}>
          <Broken />
        </RemoteBoundary>
      </MemoryRouter>,
    );
    expect(await screen.findByText('짧은 실패')).toBeInTheDocument();
    expect(screen.queryByText('화면을 불러오지 못했습니다. 잠시 후 다시 시도하세요.')).not.toBeInTheDocument();
  });

  it('로딩 중에는 기본 큰 스피너, fallback을 주면 그것을 보여 준다', () => {
    const Pending = lazy(() => new Promise<{ default: () => null }>(() => {}));
    const { unmount } = render(
      <MemoryRouter>
        <RemoteBoundary>
          <Pending />
        </RemoteBoundary>
      </MemoryRouter>,
    );
    expect(screen.getByLabelText('화면 불러오는 중')).toBeInTheDocument();
    unmount();

    render(
      <MemoryRouter>
        <RemoteBoundary fallback={<span>작은 로딩</span>}>
          <Pending />
        </RemoteBoundary>
      </MemoryRouter>,
    );
    expect(screen.getByText('작은 로딩')).toBeInTheDocument();
  });
});
