# 5회차 화면: 로그인, 신청·내 신청 내역, 관리자 명단·수료 — 설계명세 (초안)

## Context
5회차 교재 Step 13~16에 해당한다. 백엔드(NFR-03 인증, FR-04~08)가 끝났으므로 하나의 React 앱(`frontend/apps/course-mfe`, 포트 3001)에 로그인과 나머지 화면을 붙여, FR-01~08을 브라우저에서 처음부터 끝까지 쓸 수 있게 한다. MFE 분할(6회차)은 범위 밖이지만, 6회차에 옮겨 갈 곳별로 폴더를 미리 나눈다.

관련 결정: D-44~D-55(인증·내 신청 내역), D-56~D-59(명단·수료), D-02·D-30(신청·취소 기한), D-25(종료 과정 표시), D-27(관리자 경로), NFR-03(화면 권한은 편의, 실제 차단은 백엔드).

**출발점:** `feature/fr-08-roster-completion`의 로컬 커밋 `7aa86d9`(FR-08, push 전). 생성 API 클라이언트에 `AuthApi`, `EnrollmentApi`(apply·get·cancel·getMyEnrollments), `CourseAdminApi`(과정·회차 관리, getRoster·complete·revertCompletion), `CourseApi`가 있다.
지금 화면: 과정 목록(`/`), 과정 상세(`/courses/:id`, 회차 표만), 관리자 과정 목록·등록·수정(`/admin/courses`, `/admin/courses/new`, `/admin/courses/:courseId`, 회차 추가·수정·마감·종료). API는 `src/api/courseApi.ts`가 `Configuration({ basePath: '' })`로 만들고, Vite 프록시가 `/api`를 8080으로 넘긴다. **토큰을 붙이지 않아 지금 관리자 화면은 401이다.**

**범위**
- Step 13: 공통 HTTP 인스턴스와 API 인스턴스 정리, `preview.proxy`
- Step 14: 로그인 화면, 로그인 상태, 보호 라우트, 상단 바
- Step 15: 과정 상세의 회차별 신청 버튼, 내 신청 내역(상태 필터, 취소)
- Step 16: 관리자 회차 명단(수료·수료 취소). 과정 등록·수정 화면은 이미 있으므로 토큰 연결과 명단 링크만 추가
- 교재 6-2 확인 표를 우리 데이터에 맞게 고친 확인 표(아래)로 브라우저 검증

**범위 밖**
- MFE 분할(6회차), 백엔드 수정, 생성 코드(`packages/api-client/src`) 수정
- 리프레시 토큰, 비밀번호 변경

**상태:** 아래 질문은 2026-11-27 개발자가 모두 답했다(D-62~D-65). 개발자의 "계획 작성" 지시(2026-11-27)를 설계명세 승인으로 보고 구현계획 [docs/plans/UI-05-login-and-screens.md](../plans/UI-05-login-and-screens.md)를 썼다.

## 개발자 확인 결과 (2026-11-27)
Q1 localStorage(D-63), Q2 제안 경로(D-64), Q3 정원 상한 500으로 분할 불필요(D-59·D-61), Q4 수료 처리 + 수료 취소(D-65), Q5 과정 수정 화면의 회차 행 "명단" 버튼(D-64). 아래 표는 질문 당시 기록이다.

