# UI-06 마이크로프론트엔드 분할과 한 주소 배포 — 설계명세

## Context
- UI-05까지 `frontend/apps/course-mfe` 하나가 로그인과 모든 화면을 가진다. 폴더는 갈 곳별로 나눠 두었다(`auth/`·`layout/` → shell, `enrollment/` → enrollment-mfe, `pages/`·`hooks/`·`admin/` → course-mfe, `api/` → api-client).
- 이번 작업은 교재 6회차 4장(따라하기 ①) Step 1~4를 우리 코드에 맞춘다.
  - Step 1~3: shell(3000, host) + course-mfe(3001, remote) + enrollment-mfe(3002, remote)로 나누고, 화면 기능은 바꾸지 않는다.
  - Step 4: 세 앱의 빌드 결과를 한 주소(백엔드 8080)에서 서비스하고, 앱별 배포·롤백 스크립트를 둔다.
- 참고: 교재 `sessions/session-06-plugins-artifacts-mfe.md` 1-1~1-5, 4장 Step 1~4.
- **범위 밖:** FR-09 알림, 플러그인·아티팩트(교재 5~7장), nginx(교재 Step 4-7, 선택), 새 화면 기능.

## 개발자 결정 (2026-12-03)
| # | 질문 | 답 | 결정 사항 |
|---|---|---|---|
| Q1 | 범위 | Step 1~4 모두 | D-68 |
| Q2 | api-client 구조 | 생성 코드를 `src/generated/`로 옮기고 손으로 쓴 코드를 `src/`에 | D-69 |
| Q3 | remote가 로그인 사용자를 아는 방법 | shell이 props·key로 넘긴다(remote는 로그인 상태를 직접 읽지 않는다) | D-70 |
| Q4 | 진행 방식 | 이 세션에서 작업마다 implementer → reviewer, 순서대로(워크트리 병렬 안 함) | — |

아래 제안은 2026-12-03 개발자 승인("승인, 계획 작성")으로 확정했다(D-71, D-72, PR 분할은 D-68):
- **D-71 경로 유지:** 교재 경로(`/courses`, `/admin/courses/:id/edit`)로 바꾸지 않고 지금 경로를 그대로 쓴다. `/`(목록), `/courses/:id`, `/login`, `/my/enrollments`, `/admin/sessions/:sessionId/roster`, `/admin/*`(course-mfe의 관리자 라우트).
- **D-72 화면 파일 서비스:** 빌드한 화면은 jar에 넣지 않고 실행 시 정해지는 폴더(`eduhub.web-root`, 기본 `../run/web`, 환경 변수 `EDUHUB_WEB_ROOT`, 빈 값이면 끔)에서 백엔드가 서비스한다. `/api` 밖 경로는 인증 없이 열고, API 보호 규칙은 그대로 둔다.
- **PR 두 개로 나눈다:** PR A = Step 1~3(구조 분할, 프론트만), PR B = Step 4(한 주소 배포, 백엔드 설정·스크립트 포함). Step 4는 분할이 끝나야 확인할 수 있고, 백엔드 보안 설정이 바뀌어 따로 검토하는 편이 안전하다.

## 최종 구조
```text
frontend/
├── packages/api-client/            # 공통 HTTP·API (shared singleton)
│   └── src/
│       ├── generated/              # OpenAPI 생성 코드 (손으로 고치지 않음, D-69)
│       ├── auth.ts (+test)         # tokenStore, http(토큰 첨부·401 처리), 이벤트 이름 ← course-mfe/api/http.ts
│       ├── errors.ts               # getErrorMessage ← course-mfe/api/errors.ts (세 앱 공통)
│       └── index.ts                # generated·auth·errors 내보내기 + authApi·courseApi·courseAdminApi·enrollmentApi 인스턴스
└── apps/
    ├── shell/ :3000 (host)         # 테마·라우터·로그인 상태·보호 라우트·상단 바·remote 조립
    ├── course-mfe/ :3001 (remote)  # 과정 목록·상세·관리자 과정 화면 (FR-01~03)
    └── enrollment-mfe/ :3002 (remote)  # 신청 버튼·내 신청 내역·명단·수료 (FR-04~08)
```

