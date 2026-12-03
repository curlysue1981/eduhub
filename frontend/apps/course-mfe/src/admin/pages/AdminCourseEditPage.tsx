import type { SessionResponse } from '@eduhub/api-client';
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
import { useState } from 'react';
import { Link as RouterLink, useParams } from 'react-router-dom';
import ConfirmDialog from '../components/ConfirmDialog';
import CourseForm from '../components/CourseForm';
import SessionDialog from '../components/SessionDialog';
import { getErrorMessage } from '@eduhub/api-client';
import { useAdminCourse } from '../hooks/useAdminCourse';
import { COURSE_STATUS_LABEL, SESSION_STATUS_LABEL } from '../labels';

type Confirm =
  | { kind: 'closeCourse' }
  | { kind: 'closeRegistration'; session: SessionResponse }
  | { kind: 'endSession'; session: SessionResponse };

type SessionEdit = { mode: 'add' } | { mode: 'edit'; session: SessionResponse };

/**
 * 과정 수정 화면 (FR-03). 과정 정보 수정, 과정 종료, 회차 추가·수정·신청 마감·종료를 한다.
 * 종료된 과정과 회차는 수정할 수 없다 (D-29).
 */
export default function AdminCourseEditPage() {
  const courseId = Number(useParams().courseId);
  const course = useAdminCourse(courseId);
  const [confirm, setConfirm] = useState<Confirm | null>(null);
  const [sessionEdit, setSessionEdit] = useState<SessionEdit | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);

  const { data, loading, error } = course;
  const closed = data?.status === 'CLOSED';

  const runConfirmed = async () => {
    if (!confirm) return;
    const target = confirm;
    setConfirm(null);
    setActionError(null);
    setSaved(false);
    try {
      if (target.kind === 'closeCourse') await course.closeCourse();
      else if (target.kind === 'closeRegistration') await course.closeRegistration(target.session.id!);
      else await course.endSession(target.session.id!);
    } catch (e) {
      setActionError(getErrorMessage(e));
    }
  };

  const confirmText = (c: Confirm) => {
    if (c.kind === 'closeCourse') {
      return {
        title: '과정 종료',
        message: '과정을 종료하면 아직 종료되지 않은 회차도 모두 종료되고, 되돌릴 수 없습니다. 종료할까요?',
        confirmLabel: '과정 종료',
      };
    }
    if (c.kind === 'closeRegistration') {
      return {
        title: '신청 마감',
        message: `${c.session.startDate} 회차의 신청을 마감합니다. 마감 후에는 새로 신청할 수 없습니다.`,
        confirmLabel: '마감',
      };
    }
    return {
      title: '회차 종료',
      message: `${c.session.startDate} 회차를 종료합니다. 종료된 회차는 수정할 수 없습니다.`,
      confirmLabel: '종료',
    };
  };

  return (
    <Container maxWidth="md" sx={{ py: 4 }}>
      <Button component={RouterLink} to="/admin/courses" sx={{ mb: 1 }}>
        ← 과정 관리
      </Button>

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress aria-label="불러오는 중" />
        </Box>
      ) : error || !data ? (
        <Alert severity="error">과정을 불러오지 못했습니다: {error ? getErrorMessage(error) : ''}</Alert>
      ) : (
        <Stack spacing={3}>
          <Stack direction="row" justifyContent="space-between" alignItems="center">
            <Stack direction="row" spacing={1} alignItems="center">
              <Typography variant="h5" component="h1">
                과정 수정
              </Typography>
              {data.status && (
                <Chip
                  size="small"
                  label={COURSE_STATUS_LABEL[data.status]}
                  color={closed ? 'default' : 'success'}
                />
              )}
            </Stack>
            <Button color="error" variant="outlined" disabled={closed} onClick={() => setConfirm({ kind: 'closeCourse' })}>
              과정 종료
            </Button>
          </Stack>

          {actionError && (
            <Alert severity="error" onClose={() => setActionError(null)}>
              {actionError}
            </Alert>
          )}
          {closed && <Alert severity="info">종료된 과정은 수정하거나 회차를 추가할 수 없습니다.</Alert>}
          {saved && (
            <Alert severity="success" onClose={() => setSaved(false)}>
              저장했습니다.
            </Alert>
          )}

          <Paper sx={{ p: 3 }}>
            <CourseForm
              // 종료 등으로 데이터가 바뀌면 폼 초깃값도 맞춘다
              key={`${data.id}-${data.status}`}
              initial={{ title: data.title ?? '', category: data.category ?? '', description: data.description ?? '' }}
              submitLabel="저장"
              disabled={closed}
              onSubmit={async (request) => {
                setSaved(false);
                await course.updateCourse(request);
                setSaved(true);
              }}
            />
          </Paper>

          <Box>
            <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
              <Typography variant="h6" component="h2">
                회차
              </Typography>
              <Button variant="outlined" disabled={closed} onClick={() => setSessionEdit({ mode: 'add' })}>
                회차 추가
              </Button>
            </Stack>
            <Paper>
              <TableContainer>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>시작일</TableCell>
                      <TableCell>장소</TableCell>
                      <TableCell align="right">정원</TableCell>
                      <TableCell>상태</TableCell>
                      <TableCell align="right">관리</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {data.sessions?.length ? (
                      data.sessions.map((session) => (
                        <TableRow key={session.id}>
                          <TableCell>{session.startDate}</TableCell>
                          <TableCell>{session.place}</TableCell>
                          <TableCell align="right">{session.capacity}</TableCell>
                          <TableCell>{session.status && SESSION_STATUS_LABEL[session.status]}</TableCell>
                          <TableCell align="right">
                            <Stack direction="row" spacing={0.5} justifyContent="flex-end">
                              {/* 명단은 종료된 회차에서도 본다 (수료 처리). 화면은 App에 있다 (D-65) */}
                              <Button size="small" component={RouterLink} to={`/admin/sessions/${session.id}/roster`}>
                                명단
                              </Button>
                              {session.status !== 'ENDED' && (
                                <>
                                  <Button size="small" onClick={() => setSessionEdit({ mode: 'edit', session })}>
                                    수정
                                  </Button>
                                  {session.status === 'RECRUITING' && (
                                    <Button size="small" onClick={() => setConfirm({ kind: 'closeRegistration', session })}>
                                      마감
                                    </Button>
                                  )}
                                  <Button
                                    size="small"
                                    color="error"
                                    onClick={() => setConfirm({ kind: 'endSession', session })}
                                  >
                                    종료
                                  </Button>
                                </>
                              )}
                            </Stack>
                          </TableCell>
                        </TableRow>
                      ))
                    ) : (
                      <TableRow>
                        <TableCell colSpan={5} align="center">
                          회차가 없습니다.
                        </TableCell>
                      </TableRow>
                    )}
                  </TableBody>
                </Table>
              </TableContainer>
            </Paper>
          </Box>
        </Stack>
      )}

      {confirm && (
        <ConfirmDialog open {...confirmText(confirm)} onConfirm={runConfirmed} onClose={() => setConfirm(null)} />
      )}

      <SessionDialog
        open={sessionEdit !== null}
        initial={
          sessionEdit?.mode === 'edit'
            ? {
                startDate: sessionEdit.session.startDate ?? '',
                place: sessionEdit.session.place ?? '',
                capacity: sessionEdit.session.capacity ?? 1,
              }
            : undefined
        }
        onClose={() => setSessionEdit(null)}
        onSubmit={(request) =>
          sessionEdit?.mode === 'edit'
            ? course.updateSession(sessionEdit.session.id!, request)
            : course.addSession(request)
        }
      />
    </Container>
  );
}