| # | 질문 | 초안의 제안 | 이유 |
|---|---|---|---|
| Q1 | 토큰 저장 위치 | `localStorage`(`eduhub.accessToken`, `eduhub.user`), 만료 60분(D-44) | 교재와 같고, 새로고침해도 로그인이 유지된다. XSS에 토큰이 노출될 수 있다는 위험은 문서에 남긴다(교재 🔐). 대안: `sessionStorage`(탭을 닫으면 로그아웃) |
| Q2 | 경로 | `/login`, `/my/enrollments`, `/admin/sessions/:sessionId/roster`. 기존 `/`, `/courses/:id`, `/admin/courses/...`는 그대로 | 교재의 `/courses`·`/admin/courses/:id/edit`로 바꾸면 기존 화면·테스트를 고쳐야 한다 |
| Q3 | "전체 수료"(D-13·D-59) | 명단 화면에 "전체 선택" 체크박스를 두고, 500명이 넘으면 화면이 500명씩 나눠 보낸다(부분 성공이라 다시 보내도 안전) | FR-08 최종 검토 W-2. 백엔드 정원 상한을 두기로 하면 나눌 필요가 없다 |
| Q4 | 수료 취소 버튼 | 명단 화면에 "수료 처리"와 "수료 취소" 두 버튼(선택한 사람 대상) | D-14 |
| Q5 | 관리자 화면 진입 | 상단 바 "관리"(관리자만), 과정 수정 화면의 회차 행에 "명단" 버튼 | 명단은 회차 단위라 회차 행에서 들어가는 것이 자연스럽다 |

## 폴더 구조 (6회차 분할을 위한 경계)
```text
frontend/apps/course-mfe/src/
├── main.tsx, App.tsx, layout/        # 시작점, 상단 바·라우팅          → 6회차: shell
├── api/
│   ├── http.ts                       # tokenStore, Axios 인스턴스, 401 처리 → 6회차: packages
│   ├── courseApi.ts                  # 기존. http를 쓰도록 한 줄 변경
│   └── clients.ts                    # authApi, enrollmentApi (courseAdminApi는 courseApi.ts에 이미 있음)
├── auth/                             # AuthContext, RequireAuth, LoginPage → 6회차: shell
├── pages/, hooks/, admin/            # 기존 과정 화면                   → 6회차: course-mfe
└── enrollment/                       # EnrollButton, MyEnrollmentsPage, RosterPage → 6회차: enrollment-mfe
```
- `enrollment/`는 `pages/`·`admin/`을 import하지 않는다. `pages/`는 `enrollment/EnrollButton`만 import한다(6회차에 remote 컴포넌트가 될 자리).
- 모든 API 호출은 `src/api`의 인스턴스로만 한다. 화면에서 `axios.create`·`fetch`·`localhost:8080`을 쓰지 않는다.

## Step 13. 공통 HTTP와 프록시
- `api/http.ts`
  - `tokenStore`: `get()`, `set(token, user)`, `clear()`, `user()` — `localStorage` 접근은 try/catch
  - `http = axios.create()`. 요청 인터셉터: 토큰이 있으면 `Authorization: Bearer …`
  - 응답 인터셉터: **401이고 그 요청이 보낸 토큰이 지금 토큰과 같으면** 토큰을 지우고 `window`에 `eduhub:unauthorized` 이벤트(D-66: 이전 토큰 요청의 늦은 401은 무시). **403은 토큰을 지우지 않는다**(관리자 화면을 연 사원이 로그아웃되면 안 됨)
  - 로그인 요청(`/api/v1/auth/login`)의 401(`LOGIN_FAILED`)은 이벤트를 보내지 않는다(로그인 화면이 직접 메시지를 보여 준다)
- `api/courseApi.ts`: `new CourseApi(configuration, undefined, http)`, `CourseAdminApi`도 같게
- `api/clients.ts`: `authApi`, `enrollmentApi`
- `vite.config.ts`: `preview.proxy`에도 `/api`
- 기존 테스트가 생성 클라이언트 타입(`AxiosResponse`)으로 깨지면 `as never`로 맞춘다(교재 Step 13 ③)

