import type { GetAdminCoursesStatusEnum } from '@eduhub/api-client';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Container,
  FormControl,
  InputLabel,
  MenuItem,
  Paper,
  Select,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TablePagination,
  TableRow,
  TextField,
  Typography,
} from '@mui/material';
import { type FormEvent, useState } from 'react';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import { useAdminCourses } from '../hooks/useAdminCourses';
import { COURSE_STATUS_LABEL } from '../labels';

const PAGE_SIZE_OPTIONS = [10, 20, 50];

/** 관리자 과정 목록 (FR-03). 종료된 과정도 보이고 상태로 거를 수 있다 (D-27). 행을 누르면 수정 화면으로 간다. */
export default function AdminCourseListPage() {
  const navigate = useNavigate();
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [status, setStatus] = useState<GetAdminCoursesStatusEnum | ''>('');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);

  const { data, loading, error } = useAdminCourses({ keyword, status, page, size });

  const handleSearch = (event: FormEvent) => {
    event.preventDefault();
    setKeyword(keywordInput.trim());
    setPage(0);
  };

  return (
    <Container maxWidth="md" sx={{ py: 4 }}>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
        <Typography variant="h5" component="h1">
          과정 관리
        </Typography>
        <Button variant="contained" component={RouterLink} to="/admin/courses/new">
          과정 등록
        </Button>
      </Stack>

      <Stack component="form" direction="row" spacing={1} sx={{ mb: 2 }} onSubmit={handleSearch}>
        <TextField
          label="과정명"
          size="small"
          value={keywordInput}
          onChange={(e) => setKeywordInput(e.target.value)}
          sx={{ flex: 1 }}
        />
        <FormControl size="small" sx={{ minWidth: 140 }}>
          <InputLabel id="admin-status-label">상태</InputLabel>
          <Select
            labelId="admin-status-label"
            label="상태"
            value={status}
            onChange={(e) => {
              setStatus(e.target.value as GetAdminCoursesStatusEnum | '');
              setPage(0);
            }}
          >
            <MenuItem value="">전체</MenuItem>
            <MenuItem value="OPEN">{COURSE_STATUS_LABEL.OPEN}</MenuItem>
            <MenuItem value="CLOSED">{COURSE_STATUS_LABEL.CLOSED}</MenuItem>
          </Select>
        </FormControl>
        <Button type="submit" variant="outlined">
          검색
        </Button>
      </Stack>

      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          과정 목록을 불러오지 못했습니다: {error.message}
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress aria-label="불러오는 중" />
        </Box>
      ) : (
        data && (
          <Paper>
            <TableContainer>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>과정명</TableCell>
                    <TableCell width={140}>분류</TableCell>
                    <TableCell width={100}>상태</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {data.content?.length ? (
                    data.content.map((course) => (
                      <TableRow
                        key={course.id}
                        hover
                        sx={{ cursor: 'pointer' }}
                        onClick={() => navigate(`/admin/courses/${course.id}`)}
                      >
                        <TableCell>{course.title}</TableCell>
                        <TableCell>{course.category}</TableCell>
                        <TableCell>
                          {course.status && (
                            <Chip
                              size="small"
                              label={COURSE_STATUS_LABEL[course.status]}
                              color={course.status === 'OPEN' ? 'success' : 'default'}
                            />
                          )}
                        </TableCell>
                      </TableRow>
                    ))
                  ) : (
                    <TableRow>
                      <TableCell colSpan={3} align="center">
                        조건에 맞는 과정이 없습니다.
                      </TableCell>
                    </TableRow>
                  )}
                </TableBody>
              </Table>
            </TableContainer>
            <TablePagination
              component="div"
              count={data.totalElements ?? 0}
              page={page}
              rowsPerPage={size}
              rowsPerPageOptions={PAGE_SIZE_OPTIONS}
              onPageChange={(_, newPage) => setPage(newPage)}
              onRowsPerPageChange={(e) => {
                setSize(Number(e.target.value));
                setPage(0);
              }}
              labelRowsPerPage="페이지당"
            />
          </Paper>
        )
      )}
    </Container>
  );
}
