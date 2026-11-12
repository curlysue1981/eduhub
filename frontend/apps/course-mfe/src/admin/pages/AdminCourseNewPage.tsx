import type { CourseRequest } from '@eduhub/api-client';
import { Button, Container, Paper, Typography } from '@mui/material';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import { courseAdminApi } from '../../api/courseApi';
import CourseForm from '../components/CourseForm';

/** 과정 등록 화면 (FR-03). 등록하면 운영 중 상태가 되고(D-22), 회차를 추가할 수 있는 수정 화면으로 간다. */
export default function AdminCourseNewPage() {
  const navigate = useNavigate();

  const handleSubmit = async (request: CourseRequest) => {
    const response = await courseAdminApi.createCourse({ courseRequest: request });
    navigate(`/admin/courses/${response.data.id}`, { replace: true });
  };

  return (
    <Container maxWidth="sm" sx={{ py: 4 }}>
      <Button component={RouterLink} to="/admin/courses" sx={{ mb: 1 }}>
        ← 과정 관리
      </Button>
      <Typography variant="h5" component="h1" gutterBottom>
        과정 등록
      </Typography>
      <Paper sx={{ p: 3 }}>
        <CourseForm submitLabel="등록" onSubmit={handleSubmit} />
      </Paper>
    </Container>
  );
}
