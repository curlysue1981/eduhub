import { Alert, Box, Button, Container, TextField, Typography } from '@mui/material';
import { type FormEvent, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { getErrorMessage } from '@eduhub/api-client';
import { useAuth } from './AuthContext';

/** 앱 안의 경로만 허용한다. 외부 URL, //host, /\host, /login은 제외한다. */
function isSafeFrom(from: unknown): from is string {
  return (
    typeof from === 'string' &&
    from.startsWith('/') &&
    !from.startsWith('//') &&
    !from.startsWith('/\\') &&
    !from.startsWith('/login')
  );
}

export default function LoginPage() {
  const { login, expired } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [employeeNo, setEmployeeNo] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const rawFrom = (location.state as { from?: unknown } | null)?.from;
  const from = isSafeFrom(rawFrom) ? rawFrom : '/';

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      await login(employeeNo.trim(), password);
      navigate(from, { replace: true });
    } catch (err) {
      const status = (err as { response?: { status?: number } } | null)?.response?.status;
      setError(status === 401 ? '사번 또는 비밀번호가 올바르지 않습니다.' : getErrorMessage(err));
      setSubmitting(false);
    }
  }

  return (
    <Container maxWidth="xs" sx={{ py: 4 }}>
      <Typography variant="h5" component="h1" gutterBottom>
        로그인
      </Typography>
      {expired && (
        <Alert severity="info" sx={{ mb: 2 }}>
          로그인이 만료되었습니다. 다시 로그인해 주세요.
        </Alert>
      )}
      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}
      <Box component="form" onSubmit={handleSubmit} sx={{ display: 'grid', gap: 2 }}>
        <TextField label="사번" value={employeeNo} onChange={(e) => setEmployeeNo(e.target.value)} autoFocus required />
        <TextField
          label="비밀번호"
          type="password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          required
        />
        <Button type="submit" variant="contained" disabled={submitting}>
          로그인
        </Button>
      </Box>
    </Container>
  );
}
