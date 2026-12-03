import { Alert, Box, CircularProgress } from '@mui/material';
import { Component, type ErrorInfo, type ReactNode, Suspense } from 'react';
import { useLocation } from 'react-router-dom';

export const REMOTE_LOAD_ERROR = '화면을 불러오지 못했습니다. 잠시 후 다시 시도하세요.';

interface State {
  failed: boolean;
}

interface BoundaryProps {
  children: ReactNode;
  resetKey: string;
  errorFallback: ReactNode;
}

/** remote 화면을 불러오지 못했을 때(서버 꺼짐, 네트워크 오류 등) 그 자리에만 안내를 보여 주는 오류 경계. */
class ErrorBoundary extends Component<BoundaryProps, State> {
  state: State = { failed: false };

  static getDerivedStateFromError(): State {
    return { failed: true };
  }

  componentDidUpdate(prev: { resetKey: string }) {
    // 실패 상태는 경로(pathname)가 바뀌면 풀려 다시 시도한다. 같은 경로에서는 새로고침해야 다시 불러온다.
    // 정상일 때는 건드리지 않아 하위 경로 이동이 remount를 일으키지 않는다.
    if (this.state.failed && prev.resetKey !== this.props.resetKey) this.setState({ failed: false });
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('remote 화면 오류', error, info.componentStack);
  }

  render() {
    if (this.state.failed) return this.props.errorFallback;
    return this.props.children;
  }
}

interface Props {
  children: ReactNode;
  /** 불러오는 동안 보여 줄 내용. 기본은 큰 스피너 */
  fallback?: ReactNode;
  /** 불러오기에 실패했을 때 보여 줄 내용. 기본은 Alert */
  errorFallback?: ReactNode;
}

/** 오류 경계 + Suspense. React.lazy로 불러온 remote 화면을 감싼다. */
export default function RemoteBoundary({ children, fallback, errorFallback }: Props) {
  const { pathname } = useLocation();
  return (
    <ErrorBoundary
      resetKey={pathname}
      errorFallback={errorFallback ?? <Alert severity="error">{REMOTE_LOAD_ERROR}</Alert>}
    >
      <Suspense
        fallback={
          fallback ?? (
            <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
              <CircularProgress aria-label="화면 불러오는 중" />
            </Box>
          )
        }
      >
        {children}
      </Suspense>
    </ErrorBoundary>
  );
}
