import type {
  CourseDetailResponseStatusEnum,
  SessionResponse,
  SessionResponseStatusEnum,
} from '@eduhub/api-client';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Container,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
} from '@mui/material';
import type { ReactNode } from 'react';
import { Link as RouterLink, useParams } from 'react-router-dom';
import { useCourse } from '../hooks/useCourse';

const COURSE_STATUS_LABEL: Record<CourseDetailResponseStatusEnum, string> = {
  OPEN: '운영 중',
  CLOSED: '종료',
};

const SESSION_STATUS: Record<SessionResponseStatusEnum, { label: string; color: 'success' | 'warning' | 'default' }> = {
  RECRUITING: { label: '모집 중', color: 'success' },
  REGISTRATION_CLOSED: { label: '신청 마감', color: 'warning' },
  ENDED: { label: '종료', color: 'default' },
};

export type RenderSessionAction = (session: SessionResponse, ctx: { onChanged: () => void }) => ReactNode;

interface Props {
  /** 회차별 신청 열의 내용. 없으면 신청 열을 그리지 않는다 (신청 기능은 감싸는 쪽이 꽂는다) */
  renderSessionAction?: RenderSessionAction;
}

/** 과정 상세 화면 (FR-02). 경로 /courses/:id. 데이터는 useCourse로만 가져온다. */
export function CourseDetailPage({ renderSessionAction }: Props) {
  const { id } = useParams();
  const courseId = Number(id);
  const valid = Number.isInteger(courseId) && courseId > 0;

  return (
    <Container maxWidth="md" sx={{ py: 4 }}>
      <Button component={RouterLink} to="/" sx={{ mb: 2 }}>
        ← 목록으로
      </Button>
      {valid ? <CourseDetail id={courseId} renderSessionAction={renderSessionAction} /> : <NotFound />}
    </Container>
  );
}

function NotFound() {
  return <Alert severity="warning">과정을 찾을 수 없습니다.</Alert>;
}

function CourseDetail({ id, renderSessionAction }: { id: number; renderSessionAction?: RenderSessionAction }) {
  const { data, loading, notFound, error, reload } = useCourse(id);

  if (loading) {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
        <CircularProgress aria-label="불러오는 중" />
      </Box>
    );
  }
  if (notFound) return <NotFound />;
  if (error) return <Alert severity="error">과정을 불러오지 못했습니다: {error.message}</Alert>;
  if (!data) return null;

  const sessions = data.sessions ?? [];
  // 종료된 과정에는 신청 열을 두지 않는다 (D-25)
  const showEnroll = data.status !== 'CLOSED' && renderSessionAction !== undefined;
  const columnCount = showEnroll ? 6 : 5;

  return (
    <>
      <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
        <Typography variant="h5" component="h1">
          {data.title}
        </Typography>
        {data.status && (
          <Chip
            size="small"
            label={COURSE_STATUS_LABEL[data.status]}
            color={data.status === 'OPEN' ? 'primary' : 'default'}
          />
        )}
      </Stack>
      <Typography color="text.secondary" gutterBottom>
        {data.category}
      </Typography>
      {data.description && (
        <Typography sx={{ mb: 3, whiteSpace: 'pre-line' }}>{data.description}</Typography>
      )}

      <Typography variant="h6" component="h2" gutterBottom>
        회차
      </Typography>
      <Paper>
        <TableContainer>
          <Table size="small" aria-label="회차 목록">
            <TableHead>
              <TableRow>
                <TableCell>시작일</TableCell>
                <TableCell>장소</TableCell>
                <TableCell align="right">정원</TableCell>
                <TableCell align="right">남은 자리</TableCell>
                <TableCell>상태</TableCell>
                {showEnroll && <TableCell>신청</TableCell>}
              </TableRow>
            </TableHead>
            <TableBody>
              {sessions.length ? (
                sessions.map((s) => (
                  <TableRow key={s.id}>
                    <TableCell>{s.startDate}</TableCell>
                    <TableCell>{s.place}</TableCell>
                    <TableCell align="right">{s.capacity}</TableCell>
                    <TableCell align="right">{s.status === 'ENDED' ? '종료' : s.remainingSeats}</TableCell>
                    <TableCell>
                      {s.status && (
                        <Chip size="small" label={SESSION_STATUS[s.status].label} color={SESSION_STATUS[s.status].color} />
                      )}
                    </TableCell>
                    {showEnroll && (
                      <TableCell>
                        {s.id !== undefined && s.status && renderSessionAction?.(s, { onChanged: reload })}
                      </TableCell>
                    )}
                  </TableRow>
                ))
              ) : (
                <TableRow>
                  <TableCell colSpan={columnCount} align="center">
                    등록된 회차가 없습니다.
                  </TableCell>
                </TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
      </Paper>
    </>
  );
}

export default CourseDetailPage;
