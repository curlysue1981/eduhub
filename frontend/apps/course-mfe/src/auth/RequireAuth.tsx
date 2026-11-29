import { Alert, Container } from '@mui/material';
import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from './AuthContext';

/** 로그인(admin이면 관리자)이 필요한 화면을 감싼다. 실제 차단은 백엔드 401·403이고 이 컴포넌트는 편의다 (D-48). */
export default function RequireAuth({ admin = false, children }: { admin?: boolean; children: ReactNode }) {
  const { user, isAdmin } = useAuth();
  const location = useLocation();
  if (!user) {
    return <Navigate to="/login" state={{ from: location.pathname + location.search }} replace />;
  }
  if (admin && !isAdmin) {
    return (
      <Container sx={{ py: 3 }}>
        <Alert severity="warning">관리자만 사용할 수 있는 화면입니다.</Alert>
      </Container>
    );
  }
  return <>{children}</>;
}
