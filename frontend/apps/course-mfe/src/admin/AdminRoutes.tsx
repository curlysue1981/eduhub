import { Navigate, Route, Routes } from 'react-router-dom';
import AdminCourseEditPage from './pages/AdminCourseEditPage';
import AdminCourseListPage from './pages/AdminCourseListPage';
import AdminCourseNewPage from './pages/AdminCourseNewPage';

/**
 * 관리자 화면 라우트 (FR-03). App에서 /admin/* 아래에 붙는다.
 * 인증(D-16)이 생기기 전까지 접근 제한이 없다 (D-27).
 */
export default function AdminRoutes() {
  return (
    <Routes>
      <Route path="courses" element={<AdminCourseListPage />} />
      <Route path="courses/new" element={<AdminCourseNewPage />} />
      <Route path="courses/:courseId" element={<AdminCourseEditPage />} />
      <Route path="*" element={<Navigate to="/admin/courses" replace />} />
    </Routes>
  );
}
