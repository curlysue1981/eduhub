import type { CourseRequest } from '@eduhub/api-client';
import { Alert, Autocomplete, Button, Stack, TextField } from '@mui/material';
import { type FormEvent, useState } from 'react';
import { CATEGORIES } from '../../constants/categories';
import { getErrorMessage } from '@eduhub/api-client';

export interface CourseFormProps {
  initial?: CourseRequest;
  submitLabel: string;
  /** 종료된 과정처럼 수정할 수 없을 때 (D-29) */
  disabled?: boolean;
  /** 저장. 실패하면 예외를 던지고, 폼이 오류 메시지를 보여 준다 */
  onSubmit: (request: CourseRequest) => Promise<void>;
}

const EMPTY: CourseRequest = { title: '', category: '', description: '' };

/** 과정 등록·수정 폼 (FR-03). 분류는 자유 문자열이고 기존 분류를 제안만 한다 (D-23). */
export default function CourseForm({ initial = EMPTY, submitLabel, disabled = false, onSubmit }: CourseFormProps) {
  const [title, setTitle] = useState(initial.title);
  const [category, setCategory] = useState(initial.category);
  const [description, setDescription] = useState(initial.description ?? '');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const titleError = title.length > 200 ? '200자 이하로 입력하세요.' : null;
  const categoryError = category.length > 50 ? '50자 이하로 입력하세요.' : null;
  const canSubmit = !disabled && !submitting && title.trim() !== '' && category.trim() !== '' && !titleError && !categoryError;

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!canSubmit) return;
    setSubmitting(true);
    setError(null);
    try {
      await onSubmit({ title: title.trim(), category: category.trim(), description: description.trim() || undefined });
    } catch (e) {
      setError(getErrorMessage(e));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Stack component="form" spacing={2} onSubmit={handleSubmit} noValidate>
      {error && <Alert severity="error">{error}</Alert>}
      <TextField
        label="과정명"
        required
        value={title}
        onChange={(e) => setTitle(e.target.value)}
        error={!!titleError}
        helperText={titleError}
        disabled={disabled}
      />
      <Autocomplete
        freeSolo
        options={[...CATEGORIES]}
        inputValue={category}
        onInputChange={(_, value) => setCategory(value)}
        disabled={disabled}
        renderInput={(params) => (
          <TextField
            {...params}
            label="분류"
            required
            error={!!categoryError}
            helperText={categoryError ?? '목록에 없는 분류도 입력할 수 있습니다.'}
          />
        )}
      />
      <TextField
        label="설명"
        multiline
        minRows={3}
        value={description}
        onChange={(e) => setDescription(e.target.value)}
        disabled={disabled}
      />
      <Stack direction="row" justifyContent="flex-end">
        <Button type="submit" variant="contained" disabled={!canSubmit}>
          {submitLabel}
        </Button>
      </Stack>
    </Stack>
  );
}
