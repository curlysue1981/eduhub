# 5회차 화면: 로그인, 신청·내 신청 내역, 관리자 명단·수료 — 구현계획

- 설계명세: [docs/design/UI-05-login-and-screens.md](../design/UI-05-login-and-screens.md)
- 관련 결정: D-25, D-44~D-65(특히 D-52 공개 API, D-55 `cancellable`, D-56 부분 성공, D-57 수료 조건, D-61 정원 상한, D-62 종료 회차 표시, D-63 토큰 저장, D-64 경로, D-65 명단 버튼)
- 진행 방식: 작업마다 implementer 구현 → reviewer 검토(심각·경고는 최대 2회 수정). PR마다 마지막에 critical-reviewer.
- **PR 두 개로 나눈다** (diff 1,000줄 초과 예상, 설계명세 "위험" 마지막 항목)
  - **PR A** `feature/ui-05a-login` (main에서, PR #17 머지 후): 작업 1~3 — Step 13~14
  - **PR B** `feature/ui-05b-screens` (PR A 머지 후 main에서): 작업 4~7 — Step 15~16

## 공통 규칙 (모든 작업)
- **위치:** `frontend/`. 완료 명령은 `npm test`와 `npm run build -w apps/course-mfe`(`tsc -b && vite build`). 작업마다 기존 테스트가 모두 통과한 상태로 끝낸다.
- **생성 코드 금지:** `packages/api-client/src`는 고치지 않는다. 백엔드도 고치지 않는다.
- **API 호출:** 화면·훅은 `src/api`의 인스턴스로만 부른다. `axios.create`·`fetch`·`localhost:8080`을 화면에 쓰지 않는다.
- **폴더 경계 (6회차 분할 대비):** `enrollment/`는 `pages/`·`admin/`을 import하지 않는다. `pages/`는 `enrollment/EnrollButton`만 import한다. `admin/`은 `enrollment/`를 import하지 않는다(명단 라우트는 `App.tsx`에 둔다). 공통은 `api/`, `auth/`, `layout/`.
- **기존 방식 유지:** MUI 컴포넌트, 훅(`useXxx`) + 페이지 구조, 오류 문구는 응답 `detail` 우선(`getErrorMessage`), 테스트는 Vitest + Testing Library + `userEvent`, API는 `vi.mock`으로 대체.
- **화면 권한은 편의다.** 실제 차단은 백엔드 401·403(D-48). 화면에서 권한을 숨겨도 백엔드 검사를 전제로 한다.
- **범위:** 작업에 적힌 파일만 바꾼다. 그 밖이 필요하면 멈추고 보고한다. 커밋하지 않는다.

---

# PR A — Step 13~14 (공통 HTTP, 로그인)

## 작업 1. 공통 HTTP와 API 인스턴스 (Step 13)
**변경 파일**
- 신규 `src/api/http.ts`
  - `TOKEN_KEY = 'eduhub.accessToken'`, `USER_KEY = 'eduhub.user'`
  - `tokenStore`: `get(): string | null`, `user(): AuthUser | null`, `set(token, user)`, `clear()`. `localStorage` 접근은 모두 try/catch(접근 불가면 null·무시)
  - `AuthUser` 타입: 생성 클라이언트의 `/api/v1/me` 응답 타입을 그대로 쓰거나 `{ employeeId, employeeNo, name, role }`(생성 타입이 있으면 그것을 재사용)
  - `http = axios.create()`. 요청 인터셉터: 토큰이 있으면 `Authorization: Bearer <token>`
  - 응답 인터셉터: 401이고 요청 URL이 `/api/v1/auth/login`이 **아니고**, 그 요청이 보낸 토큰이 지금 토큰과 같으면 `tokenStore.clear()` + `window.dispatchEvent(new Event('eduhub:unauthorized'))`(D-66). 403은 아무것도 하지 않는다. 오류는 그대로 reject
  - 상수 `UNAUTHORIZED_EVENT = 'eduhub:unauthorized'` export
- 신규 `src/api/clients.ts`: `authApi = new AuthApi(configuration, undefined, http)`, `enrollmentApi = new EnrollmentApi(...)`. `configuration`은 `courseApi.ts`와 같은 `new Configuration({ basePath: '' })` — 공용으로 `http.ts`에서 export해도 된다
- `src/api/courseApi.ts`: `CourseApi`, `CourseAdminApi` 생성에 세 번째 인자 `http`. 주석의 "인증 전까지 권한 검사 없음 (D-27)"을 "ADMIN 권한 필요 (D-48)"로
- `src/admin/errors.ts` → `src/api/errors.ts`로 옮기고 import 경로를 고친다(`enrollment/`가 `admin/`을 import하지 않도록)
- `vite.config.ts`: `preview: { port: 3001, strictPort: true, proxy: { '/api': 'http://localhost:8080' } }`
- `package.json`(course-mfe): `axios`를 dependencies에 명시(api-client와 같은 `^1.7.9`). 루트 `package-lock.json` 갱신
- 기존 테스트가 생성 클라이언트 반환 타입 때문에 깨지면 mock 반환값을 `as never`로 맞춘다

**테스트** — 신규 `src/api/http.test.ts` (axios 어댑터를 바꿔 실제 네트워크 없이)
- 토큰이 있으면 Authorization 헤더, 없으면 헤더 없음
- 401 → 토큰 삭제 + `eduhub:unauthorized` 이벤트 1회
- 403 → 토큰 유지, 이벤트 없음
- 로그인 요청의 401 → 토큰·이벤트 변화 없음
- `localStorage`가 예외를 던져도 `tokenStore.get()`은 null

**완료 확인:** `npm test`, `npm run build -w apps/course-mfe`

---

## 작업 2. 로그인 상태, 보호 라우트, 로그인 화면, 상단 바 (Step 14)
**변경 파일**
- 신규 `src/auth/AuthContext.tsx`: `AuthProvider`, `useAuth()` → `{ user, isAdmin, expired, login(employeeNo, password), logout() }`
  - 시작: `tokenStore.user()`로 초기화. 토큰이 있으면 `authApi`의 `/api/v1/me`를 한 번 불러 사용자 정보를 맞춘다(401이면 인터셉터가 처리)
  - `login`: 로그인 API → `tokenStore.set(accessToken, user)` → `expired=false`. 실패는 그대로 throw(화면이 문구 결정)
  - `logout`: `tokenStore.clear()`, `user=null`, `/`로 이동
  - `UNAUTHORIZED_EVENT` 구독: 로그인 상태였을 때만 `user=null`, `expired=true`. **이동하지 않는다**(2026-11-27 검토 반영, D-66). 보호 라우트의 `RequireAuth`가 `/login`으로 보낸다
  - `expired`는 컨텍스트 상태다(이동 state에 넣지 않는다). 로그인 성공 또는 `/login`이 아닌 경로로 이동하면 해제
  - `storage` 이벤트로 다른 탭의 로그아웃·계정 전환을 따른다(D-67)
- 신규 `src/auth/RequireAuth.tsx`: `<RequireAuth admin?>{children}</RequireAuth>`. 비로그인 → `<Navigate to="/login" state={{ from }} replace />`. `admin`인데 관리자가 아니면 `Alert` "관리자만 사용할 수 있는 화면입니다."(이동하지 않음)
- 신규 `src/auth/LoginPage.tsx`(`/login`): 사번·비밀번호, 제출 중 버튼 비활성. 성공 → `from`(없거나 `/login`이면 `/`)으로 `replace`. 401 → "사번 또는 비밀번호가 올바르지 않습니다." 그 밖 → `getErrorMessage`. `expired`면 상단에 "로그인이 만료되었습니다. 다시 로그인해 주세요."
- 신규 `src/layout/AppHeader.tsx`: MUI `AppBar`. "교육과정"(`/`), 로그인 시 "내 신청 내역"(`/my/enrollments`, 화면은 작업 5에서 생김), 관리자면 "관리"(`/admin/courses`), 오른쪽에 이름 + "로그아웃" 또는 "로그인"
- `src/main.tsx`: `ThemeProvider → BrowserRouter → AuthProvider → App`
- `src/App.tsx`: `AppHeader` + `Routes`. `/login` 추가. `/admin/*`를 `<RequireAuth admin>`으로 감싼다
- `src/admin/AdminRoutes.tsx`: 주석의 "접근 제한 없음 (D-27)"을 "App에서 RequireAuth admin으로 감싼다 (D-48)"로
- 기존 화면 테스트 중 `App`·라우터를 쓰는 것은 `AuthProvider`로 감싸는 테스트 도우미(`src/test/renderWithProviders.tsx`)를 만들어 쓴다

**테스트**
- `auth/AuthContext.test.tsx`: 로그인 성공 시 user·저장, 로그아웃, 401 이벤트 → `/login` + `expired`, **401 이벤트 두 번 → from이 처음 경로로 유지**, 시작 시 저장된 사용자 복원
- `auth/RequireAuth.test.tsx`: 비로그인 → `/login`(from 저장), 사원이 admin 라우트 → 안내 문구, 관리자 → 자식 표시
- `auth/LoginPage.test.tsx`: 성공 → from으로, from 없으면 `/`, 401 문구, `expired` 문구
- `layout/AppHeader.test.tsx`: 비로그인·사원·관리자별 메뉴

**완료 확인:** `npm test`, `npm run build -w apps/course-mfe`

---

## 작업 3. PR A 마무리 (메인 세션)
- 백엔드 dev 서버 + `course-mfe` dev 서버를 띄워 브라우저 확인(설계명세 확인 표 중 PR A 범위):
  - 로그인하지 않고 `/admin/courses` → `/login` → A0001 로그인 → 관리 화면으로 돌아옴, 과정 등록·회차 수정이 401 없이 동작
  - E1002로 `/admin/courses` → "관리자만 사용할 수 있는 화면입니다."
  - 확인 표 14·15번(위조 토큰 → 만료 안내, 공개 화면은 그대로)
- `README.md`에 화면 실행(백엔드 + `npm run dev -w apps/course-mfe`)과 로그인 계정 안내
- `CLAUDE.md` 현재 단계 갱신
- critical-reviewer(설계명세 + PR A diff + 작업별 검토 결과) → 개발자에게 결과 보고 → 커밋·PR은 개발자 확인 후

---

# PR B — Step 15~16 (수강생 화면, 관리자 명단)

## 작업 4. 과정 상세의 신청 버튼 (Step 15 앞부분)
**변경 파일**
- 신규 `src/enrollment/EnrollButton.tsx`: props `{ sessionId: number; sessionStatus: SessionStatus; onEnrolled?: () => void }`
  - `RECRUITING`이 아니면 로그인 여부와 관계없이 비활성("신청 마감" / "종료")
  - 모집 중이고 비로그인 → "로그인 후 신청" 버튼(`/login`, from = 현재 경로). 설계명세 확인 표 1번 기준(2026-11-30 작업 4 검토 반영)
  - 클릭 → `enrollmentApi.applyEnrollment` → 응답 상태로 문구: 확정 "신청이 확정되었습니다.", 대기 "대기 N번으로 등록되었습니다."(`waitingNumber`). 오류는 `getErrorMessage`(409 `detail` 그대로). 화면이 정원을 계산하지 않는다
  - 성공 후 `onEnrolled()` 호출
- `src/pages/CourseDetailPage.tsx`
  - 회차 표에 "신청" 열. 종료된 과정(D-25)이면 열을 숨긴다
  - 종료된 회차는 "남은 자리" 칸에 숫자 대신 "종료"(D-62)
  - `onEnrolled`에서 상세를 다시 불러 남은 자리를 갱신(`useCourse`에 `reload`가 없으면 추가)
- 필요하면 `src/hooks/useCourse.ts`(reload)

**테스트**
- `enrollment/EnrollButton.test.tsx`: 비로그인 문구·링크, 마감·종료 비활성, 확정 문구, 대기 N번 문구, 409 `detail` 표시, 성공 시 `onEnrolled`
- `pages/CourseDetailPage.test.tsx`에 추가: 신청 열 표시, 종료 과정은 신청 열 없음, 종료 회차 남은 자리 "종료"

**완료 확인:** `npm test`, `npm run build -w apps/course-mfe`

---

## 작업 5. 내 신청 내역 (Step 15 뒷부분)
**변경 파일**
- 신규 `src/enrollment/useMyEnrollments.ts`: `status` 필터를 받아 `getMyEnrollments({ status })`, `reload`
- 신규 `src/enrollment/MyEnrollmentsPage.tsx`(`/my/enrollments`)
  - 상태 탭: 전체·확정·대기·취소·수료
  - 표: 과정(상세 링크 `/courses/:courseId`), 시작일, 장소, 상태 칩(대기는 "대기 N번"), 신청 시각, 취소 버튼(`cancellable`일 때만, D-55)
  - 취소 → 확인 대화상자 → `cancelEnrollment` → 목록 다시 불러오기. 오류는 `detail`
  - 빈 목록 문구
  - 확인 대화상자는 `admin/components/ConfirmDialog`를 import하지 않는다(경계). `enrollment/` 안에 간단히 두거나 MUI `Dialog`를 직접 쓴다
- 신규 `src/enrollment/labels.ts`: 신청 상태 라벨(확정·대기·취소·수료), 수료 실패 사유 라벨(작업 6에서도 씀)
- `src/App.tsx`: `/my/enrollments`를 `<RequireAuth>`로 감싸 추가

**테스트**
- `enrollment/MyEnrollmentsPage.test.tsx`: 탭 클릭 시 `status`로 호출, 대기 "대기 N번", `cancellable`일 때만 취소 버튼, 취소 확인 후 API 호출과 다시 불러오기, 취소 오류 `detail`, 빈 목록

**완료 확인:** `npm test`, `npm run build -w apps/course-mfe`

---

## 작업 6. 관리자 명단·수료 (Step 16)
**변경 파일**
- 신규 `src/enrollment/useRoster.ts`: `getRoster(sessionId)`, `complete(ids)`, `revertCompletion(ids)`, `reload`
- 신규 `src/enrollment/RosterPage.tsx`(`/admin/sessions/:sessionId/roster`)
  - 머리: 과정명(`/admin/courses/:courseId` 링크), 시작일, 장소, 정원, 회차 상태
  - 신청자 표(`enrolled`): 체크박스, 사번, 이름, 상태 칩(확정/수료), 신청 시각. 머리 체크박스 = 전체 선택. 사번·이름이 null이면 "-"(계정 없는 사원)
  - 대기자 표(`waiting`): 순번, 사번, 이름, 신청 시각
  - "수료 처리"·"수료 취소": 선택이 없거나 `completionAvailable=false`면 비활성. false면 안내 "종료된 회차에서만 수료 처리할 수 있습니다. 시작일 전에 종료(폐강)된 회차는 수료할 수 없습니다."
  - 결과: "N명을 수료 처리했습니다." / "N명의 수료를 취소했습니다." + 실패 목록(사번·이름 + 사유 라벨: ALREADY_COMPLETED "이미 수료", NOT_COMPLETED "수료 상태가 아님", WAITING "대기 중", CANCELLED "취소됨", NOT_ENROLLED "신청 없음")
  - 한 번의 요청으로 보낸다(정원 ≤ 500, D-61). 처리 후 명단 다시 불러오기와 선택 해제. 409·404는 `detail`
- `src/App.tsx`: `/admin/sessions/:sessionId/roster`를 `<RequireAuth admin>`으로 감싸 **`/admin/*`보다 위에** 추가(`admin/`이 `enrollment/`를 import하지 않도록 App에 둔다)
- `src/admin/pages/AdminCourseEditPage.tsx`: 회차 행 "관리" 열에 **모든 상태(종료 포함)**에서 "명단" 버튼(`/admin/sessions/:id/roster` 링크). 수정·마감·종료 버튼은 지금처럼 종료 전에만
- `src/admin/components/SessionDialog.tsx`: 정원 검증을 1~500으로(D-61), 문구 "1~500 사이의 정수를 입력하세요."

**테스트**
- `enrollment/RosterPage.test.tsx`: 명단·대기 순번 표시, 전체 선택, 선택한 ID로 `complete` 호출, 결과·실패 사유 표시, 처리 후 다시 불러오기, `completionAvailable=false`면 두 버튼 비활성과 안내, 수료 취소 호출, 409 `detail`
- `admin/pages/AdminCourseEditPage.test.tsx`에 추가: 종료 회차에도 "명단" 링크
- `admin/components/SessionDialog.test.tsx`에 추가: 정원 501 오류, 500 통과

**완료 확인:** `npm test`, `npm run build -w apps/course-mfe`

---

## 작업 7. PR B 마무리 (메인 세션)
- 백엔드 + `course-mfe` dev 서버로 설계명세 **브라우저 확인 표 15단계 전체**를 실행하고 결과를 표로 남긴다. 13번(수료 취소)으로 "자바 기초" 수료 상태를 원래대로(확정) 돌려 둔다
- 데모로 만든 "데모 과정"은 종료해 둔다(삭제 API 없음). 남은 데이터를 PR에 적는다
- `README.md`, `CLAUDE.md` 갱신
- critical-reviewer(설계명세 + PR B diff + 작업별 검토 결과) → 개발자 보고 → 커밋·PR은 개발자 확인 후

---

## 작업 순서
```
PR A: 1 → 2 → 3      (PR #17 머지 후 main에서)
PR B: 4 → 5 → 6 → 7  (PR A 머지 후 main에서)
```
- 4·5·6은 모두 `App.tsx`나 `enrollment/labels.ts`를 건드리므로 순서대로 한다.

## 위험 영역 (critical-reviewer 중점)
1. **401 처리:** 로그인 401은 이벤트 없음, 여러 401에도 from 유지, 403에 로그아웃하지 않음
2. **토큰 노출:** 토큰을 콘솔·URL·로그에 남기지 않음. `localStorage` 키 두 개만 사용(D-63)
3. **경계:** `enrollment/` ↛ `pages/`·`admin/`, `admin/` ↛ `enrollment/`, 생성 코드 무수정
4. **서버 판단 존중:** 화면이 정원·대기 순번·취소 가능 여부를 계산하지 않고 응답(`waitingNumber`, `cancellable`, `completionAvailable`)을 쓴다
5. **부분 성공 표시:** 실패 목록이 요청한 사람과 정확히 맞는지(D-56)
6. **기존 화면 회귀:** 과정 목록·상세·관리자 등록·수정이 그대로 동작(기존 테스트 + 확인 표)