### 무엇이 어디로 가나 (`git mv`로 옮겨 이력을 잇는다)
| 지금 (`apps/course-mfe/src/`) | 옮길 곳 | 바뀌는 것 |
|---|---|---|
| `api/http.ts`, `http.test.ts` | `packages/api-client/src/auth.ts`, `auth.test.ts` | import 경로(`./generated/api`) |
| `api/clients.ts`, `courseApi.ts`의 인스턴스 | `packages/api-client/src/index.ts` | 인스턴스를 패키지가 만든다. `courseApi.ts`는 다시 내보내기만(기존 훅·테스트 경로 유지) |
| `api/errors.ts` | `packages/api-client/src/errors.ts` | import 경로 |
| `packages/api-client/src/*.ts`(생성 코드) | `packages/api-client/src/generated/` | `generate:api`의 출력 경로 `-o src/generated` |
| `auth/AuthContext`, `RequireAuth`, `LoginPage`(+테스트) | `apps/shell/src/auth/` | import 경로 |
| `layout/AppHeader`(+테스트), `main.tsx`, `App.tsx`(+테스트), `test/` | `apps/shell/src/` | `App.tsx`: 화면 import → remote `React.lazy` + 오류 경계 |
| `enrollment/EnrollButton`(+테스트) | `apps/enrollment-mfe/src/components/` | `useAuth` 대신 props(`loggedIn`), 내부 key 제거(shell이 key) |
| `enrollment/MyEnrollmentsPage`, `RosterPage`, `useMyEnrollments`, `useRoster`, `labels`(+테스트) | `apps/enrollment-mfe/src/pages/`, `hooks/`, `labels.ts` | `useAuth`·내부 key 제거(shell이 key), import 경로 |
| `pages/`, `hooks/`, `admin/`, `constants/` | 그대로(course-mfe) | `CourseDetailPage`: `EnrollButton` 직접 import → 슬롯 |

## 쪼갤 때 바뀌는 것 (나머지는 옮기기만)
1. **토큰 처리 한 벌:** `http`·`tokenStore`·인스턴스를 api-client가 만든다. 모든 앱이 `@eduhub/api-client`로만 API를 부르고, 이 패키지를 `shared` singleton으로 둔다. 401 → `eduhub:unauthorized` 이벤트는 그대로(D-66).
2. **로그인 사용자 전달(D-70):** remote는 shell의 `useAuth`를 import할 수 없다. 교재는 remote가 `tokenStore.user()`를 직접 읽지만, 그러면 탭 간 계정 전환(D-67)을 따라가지 못한다. 그래서:
   - shell이 remote 화면을 `key={user?.employeeId ?? 'anonymous'}`로 감싼다 → 사용자가 바뀌면 remote 상태가 새로 시작된다(UI-05 W-1과 같은 효과를 한 곳에서).
   - `EnrollButton`은 `loggedIn` prop으로 "로그인 후 신청"/"신청"을 고른다.
   - 명단 화면의 관리자 확인은 지금처럼 shell의 `RequireAuth admin`이 한다. remote는 권한을 판단하지 않는다(최종 판단은 백엔드 401·403, D-48).
3. **remote끼리 import 금지(슬롯):** `CourseDetailPage`는 `renderSessionAction?: (session, ctx: { onChanged: () => void }) => ReactNode` prop을 받아 신청 열에 그린다. shell이 `/courses/:id`에서 enrollment-mfe의 `EnrollButton`을 넣고, 신청 성공 시 `ctx.onChanged`(= 상세 다시 불러오기)를 부른다. 신청 열 표시 조건(종료 과정은 숨김, D-25)과 "종료" 표시(D-62)는 course-mfe가 그대로 가진다. 슬롯이 없으면(단독 실행) 신청 열을 그리지 않는다.
4. **remote는 실행 중에 불러온다:** shell `App.tsx`는 `React.lazy(() => import('courseMfe/…'))` + `Suspense` + 라우트별 오류 경계. remote 서버가 꺼져 있으면 그 자리에만 "화면을 불러오지 못했습니다. 잠시 후 다시 시도하세요." 상단 바·로그인 화면은 그대로.
5. **테마·라우터·React 한 벌:** `ThemeProvider`·`CssBaseline`·`BrowserRouter`·`AuthProvider`는 shell에만. 세 앱 모두 `shared`에 `react`, `react-dom`(`^18.0.0`), `react-router-dom`, `@mui/material`, `@emotion/react`, `@eduhub/api-client`를 `singleton: true`로 같게 둔다. remote의 `main.tsx`는 단독 실행용(개발 편의)이고 shell에서 쓰이지 않는다.

