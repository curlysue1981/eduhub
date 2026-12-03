import type { SessionRequest } from '@eduhub/api-client';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, Stack, TextField } from '@mui/material';
import { type FormEvent, useState } from 'react';
import { getErrorMessage } from '@eduhub/api-client';
import { today } from '../labels';

export interface SessionDialogProps {
  open: boolean;
  /** 수정할 회차의 현재 값. 없으면 새 회차 등록 */
  initial?: SessionRequest;
  onClose: () => void;
  /** 저장. 실패하면 예외를 던지고, 대화상자가 오류 메시지를 보여 준다 */
  onSubmit: (request: SessionRequest) => Promise<void>;
}

/**
 * 회차 등록·수정 대화상자 (FR-03). 시작일은 오늘 이후만 고를 수 있다.
 * 수정할 때 이미 지난 시작일을 그대로 두는 것은 허용한다 (D-29).
 */
export default function SessionDialog({ open, initial, onClose, onSubmit }: SessionDialogProps) {
  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="xs">
      {/* 열 때마다 입력값을 초기화하려고 내용을 따로 마운트한다 */}
      {open && <SessionDialogContent initial={initial} onClose={onClose} onSubmit={onSubmit} />}
    </Dialog>
  );
}

function SessionDialogContent({ initial, onClose, onSubmit }: Omit<SessionDialogProps, 'open'>) {
  const [startDate, setStartDate] = useState(initial?.startDate ?? '');
  const [place, setPlace] = useState(initial?.place ?? '');
  const [capacity, setCapacity] = useState(initial ? String(initial.capacity) : '');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const minDate = today();
  const dateChanged = startDate !== initial?.startDate;
  const dateError = startDate && dateChanged && startDate < minDate ? '오늘 이전 날짜는 고를 수 없습니다.' : null;
  const capacityNumber = Number(capacity);
  const capacityError = capacity && (!Number.isInteger(capacityNumber) || capacityNumber < 1 || capacityNumber > 500) ? '1~500 사이의 정수를 입력하세요.' : null;
  const placeError = place.length > 200 ? '200자 이하로 입력하세요.' : null;
  const canSubmit =
    !submitting && !!startDate && place.trim() !== '' && !!capacity && !dateError && !capacityError && !placeError;

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!canSubmit) return;
    setSubmitting(true);
    setError(null);
    try {
      await onSubmit({ startDate, place: place.trim(), capacity: capacityNumber });
      onClose();
    } catch (e) {
      setError(getErrorMessage(e));
      setSubmitting(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} noValidate>
      <DialogTitle>{initial ? '회차 수정' : '회차 추가'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField
            label="시작일"
            type="date"
            required
            value={startDate}
            onChange={(e) => setStartDate(e.target.value)}
            error={!!dateError}
            helperText={dateError}
            slotProps={{ inputLabel: { shrink: true }, htmlInput: { min: dateChanged ? minDate : undefined } }}
          />
          <TextField
            label="장소"
            required
            value={place}
            onChange={(e) => setPlace(e.target.value)}
            error={!!placeError}
            helperText={placeError}
          />
          <TextField
            label="정원"
            type="number"
            required
            value={capacity}
            onChange={(e) => setCapacity(e.target.value)}
            error={!!capacityError}
            helperText={capacityError}
            slotProps={{ htmlInput: { min: 1, max: 500 } }}
          />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>취소</Button>
        <Button type="submit" variant="contained" disabled={!canSubmit}>
          저장
        </Button>
      </DialogActions>
    </form>
  );
}
