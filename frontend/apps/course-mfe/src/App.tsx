import { Route, Routes } from 'react-router-dom';
import AdminRoutes from './admin/AdminRoutes';
import CourseDetailPage from './pages/CourseDetailPage';
import CourseListPage from './pages/CourseListPage';

/** course-mfe 라우트. 라우터(BrowserRouter)는 감싸는 쪽(main.tsx, 나중에는 shell)이 제공한다. */
export default function App() {
  return (
    <Routes>
      <Route path="/" element={<CourseListPage />} />
      <Route path="/courses/:id" element={<CourseDetailPage />} />
      <Route path="/admin/*" element={<AdminRoutes />} />
    </Routes>
  );
}