### remote가 노출하는 모듈
| remote | 이름 | 노출 | 비고 |
|---|---|---|---|
| course-mfe | `courseMfe` | `./CourseListPage`, `./CourseDetailPage`, `./AdminRoutes` | 관리자 화면은 지금의 `AdminRoutes`(목록·등록·수정)를 통째로 |
| enrollment-mfe | `enrollmentMfe` | `./EnrollButton`, `./MyEnrollmentsPage`, `./RosterPage` | |

- shell은 `src/remotes.d.ts`에 위 6개를 직접 선언하고, 플러그인 타입 생성은 `dts: false`로 끈다.

### Module Federation 도구
- `@module-federation/vite`(Module Federation 공식, 1.25.x, peer `vite ^5||^6||^7||^8`)를 세 앱 devDependency로 추가한다. 지금 Vite 6.4를 그대로 쓴다(업그레이드하지 않음). `@originjs/vite-plugin-federation`은 쓰지 않는다.
- 개발 서버: shell 3000, course-mfe 3001, enrollment-mfe 3002, 모두 `strictPort`, `/api` → 8080 프록시(server·preview).
- 테스트(Vitest)는 federation 플러그인 없이 돈다(`mode === 'test'`이면 빼거나 `vitest.config`를 따로 둔다 — 구현계획에서 확정).

## Step 4. 한 주소 배포 (PR B)
- **빌드:** 세 앱에 `build:deploy`(`tsc -b && vite build --mode deploy`). deploy 모드에서 remote는 `base: '/mfe/course/'`·`'/mfe/enrollment/'`, shell은 remote 진입 파일을 `/mfe/course/remoteEntry.js`·`/mfe/enrollment/remoteEntry.js`에서 받는다. 개발 서버·`build`는 그대로.
- **폴더 구성(운영 웹 서버와 같음):** `<web-root>/shell/`, `<web-root>/mfe/course/`, `<web-root>/mfe/enrollment/`. 저장소에 넣지 않는다(`.gitignore`에 `run/`).
- **백엔드(`common.web` 패키지, 도메인과 무관):**
  - `eduhub.web-root: ${EDUHUB_WEB_ROOT:../run/web}` (`application.yml`). 비어 있으면 아래 두 빈이 만들어지지 않는다.
  - `FrontendResourceConfig`: `/index.html`·`/*.js` → shell(no-cache), `/assets/**` → shell/assets(1년, immutable), `/mfe/*/remoteEntry.js`(no-cache), `/mfe/*/assets/**`(1년, immutable).
  - `SpaForwardController`: `/`, `/login`, `/courses/**`, `/my/**`, `/admin/**` → `forward:/index.html`(새로고침·직접 접속).
  - `SecurityConfig`: `/api/`로 시작하지 않는 요청은 `permitAll`(화면 파일). `/api` 규칙은 바꾸지 않는다.
  - `build.gradle.kts`: `processResources`에서 `static/**`·`public/**` 제외(화면 파일이 jar에 들어가지 않게).
- **배포 스크립트:** `scripts/deploy-frontend.ps1`(Windows PowerShell 5.1+)·`deploy-frontend.sh`. 앱 하나를 `.new`에 복사 → 이름 바꿔 교체, 직전 버전은 `.prev`, `-Rollback`으로 되돌림(문제 버전은 `.broken`).

## 확인 표
### PR A (개발 서버 3000·3001·3002 + 백엔드 8080, http://localhost:3000)
- **기능 회귀:** UI-05 브라우저 확인 표 15단계(정정본)를 3000에서 그대로 → 결과가 같아야 한다.
- **MFE 고유:**

| # | 할 일 | 기대 결과 |
|---|---|---|
| M1 | Network 탭 | `remoteEntry.js`를 3001·3002에서 받는다(개발 모드의 `loadShare` 모듈은 정상) |
| M2 | remote 화면의 버튼 색·글꼴 | shell 테마와 같다(React·MUI 한 벌) |
| M3 | course-mfe(3001)를 끄고 `/` | 상단 바·로그인은 그대로, 목록 자리에만 "화면을 불러오지 못했습니다" |
| M4 | enrollment-mfe(3002)를 끄고 `/courses/{id}` | 상세는 보이고, 신청 열 자리만 실패 안내(또는 빈 칸) — 상세 전체가 깨지지 않음 |
| M5 | 탭 두 개, 한쪽에서 계정 전환 | 다른 탭의 내 신청 내역·신청 결과 문구가 새 사용자로 바뀐다(D-67) |

