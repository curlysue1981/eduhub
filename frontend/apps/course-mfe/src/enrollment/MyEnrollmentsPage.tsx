import type { MyEnrollmentResponse } from '@eduhub/api-client';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  Link,
  Paper,
  Tab,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Tabs,
  Typography,
} from '@mui/material';
import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { enrollmentApi } from '../api/clients';
import { getErrorMessage } from '../api/errors';
import { useAuth } from '../auth/AuthContext';
import { ENROLLMENT_STATUS_LABEL } from './labels';
import { type EnrollmentStatusFilter, useMyEnrollments } from './useMyEnrollments';

const TABS: { value: string; label: string; status: EnrollmentStatusFilter }[] = [
  { value: 'ALL', label: '전체', status: undefined },
  { value: 'CONFIRMED', label: '확정', status: 'CONFIRMED' },
  { value: 'WAITING', label: '대기', status: 'WAITING' },
  { value: 'CANCELLED', label: '취소', status: 'CANCELLED' },
  { value: 'COMPLETED', label: '수료', status: 'COMPLETED' },
];

function formatDateTime(s?: string): string {
  return s ? s.replace('T', ' ').slice(0, 16) : '-';
}

function statusText(e: MyEnrollmentResponse): string {
  if (e.status === 'WAITING') return `대기 ${e.waitingNumber}번`;
  return e.status ? ENROLLMENT_STATUS_LABEL[e.status] : '-';
}

/** 내 신청 내역 (FR-07). 대기 순번과 취소 가능 여부는 응답 값을 그대로 쓴다 (D-55). */
export default function MyEnrollmentsPage() {
  const { user } = useAuth();
  // 다른 탭에서 계정이 바뀌면 이전 사용자의 목록·선택이 남지 않게 상태를 새로 시작한다 (D-67)
  return <MyEnrollmentsContent key={user?.employeeId} />;
}

function MyEnrollmentsContent() {
  const [tab, setTab] = useState('ALL');
  const status = TABS.find((t) => t.value === tab)?.status;
  const { data, loading, error, refreshError, reload } = useMyEnrollments(status);
  const [target, setTarget] = useState<MyEnrollmentResponse | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);

  const confirmCancel = async () => {
    if (!target || target.enrollmentId === undefined || submitting) return;
    setSubmitting(true);
    setCancelError(null);
    try {
      await enrollmentApi.cancelEnrollment({ enrollmentId: target.enrollmentId });
    } catch (e) {
      setCancelError(getErrorMessage(e));
    } finally {
      setSubmitting(false);
      setTarget(null);
      // 실패해도 취소 가능 여부가 바뀌었을 수 있어 다시 불러온다
      reload();
    }
  };

  return (
    <Box sx={{ p: 3 }}>
      <Typography variant="h5" component="h1" gutterBottom>
        내 신청 내역
      </Typography>
      <Tabs
        value={tab}
        onChange={(_, v: string) => {
          setTab(v);
          setCancelError(null);
        }}
        sx={{ mb: 2 }}
      >
        {TABS.map((t) => (
          <Tab key={t.value} value={t.value} label={t.label} />
        ))}
      </Tabs>

      {cancelError && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {cancelError}
        </Alert>
      )}

      {refreshError != null && (
        <Alert severity="warning" sx={{ mb: 2 }}>
          목록을 새로 고치지 못했습니다. 아래 내용은 이전 상태일 수 있습니다. ({getErrorMessage(refreshError)})
        </Alert>
      )}

      {loading ? (
        <CircularProgress aria-label="불러오는 중" />
      ) : error ? (
        <Alert severity="error">{getErrorMessage(error)}</Alert>
      ) : !data || data.length === 0 ? (
        <Typography color="text.secondary">신청 내역이 없습니다.</Typography>
      ) : (
        <TableContainer component={Paper}>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>과정</TableCell>
                <TableCell>시작일</TableCell>
                <TableCell>장소</TableCell>
                <TableCell>상태</TableCell>
                <TableCell>신청 시각</TableCell>
                <TableCell>취소</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {data.map((e) => (
                <TableRow key={e.enrollmentId}>
                  <TableCell>
                    <Link component={RouterLink} to={`/courses/${e.courseId}`}>
                      {e.courseTitle}
                    </Link>
                  </TableCell>
                  <TableCell>{e.startDate || '-'}</TableCell>
                  <TableCell>{e.place || '-'}</TableCell>
                  <TableCell>
                    <Chip size="small" label={statusText(e)} />
                  </TableCell>
                  <TableCell>{formatDateTime(e.appliedAt)}</TableCell>
                  <TableCell>
                    {e.cancellable && (
                      <Button size="small" color="error" variant="outlined" onClick={() => setTarget(e)}>
                        신청 취소
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      <Dialog open={target !== null} onClose={() => !submitting && setTarget(null)}>
        <DialogTitle>신청 취소</DialogTitle>
        <DialogContent>
          <DialogContentText>
            {target ? `"${target.courseTitle}" (${target.startDate}) 신청을 취소하시겠습니까?` : ''}
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setTarget(null)} disabled={submitting}>
            닫기
          </Button>
          <Button color="error" variant="contained" onClick={confirmCancel} disabled={submitting}>
            취소하기
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
