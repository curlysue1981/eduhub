import { CircularProgress, Typography } from '@mui/material';
import { lazy } from 'react';
import { Route, Routes } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import LoginPage from './auth/LoginPage';
import RequireAuth from './auth/RequireAuth';
import AppHeader from './layout/AppHeader';
import RemoteBoundary from './RemoteBoundary';

// 화면은 실행 중에 remote에서 불러온다 (타입은 remotes.d.ts)
const CourseListPage = lazy(() => import('courseMfe/CourseListPage'));
const CourseDetailPage = lazy(() => import('courseMfe/CourseDetailPage'));
const AdminRoutes = lazy(() => import('courseMfe/AdminRoutes'));
const EnrollButton = lazy(() => import('enrollmentMfe/EnrollButton'));
const MyEnrollmentsPage = lazy(() => import('enrollmentMfe/MyEnrollmentsPage'));
const RosterPage = lazy(() => import('enrollmentMfe/RosterPage'));

const BUTTON_LOAD_ERROR = '신청 버튼을 불러오지 못했습니다';

/** shell 라우트. 로그인 상태·보호 라우트·상단 바를 맡고 화면은 remote를 조립한다. 라우터와 AuthProvider는 main.tsx가 제공한다. */
export default function App() {
  const { user } = useAuth();
  // 다른 탭에서 계정이 바뀌면 이전 사용자의 목록·선택·결과 문구가 남지 않게 remote 화면 상태를 새로 시작한다 (D-67, D-70)
  const userKey = user?.employeeId ?? 'anonymous';
  return (
    <>
      <AppHeader />
      <Routes>
        <Route
          path="/"
          element={
            <RemoteBoundary>
              <CourseListPage />
            </RemoteBoundary>
          }
        />
        <Route
          path="/courses/:id"
          element={
            <RemoteBoundary>
              <CourseDetailPage
                renderSessionAction={(s, ctx) => (
                  // enrollment-mfe가 꺼져도 상세는 보이게 신청 버튼은 자체 경계로 감싼다
                  <RemoteBoundary
                    fallback={<CircularProgress size={20} aria-label="신청 버튼 불러오는 중" />}
                    errorFallback={
                      <Typography variant="caption" color="error">
                        {BUTTON_LOAD_ERROR}
                      </Typography>
                    }
                  >
                    <EnrollButton
                      key={userKey}
                      // CourseDetailPage는 id·status가 있을 때만 슬롯을 부른다
                      sessionId={s.id as number}
                      sessionStatus={s.status as NonNullable<typeof s.status>}
                      loggedIn={!!user}
                      onEnrolled={ctx.onChanged}
                    />
                  </RemoteBoundary>
                )}
              />
            </RemoteBoundary>
          }
        />
        <Route path="/login" element={<LoginPage />} />
        <Route
          path="/my/enrollments"
          element={
            <RequireAuth>
              <RemoteBoundary>
                <MyEnrollmentsPage key={userKey} />
              </RemoteBoundary>
            </RequireAuth>
          }
        />
        <Route
          path="/admin/sessions/:sessionId/roster"
          element={
            <RequireAuth admin>
              <RemoteBoundary>
                <RosterPage key={userKey} />
              </RemoteBoundary>
            </RequireAuth>
          }
        />
        <Route
          path="/admin/*"
          element={
            <RequireAuth admin>
              <RemoteBoundary>
                <AdminRoutes />
              </RemoteBoundary>
            </RequireAuth>
          }
        />
      </Routes>
    </>
  );
}
