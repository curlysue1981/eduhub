/**
 * API 오류에서 사용자에게 보여 줄 메시지를 꺼낸다. 백엔드는 ProblemDetail로 오류를 주므로 응답 본문의 detail을 먼저 쓴다.
 * axios에 직접 의존하지 않도록 Axios 오류 모양(response.data.detail)만 확인한다.
 */
export function getErrorMessage(e: unknown): string {
  const detail = (e as { response?: { data?: { detail?: unknown } } } | null)?.response?.data?.detail;
  if (typeof detail === 'string' && detail) return detail;
  return e instanceof Error ? e.message : String(e);
}
