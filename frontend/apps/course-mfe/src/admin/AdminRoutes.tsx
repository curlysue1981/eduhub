import { Navigate, Route, Routes } from 'react-router-dom';
import AdminCourseEditPage from './pages/AdminCourseEditPage';
import AdminCourseListPage from './pages/AdminCourseListPage';
import AdminCourseNewPage from './pages/AdminCourseNewPage';

/**
 * 관리자 화면 라우트 (FR-03). shell의 /admin/* 아래에 붙는다.
 * shell에서 RequireAuth admin으로 감싼다 (D-48). 이 remote는 권한을 판단하지 않는다.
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