### PR B (개발 서버 모두 끈 상태, http://localhost:8080)
| # | 할 일 | 기대 결과 |
|---|---|---|
| N1 | UI-05 확인 표 15단계 | 개발 서버와 같은 결과 |
| N2 | `/courses/{id}`, `/admin/courses`에서 새로고침 | 같은 화면(404 아님) |
| N3 | Network 탭 | 모든 파일이 8080, remote는 `/mfe/course/…`, `/mfe/enrollment/…` |
| N4 | `remoteEntry.js`·`assets/` 응답 헤더 | `no-cache` / `max-age=31536000, public, immutable` |
| N5 | course-mfe 문구를 잠깐 바꿔 `build:deploy` → 배포 스크립트 → 새로고침 | 백엔드 재시작 없이 바뀐 화면(독립 배포). 확인 후 원래대로 |
| N6 | `-Rollback` → 새로고침 | 이전 화면, `.broken`에 문제 버전 |
| N7 | `EDUHUB_WEB_ROOT`를 빈 값으로 실행 | 화면 404, API 정상(화면 서비스만 꺼짐) |
| N8 | 화면 파일 경로를 토큰 없이 / API는 기존처럼 | 화면 200, 보호 API는 여전히 401·403 |

## 테스트
- api-client: 옮긴 `auth.test.ts`(Vitest jsdom)가 패키지에서 통과.
- shell: 옮긴 AuthContext·RequireAuth·LoginPage·AppHeader·App 테스트(remote 모듈은 `vi.mock`).
- course-mfe: 기존 목록·상세·관리자 테스트. 상세는 슬롯 테스트로 바뀐다(신청 열·종료 과정·슬롯 없음·`onChanged`).
- enrollment-mfe: 옮긴 EnrollButton·MyEnrollments·Roster 테스트(`useAuth`/AuthProvider 대신 props, 계정 전환 테스트는 shell App 테스트에서 key로).
- 백엔드(PR B): web-root가 비면 빈 미등록, 임시 폴더로 index.html forward·캐시 헤더, `/api` 보안 규칙 회귀(기존 테스트 + 화면 경로 permitAll).
- 전체: 테스트 수는 지금(130+3)에서 줄지 않아야 한다(옮긴 테스트는 그대로 유지).

## 위험과 확인할 점
1. **React·라우터·MUI·api-client가 두 벌:** `Invalid hook call`, `useNavigate() may be used only in the context of a <Router>`, 401 처리 두 벌. → 세 앱 `shared` 동일, M1·M2.
2. **D-66·D-67 회귀:** 토큰 처리 위치가 바뀌고 사용자 전달 방식이 바뀐다. → M5, UI-05 확인 표 14·15, App 테스트.
3. **생성 코드 위치 변경(D-69):** `generate:api` 출력 경로가 바뀐다. 다시 생성해도 `src/generated` 밖이 지워지지 않는지(생성기 `-o`가 디렉터리를 정리하지 않는지) 확인한다.
4. **Vite 6 + `@module-federation/vite` 1.25:** 교재는 Vite 8로 확인했다. 개발·빌드·미리보기·deploy 모드 모두 실제로 띄워 확인한다. Vitest와 federation 플러그인 충돌 가능성.
5. **보안 설정 완화(PR B):** "`/api` 밖 permitAll"이 API 보호를 약하게 하지 않는지(경로 정규화, `/api` 접두어 우회) critical-reviewer 중점.
6. **새 의존성 설치:** `@module-federation/vite`(npm 공개 패키지)를 내려받는다. lockfile 변경을 PR에 적는다.
7. **변경 규모:** 파일 이동이 많아 diff가 크다(이동은 rename으로 보이게). 1,000줄을 넘으면 보고한다.

## 문서
- `requirements.md`: D-68~D-72 추가.
- `README.md`: 세 앱 실행(3000·3001·3002), 한 주소 배포·롤백 절차.
- `CLAUDE.md`: 현재 단계, 프론트 구조·경계 규칙(교재 1-2의 네 가지 경계 + D-70).
- `.claude/launch.json`: shell·enrollment-mfe 추가.
- 구현계획 [docs/plans/UI-06-mfe-split.md](../plans/UI-06-mfe-split.md).
