import type { CompletionFailure, RosterEntry, RosterResponse } from '@eduhub/api-client';
import {
  Alert,
  Box,
  Button,
  Checkbox,
  Chip,
  CircularProgress,
  Link,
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
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link as RouterLink, useParams } from 'react-router-dom';
import { getErrorMessage } from '../api/errors';
import { useAuth } from '../auth/AuthContext';
import { COMPLETION_FAILURE_LABEL, ENROLLMENT_STATUS_LABEL } from './labels';
import { useRoster } from './useRoster';

const SESSION_STATUS_TEXT: Record<string, string> = {
  RECRUITING: '모집 중',
  REGISTRATION_CLOSED: '신청 마감',
  ENDED: '종료',
};

const NOT_AVAILABLE_NOTICE =
  '종료된 회차에서만 수료 처리할 수 있습니다. 시작일 전에 종료(폐강)된 회차는 수료할 수 없습니다.';

interface ResultView {
  message: string;
  /** 실패한 사람. 사번·이름은 요청 시점의 명단에서 찾는다 */
  failures: { employeeId: number; label: string; reason: string }[];
}

function formatDateTime(s?: string): string {
  return s ? s.replace('T', ' ').slice(0, 16) : '-';
}

function who(entry: RosterEntry | undefined, employeeId: number): string {
  if (!entry) return `사원 ID ${employeeId}`;
  return `${entry.employeeNo ?? '-'} ${entry.name ?? '-'}`;
}

function toFailures(failed: CompletionFailure[] | undefined, roster: RosterResponse) {
  const all = [...(roster.enrolled ?? []), ...(roster.waiting ?? [])];
  return (failed ?? []).flatMap((f) =>
    f.employeeId === undefined
      ? []
      : [
          {
            employeeId: f.employeeId,
            label: who(
              all.find((e) => e.employeeId === f.employeeId),
              f.employeeId,
            ),
            reason: (f.reason && COMPLETION_FAILURE_LABEL[f.reason]) || f.reason || '알 수 없음',
          },
        ],
  );
}

/** 회차 명단과 수료 처리 (FR-08). 회차나 로그인 사용자가 바뀌면 상태를 새로 시작하려고 key로 나눈다. */
export default function RosterPage() {
  const sessionId = Number(useParams().sessionId);
  const { user } = useAuth();
  if (!Number.isInteger(sessionId) || sessionId <= 0) {
    return (
      <Box sx={{ p: 3 }}>
        <Alert severity="error">잘못된 회차입니다.</Alert>
      </Box>
    );
  }
  return <RosterContent key={`${sessionId}-${user?.employeeId}`} sessionId={sessionId} />;
}

