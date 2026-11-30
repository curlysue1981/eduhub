import { Route, Routes } from 'react-router-dom';
import AdminRoutes from './admin/AdminRoutes';
import LoginPage from './auth/LoginPage';
import RequireAuth from './auth/RequireAuth';
import MyEnrollmentsPage from './enrollment/MyEnrollmentsPage';
import RosterPage from './enrollment/RosterPage';
import AppHeader from './layout/AppHeader';
import CourseDetailPage from './pages/CourseDetailPage';
import CourseListPage from './pages/CourseListPage';

/** course-mfe 라우트. 라우터(BrowserRouter)와 AuthProvider는 감싸는 쪽(main.tsx, 나중에는 shell)이 제공한다. */
export default function App() {
  return (
    <>
      <AppHeader />
      <Routes>
        <Route path="/" element={<CourseListPage />} />
        <Route path="/courses/:id" element={<CourseDetailPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route
          path="/my/enrollments"
          element={
            <RequireAuth>
              <MyEnrollmentsPage />
            </RequireAuth>
          }
        />
        <Route
          path="/admin/sessions/:sessionId/roster"
          element={
            <RequireAuth admin>
              <RosterPage />
            </RequireAuth>
          }
        />
        <Route
          path="/admin/*"
          element={
            <RequireAuth admin>
              <AdminRoutes />
            </RequireAuth>
          }
        />
      </Routes>
    </>
  );
}
