import type { SessionResponseStatusEnum } from '@eduhub/api-client';
import { Alert, Button, Stack } from '@mui/material';
import { type ReactNode, useState } from 'react';
import { Link as RouterLink, useLocation } from 'react-router-dom';
import { enrollmentApi } from '../api/clients';
import { getErrorMessage } from '../api/errors';
import { useAuth } from '../auth/AuthContext';

export type SessionStatus = SessionResponseStatusEnum;

interface Props {
  sessionId: number;
  sessionStatus: SessionStatus;
  onEnrolled?: () => void;
}

type Result = { severity: 'success' | 'error'; text: string };

/** 회차 신청 버튼 (FR-04). 확정·대기 여부와 대기 순번은 응답 값을 그대로 쓰고, 화면이 정원을 계산하지 않는다. */
export function EnrollButton(props: Props) {
  const { user } = useAuth();
  // 다른 탭에서 계정이 바뀌면 이전 사용자의 결과 문구가 남지 않게 상태를 새로 시작한다 (D-67)
  return <EnrollButtonInner key={user?.employeeId ?? 'anonymous'} {...props} />;
}

function EnrollButtonInner({ sessionId, sessionStatus, onEnrolled }: Props) {
  const { user } = useAuth();
  const location = useLocation();
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState<Result | null>(null);

  const apply = async () => {
    setSubmitting(true);
    setResult(null);
    try {
      const res = await enrollmentApi.applyEnrollment({ sessionId });
      const { status, waitingNumber } = res.data;
      const text = status === 'WAITING' ? `대기 ${waitingNumber}번으로 등록되었습니다.` : '신청이 확정되었습니다.';
      setResult({ severity: 'success', text });
      onEnrolled?.();
    } catch (e) {
      setResult({ severity: 'error', text: getErrorMessage(e) });
    } finally {
      setSubmitting(false);
    }
  };

  let button: ReactNode;
  if (sessionStatus !== 'RECRUITING') {
    // 모집 중이 아닌 회차는 로그인 여부와 관계없이 비활성 (확인 표 1번: 모집 중 회차에만 '로그인 후 신청')
    button = (
      <Button size="small" variant="outlined" disabled>
        {sessionStatus === 'ENDED' ? '종료' : '신청 마감'}
      </Button>
    );
  } else if (!user) {
    button = (
      <Button
        size="small"
        variant="outlined"
        component={RouterLink}
        to="/login"
        state={{ from: location.pathname + location.search }}
      >
        로그인 후 신청
      </Button>
    );
  } else {
    button = (
      <Button size="small" variant="contained" onClick={apply} disabled={submitting}>
        신청
      </Button>
    );
  }

  // 결과 문구는 신청 직후 reload로 회차 상태가 바뀌어도(마감 등) 남도록 버튼 종류와 무관하게 그린다
  return (
    <Stack spacing={1} alignItems="flex-start">
      {button}
      {result && (
        <Alert severity={result.severity} sx={{ py: 0 }}>
          {result.text}
        </Alert>
      )}
    </Stack>
  );
}