function RosterContent({ sessionId }: { sessionId: number }) {
  const { data, loading, error, refreshError, reload, complete, revertCompletion } = useRoster(sessionId);
  const [selectedRaw, setSelected] = useState<number[]>([]);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [result, setResult] = useState<ResultView | null>(null);

  // 처리 중 화면을 떠나면 늦게 끝난 요청이 상태를 건드리지 않게 한다
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  // employeeId가 없는 항목은 선택·전송 대상에서 뺀다
  const enrolled = useMemo(() => (data?.enrolled ?? []).filter((e) => e.employeeId !== undefined), [data]);
  // 다시 불러온 명단에 없는 사람은 선택에서 뺀다 (명단에 없는 ID를 보내지 않는다)
  const selected = useMemo(() => {
    const ids = new Set(enrolled.map((e) => e.employeeId as number));
    return selectedRaw.filter((id) => ids.has(id));
  }, [selectedRaw, enrolled]);

  const available = data?.completionAvailable === true;
  const canAct = available && selected.length > 0 && !busy;
  const allChecked = enrolled.length > 0 && selected.length === enrolled.length;

  const toggle = (id: number) =>
    setSelected((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  const toggleAll = () => setSelected(allChecked ? [] : enrolled.map((e) => e.employeeId as number));

  const run = async (kind: 'complete' | 'revert') => {
    if (!data || !canAct) return;
    const snapshot = data;
    setBusy(true);
    setActionError(null);
    setResult(null);
    try {
      const res = await (kind === 'complete' ? complete : revertCompletion)(selected);
      if (!mounted.current) return;
      const count = res.processed?.length ?? 0;
      setResult({
        message: kind === 'complete' ? `${count}명을 수료 처리했습니다.` : `${count}명의 수료를 취소했습니다.`,
        failures: toFailures(res.failed, snapshot),
      });
    } catch (e) {
      if (mounted.current) setActionError(getErrorMessage(e));
    } finally {
      if (mounted.current) {
        setBusy(false);
        setSelected([]);
        // 실패해도 상태가 바뀌었을 수 있어 다시 불러온다
        reload();
      }
    }
  };

  return (
    <Box sx={{ p: 3 }}>
      <Typography variant="h5" component="h1" gutterBottom>
        회차 명단
      </Typography>

      {loading ? (
        <CircularProgress aria-label="불러오는 중" />
      ) : error || !data ? (
        <Alert severity="error">{error ? getErrorMessage(error) : '명단을 불러오지 못했습니다.'}</Alert>
      ) : (
        <Stack spacing={2}>
          <Paper sx={{ p: 2 }}>
            <Typography variant="h6" component="h2">
              <Link component={RouterLink} to={`/admin/courses/${data.courseId}`}>
                {data.courseTitle}
              </Link>
            </Typography>
            <Typography variant="body2" color="text.secondary">
              시작일 {data.startDate} · 장소 {data.place} · 정원 {data.capacity}명 · 상태{' '}
              {(data.sessionStatus && SESSION_STATUS_TEXT[data.sessionStatus]) || '-'}
            </Typography>
          </Paper>

          {refreshError != null && (
            <Alert severity="warning">
              명단을 새로 고치지 못했습니다. 아래 내용은 이전 상태일 수 있습니다. ({getErrorMessage(refreshError)})
            </Alert>
          )}
          {actionError && <Alert severity="error">{actionError}</Alert>}
          {result && (
            <Alert severity={result.failures.length > 0 ? 'warning' : 'success'}>
              {result.message}
              {result.failures.length > 0 && (
                <>
                  <Typography variant="body2" sx={{ mt: 1 }}>
                    처리하지 못한 {result.failures.length}명
                  </Typography>
                  <ul>
                    {result.failures.map((f, i) => (
                      <li key={`${f.employeeId}-${i}`}>
                        {f.label}: {f.reason}
                      </li>
                    ))}
                  </ul>
                </>
              )}
            </Alert>
          )}
          {!available && <Alert severity="info">{NOT_AVAILABLE_NOTICE}</Alert>}

          <Box>
            <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
              <Typography variant="h6" component="h2">
                신청자 ({enrolled.length}명)
              </Typography>
              <Stack direction="row" spacing={1}>
                <Button variant="contained" disabled={!canAct} onClick={() => run('complete')}>
                  수료 처리
                </Button>
                <Button variant="outlined" disabled={!canAct} onClick={() => run('revert')}>
                  수료 취소
                </Button>
              </Stack>
            </Stack>
            <TableContainer component={Paper}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell padding="checkbox">
                      <Checkbox
                        checked={allChecked}
                        indeterminate={selected.length > 0 && !allChecked}
                        disabled={enrolled.length === 0 || busy}
                        onChange={toggleAll}
                        slotProps={{ input: { 'aria-label': '전체 선택' } }}
                      />
                    </TableCell>
                    <TableCell>사번</TableCell>
                    <TableCell>이름</TableCell>
                    <TableCell>상태</TableCell>
                    <TableCell>신청 시각</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {enrolled.length === 0 ? (
                    <TableRow>
                      <TableCell colSpan={5} align="center">
                        신청자가 없습니다.
                      </TableCell>
                    </TableRow>
                  ) : (
                    enrolled.map((e) => (
                      <TableRow key={e.enrollmentId}>
                        <TableCell padding="checkbox">
                          <Checkbox
                            checked={selected.includes(e.employeeId as number)}
                            disabled={busy}
                            onChange={() => toggle(e.employeeId as number)}
                            slotProps={{ input: { 'aria-label': `${e.employeeNo ?? '-'} ${e.name ?? '-'} 선택` } }}
                          />
                        </TableCell>
                        <TableCell>{e.employeeNo ?? '-'}</TableCell>
                        <TableCell>{e.name ?? '-'}</TableCell>
                        <TableCell>
                          <Chip size="small" label={e.status ? ENROLLMENT_STATUS_LABEL[e.status] : '-'} />
                        </TableCell>
                        <TableCell>{formatDateTime(e.appliedAt)}</TableCell>
                      </TableRow>
                    ))
                  )}
                </TableBody>
              </Table>
            </TableContainer>
          </Box>

          <Box>
            <Typography variant="h6" component="h2" sx={{ mb: 1 }}>
              대기자 ({data.waiting?.length ?? 0}명)
            </Typography>
            <TableContainer component={Paper}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>순번</TableCell>
                    <TableCell>사번</TableCell>
                    <TableCell>이름</TableCell>
                    <TableCell>신청 시각</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {!data.waiting || data.waiting.length === 0 ? (
                    <TableRow>
                      <TableCell colSpan={4} align="center">
                        대기자가 없습니다.
                      </TableCell>
                    </TableRow>
                  ) : (
                    data.waiting.map((w) => (
                      <TableRow key={w.enrollmentId}>
                        <TableCell>{w.waitingNumber ?? '-'}</TableCell>
                        <TableCell>{w.employeeNo ?? '-'}</TableCell>
                        <TableCell>{w.name ?? '-'}</TableCell>
                        <TableCell>{formatDateTime(w.appliedAt)}</TableCell>
                      </TableRow>
                    ))
                  )}
                </TableBody>
              </Table>
            </TableContainer>
          </Box>
        </Stack>
      )}
    </Box>
  );
}