## Step 14. 로그인
- `auth/AuthContext.tsx`: `user`, `expired`, `login(employeeNo, password)`, `logout()`
  - 시작 시 `tokenStore.user()`로 초기화, 토큰이 있으면 `/api/v1/me`로 한 번 확인
  - `eduhub:unauthorized`를 들으면 **로그인 상태였을 때만** `user=null`, `expired=true`. AuthContext는 이동하지 않는다(2026-11-27 변경, D-66). 보호 라우트에 있으면 `RequireAuth`가 `user=null`을 보고 `/login`으로 보낸다(from = 현재 경로+쿼리). 공개 화면은 그대로 두고 상단 바만 비로그인이 된다. 401이 여러 번 와도 두 번째부터는 이미 비로그인이라 무시되고, `/login`에는 RequireAuth가 없어 처음 from이 유지된다(교재 Step 14 두 번째 💡)
  - `expired`는 이동 state가 아니라 **컨텍스트 상태**로 둔다(교재 첫 번째 💡). 로그인 성공 또는 `/login`이 아닌 경로로 이동하면 해제한다
  - 로그아웃은 토큰을 먼저 지우고 `/`로 이동과 상태 비우기를 한 transition에서 한다(관리자 화면에서 로그아웃해도 `/login`이 아니라 `/`)
  - 다른 탭의 `localStorage` 변경(`storage` 이벤트)을 들어 사용자 정보를 다시 읽는다(D-67)
  - `LoginPage`의 from은 `/`로 시작하고 `//`·`/\`·`/login`으로 시작하지 않을 때만 쓴다
- `auth/RequireAuth.tsx`: `admin` prop. 로그인 안 했으면 `/login`(from 저장). admin인데 관리자가 아니면 "관리자만 사용할 수 있는 화면입니다." 안내(이동하지 않음)
- `auth/LoginPage.tsx`: 사번·비밀번호. 성공하면 `from`으로(없거나 `/login`이면 `/`). 실패(401 `LOGIN_FAILED`)면 "사번 또는 비밀번호가 올바르지 않습니다.", `expired`면 "로그인이 만료되었습니다. 다시 로그인해 주세요."
- `layout/AppHeader.tsx`: 교육과정(`/`), 로그인 시 내 신청 내역, 관리자면 관리(`/admin/courses`), 이름·로그아웃 또는 로그인
- `main.tsx`: `ThemeProvider → BrowserRouter → AuthProvider → App`
- **화면의 권한 확인은 편의일 뿐이다.** 실제 차단은 백엔드 401·403(D-48)이다.

## Step 15. 수강생 화면
- `pages/CourseDetailPage`: 회차 표에 "신청" 열 추가. 종료된 과정(D-25)이면 신청 열을 숨긴다. 회차마다 `<EnrollButton session={…} />`
- `enrollment/EnrollButton`
  - 로그인 안 했으면 "로그인 후 신청"(`/login`, from = 현재 상세)
  - 회차가 모집 중이 아니면 비활성("신청 마감"/"종료")
  - 종료된 회차는 남은 자리 칸에 숫자 대신 "종료"를 보여 준다(D-62)
  - 누르면 `enrollmentApi.applyEnrollment` → 결과 문구는 **응답에서**: 확정 "신청이 확정되었습니다.", 대기 "대기 N번으로 등록되었습니다."(`waitingNumber`)
  - 409는 응답 `detail`을 그대로 보여 준다(중복 신청, 대기 마감 `WAITLIST_FULL`, 기한 지남 등). 화면이 정원을 직접 계산하지 않는다
  - 성공 후 상세를 다시 불러 남은 자리를 갱신한다
- `enrollment/MyEnrollmentsPage`(`/my/enrollments`, 로그인 필요)
  - 상태 필터 탭(전체·확정·대기·취소·수료) → `getMyEnrollments({ status })`
  - 표: 과정(상세 링크), 시작일, 장소, 상태 칩(대기는 "대기 N번"), 취소 버튼(`cancellable`일 때만, D-55)
  - 취소 확인 대화상자 → `cancelEnrollment` → **목록을 다시 불러온다**(대기자 자동 확정은 서버가 한다)

## Step 16. 관리자 화면
- 기존 과정 등록·수정 화면은 그대로 두고 `http`로 토큰만 붙인다. 라우트를 `RequireAuth admin`으로 감싼다
- `admin/pages/AdminCourseEditPage`의 회차 행 "관리" 열에 "명단" 버튼 → `/admin/sessions/:sessionId/roster`
- `enrollment/RosterPage`(`/admin/sessions/:sessionId/roster`, 관리자)
  - 머리: 과정명(과정 수정 화면 링크), 시작일, 장소, 정원, 회차 상태
  - 신청자 표(`enrolled`): 체크박스, 사번, 이름, 상태 칩(확정/수료), 신청 시각. "전체 선택"
  - 대기자 표(`waiting`): 순번, 사번, 이름, 신청 시각(체크박스 없음)
  - 버튼 "수료 처리", "수료 취소" — `completionAvailable`이 false면 비활성과 안내("종료된 회차에서만 수료 처리할 수 있습니다. 시작일 전에 종료(폐강)된 회차는 수료할 수 없습니다.")
  - 결과: "N명을 수료 처리했습니다." + 실패 목록(사번·이름과 사유 문구: ALREADY_COMPLETED "이미 수료", NOT_COMPLETED "수료 상태가 아님", WAITING "대기 중", CANCELLED "취소됨", NOT_ENROLLED "신청 없음")
  - 정원 상한이 500(D-61)이라 선택 인원은 항상 500명 이하이고, 한 번의 요청으로 보낸다
  - 처리 후 명단을 다시 불러온다. 409는 `detail`을 보여 준다

## 테스트 (Vitest + Testing Library)
- `http`: 토큰 첨부, 토큰 없으면 헤더 없음, 401이면 토큰 삭제·이벤트, 403은 유지, 로그인 401은 이벤트 없음
- `AuthContext`: 로그인·로그아웃(관리자 화면에서도 `/`), 보호 라우트에서 401 이벤트 → `/login`과 `expired`, **401이 두 번 와도 원래 가려던 곳 유지**, 공개 화면 401은 이동 없음, 비로그인 401 무시, 다른 탭 로그아웃·계정 전환(D-67)
- `http`: 요청 중 토큰이 바뀐 뒤의 401은 새 토큰 유지(D-66)
- `App`: `/admin/*`가 RequireAuth admin으로 감싸져 있음
- `RequireAuth`: 비로그인 → `/login`, 사원이 관리자 화면 → 안내
- `LoginPage`: 성공 시 from으로, 실패 문구, 만료 문구
- `EnrollButton`: 비로그인 문구, 확정·대기 문구, 409 detail
- `MyEnrollmentsPage`: 필터 호출, `cancellable`일 때만 취소 버튼, 취소 후 다시 불러옴
- `RosterPage`: 명단 표시, 전체 선택, 결과·실패 사유, `completionAvailable=false`면 비활성
- 기존 화면 테스트(라우터 사용 화면)는 `MemoryRouter`와 `AuthProvider`로 감싼다
- `npm run build`(`tsc -b && vite build`)와 `npm test` 통과

## 브라우저 확인 표 (교재 6-2를 우리 데이터에 맞게 고침)
dev 데이터: 계정 E1001 김사원·E1002 이사원·A0001 박관리(비밀번호 `dev-password`), "자바 기초" 종료 회차에 두 사원 확정(D-50). 기존 과정의 회차 날짜는 처음 데이터를 넣은 날 기준이라 일부가 이미 지났다. 대기 흐름용 정원 2 회차는 3번에서 관리자가 만든다. 대기 상한은 정원의 50%(소수점 버림, D-05)라서 정원 1이면 대기할 수 없다(2026-11-30 브라우저 확인에서 정정).

| # | 할 일 | 기대 결과 |
|---|---|---|
| 1 | 로그인하지 않고 `/` → "자바 기초" 클릭 | 상세와 회차 표, 모집 중 회차마다 "로그인 후 신청" |
| 2 | 로그인하지 않고 `/my/enrollments` | `/login`으로 이동 → E1001 로그인 → 내 신청 내역으로 돌아오고 "자바 기초" 확정(취소 버튼 없음)이 보임 |
| 3 | A0001로 관리 → 과정 등록("데모 과정") → 회차 추가(시작일 7일 뒤, 정원 2. 501은 거절되는지도 확인) | 수정 화면으로 이동, 회차가 표에 보임. 정원 501은 "1~500 사이의 정수를 입력하세요." |
| 4 | E1001과 A0001로 "데모 과정" 회차 신청 | 둘 다 "신청이 확정되었습니다.", 남은 자리 0 |
| 5 | 로그아웃 → E1002로 같은 회차 신청 | "대기 1번으로 등록되었습니다.", 내 신청 내역 "대기" 필터에 대기 1번 |
| 6 | E1002로 `/admin/sessions/{자바 기초 종료 회차}/roster` | "관리자만 사용할 수 있는 화면입니다." (백엔드도 403) |
| 7 | E1001로 내 신청 내역에서 "데모 과정" 취소 | 상태가 취소 → E1002로 로그인하면 확정(대기자 자동 확정) |
| 8 | A0001로 "데모 과정" 회차 명단 | 박관리·이사원 확정, 대기자 없음, 수료 버튼 비활성과 안내(모집 중) |
| 9 | A0001로 "데모 과정" 수정 화면에서 과정 종료 | "종료된 과정" 표시, 상세에는 종료 표시·신청 열 없음 |
| 10 | A0001로 "자바 기초" 종료 회차 명단 → 김사원 선택 → 수료 처리 | "1명을 수료 처리했습니다.", 김사원 옆에 수료 |
| 11 | 같은 화면에서 전체 선택 → 수료 처리 | 이사원 처리, 김사원은 실패 목록 "이미 수료" |
| 12 | E1001로 내 신청 내역 | "자바 기초"가 수료 |
| 13 | A0001로 김사원·이사원 수료 취소 | 둘 다 확정으로 돌아옴(데모 후 원상 복구) |
| 14 | 개발자 도구에서 `localStorage`의 `eduhub.accessToken`을 아무 값으로 바꾸고 `/my/enrollments` 새로고침 | 로그인 화면 + "로그인이 만료되었습니다", 토큰 삭제됨. 다시 로그인하면 내 신청 내역으로 |
| 15 | 위조 토큰이 남은 상태로 `/` | 과정 목록이 그대로 보임(D-52) |

- 9번에서 "데모 과정"을 종료하면 그 회차는 종료되지만 시작일 전이라 수료할 수 없다(D-57). 9번 뒤 그 회차 명단을 다시 열어 수료 버튼이 비활성이고 폐강 안내가 보이는지 확인한다(8번은 "모집 중"이라 비활성인 경우).
- 데모를 반복하면 "데모 과정"이 쌓인다. 테스트 데이터 정리 방법은 런북에 적는다.

## 위험과 확인할 점
- **토큰 노출:** `localStorage`는 XSS에 취약하다(Q1). 만료 60분으로 피해를 줄인다.
- **401 처리 경쟁:** 만료 토큰으로 여러 요청이 동시에 401을 받아도 원래 가려던 곳이 `/login`으로 덮이지 않아야 한다. 이전 토큰 요청의 늦은 401이 새 로그인을 지우지 않아야 한다(D-66, 테스트로 고정).
- **403에 로그아웃하지 않기:** 관리자 화면을 연 사원이 로그아웃되면 안 된다.
- **경계 유지:** `enrollment/`가 `pages/`를 import하면 6회차 분할이 어려워진다(리뷰 체크).
- **생성 코드 수정 금지:** 토큰 처리는 `src/api`에만.
- **diff 규모:** 화면 4개 단계라 1,000줄을 넘을 가능성이 높다. 구현계획에서 Step 13~14와 15~16을 나눠 PR 두 개로 하는 것을 제안한다.
