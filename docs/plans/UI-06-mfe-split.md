# UI-06 마이크로프론트엔드 분할과 한 주소 배포 — 구현계획

설계명세: [docs/design/UI-06-mfe-split.md](../design/UI-06-mfe-split.md) (2026-12-03 승인). 결정 사항 D-68~D-72.

- **PR A** `feature/ui-06a-mfe-split` (main에서): 작업 1~4 — 구조 분할(Step 1~3), 프론트만
- **PR B** `feature/ui-06b-web-deploy` (PR A 머지 후 main에서): 작업 5~8 — 한 주소 배포(Step 4)

## 공통 규칙 (모든 작업)
- **기능은 바꾸지 않는다.** 화면 문구·동작·경로(D-71)는 UI-05와 같다. 옮긴 테스트는 지우지 않고 옮겨서 유지한다(테스트 수가 줄면 이유를 보고).
- **옮기기는 `git mv`.** 새로 쓰지 않는다. `git status`에서 renamed로 보여야 한다.
- **생성 코드 금지:** `packages/api-client/src/generated/`는 손으로 고치지 않는다(D-69). 백엔드는 PR B의 작업 6에서만.
- **경계:**
  - remote(course-mfe, enrollment-mfe)는 shell 파일을 import하지 않는다. remote끼리도 import하지 않는다.
  - remote는 `ThemeProvider`·`AuthProvider`·`BrowserRouter`를 만들지 않는다(단독 실행용 `main.tsx` 제외).
  - remote는 로그인 상태를 직접 읽지 않는다(D-70). `tokenStore.user()`로 화면을 바꾸지 않는다.
  - 모든 API 호출은 `@eduhub/api-client`의 인스턴스로. `axios.create`·`fetch`·`localhost:8080`을 화면 코드에 쓰지 않는다.
- **shared:** 세 앱의 federation `shared`는 같은 내용이다: `react`·`react-dom`(`singleton`, `requiredVersion: '^18.0.0'`), `react-router-dom`·`@mui/material`·`@emotion/react`·`@eduhub/api-client`(`singleton`). `dts: false`.
- **테스트:** 앱 폴더에서 `npx vitest run --no-file-parallelism`(watch 금지). Vitest에서는 federation 플러그인을 빼고 돈다(`defineConfig(({ mode }) => …)`에서 `mode !== 'test'`일 때만 `federation()`).
- **빌드:** `frontend/`에서 `npm run build -w apps/<앱>`. 작업이 끝날 때 손댄 앱이 모두 테스트·빌드를 통과해야 한다.
- **줄바꿈 LF**, 커밋하지 않는다(메인 세션이 PR 단위로 커밋). 범위 밖 파일이 필요하면 멈추고 보고한다.

---

# PR A — Step 1~3 (구조 분할)

## 작업 1. api-client 패키지 (메인 세션이 브랜치·설치, implementer가 코드)
**메인 세션 준비**
- `git switch -c feature/ui-06a-mfe-split` (main에서)
- `npm install -D @module-federation/vite@^1.25.2 -w apps/course-mfe` (lockfile 갱신. shell·enrollment-mfe는 작업 3에서 같은 버전으로)

**변경 파일**
- 생성 코드 이동: `packages/api-client/src/{api,base,common,configuration,index}.ts` → `src/generated/` (`git mv`). `.openapi-generator*` 메타 파일이 있으면 함께.
- `packages/api-client/package.json`
  - `generate:api`의 `-o src` → `-o src/generated`
  - `main`·`types`는 `src/index.ts` 유지(손으로 쓴 진입 파일)
  - description을 "src/generated는 생성 코드, src의 나머지는 손으로 쓴 코드"로
  - `test` 스크립트(`vitest run`)와 devDependencies(vitest, jsdom — course-mfe와 같은 버전)
  - peer/dependencies: `axios`(기존)
- `git mv apps/course-mfe/src/api/http.ts packages/api-client/src/auth.ts`, `http.test.ts` → `auth.test.ts`
  - import를 `./generated`로. 내보내는 것(`TOKEN_KEY`, `USER_KEY`, `UNAUTHORIZED_EVENT`, `AuthUser`, `tokenStore`, `configuration`, `http`)은 그대로
- `git mv apps/course-mfe/src/api/errors.ts packages/api-client/src/errors.ts`. MUI·React 의존이 있으면 멈추고 보고(패키지는 React에 의존하지 않는다)
- 신규 `packages/api-client/src/index.ts` (손으로 씀)
  - `export * from './generated'`, `export * from './auth'`, `export * from './errors'`
  - 인스턴스: `authApi`, `courseApi`, `courseAdminApi`, `enrollmentApi` = `new XxxApi(configuration, undefined, http)`. 인스턴스는 이 파일 한 곳에서만 만든다
- `packages/api-client/vitest.config.ts`(jsdom)
- course-mfe 정리(아직 한 앱)
  - `src/api/clients.ts` 삭제(`git rm`)
  - `src/api/courseApi.ts`는 `export { courseApi, courseAdminApi } from '@eduhub/api-client'`만
  - 모든 import를 `@eduhub/api-client`로: `../api/http`, `../api/clients`, `../api/errors`
  - 테스트의 `vi.mock('../api/clients')` 등은 `vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig()), enrollmentApi: {...} }))` 형태로

**테스트:** api-client에서 `auth.test.ts` 통과. course-mfe 전체(133개) 통과, 빌드 통과.
**완료 확인:** `npx vitest run`(packages/api-client), course-mfe 테스트·빌드. `git status`에서 rename 확인.

---

## 작업 2. 한 앱 안에서 경계 끊기 (D-70, 슬롯)
목적: 파일을 옮기기 **전에** 의존을 끊어, 작업 3이 순수한 이동이 되게 한다. 아직 course-mfe 한 앱이다.

**변경 파일**
- `pages/CourseDetailPage.tsx`
  - `EnrollButton` import 삭제
  - prop `renderSessionAction?: (session: SessionResponse, ctx: { onChanged: () => void }) => ReactNode`
  - 신청 열: `showEnroll && renderSessionAction`일 때만 열과 셀을 그린다(종료 과정 숨김 D-25, 종료 회차 "종료" D-62는 그대로). `ctx.onChanged`는 `reload`
  - `export default`로 노출 가능하게(기존 이름 있는 export도 유지)
- `enrollment/EnrollButton.tsx`
  - `useAuth` 제거. props에 `loggedIn: boolean` 추가. 내부 key 래퍼(`EnrollButtonInner`) 제거 → 한 컴포넌트로
  - 비모집 회차는 비활성(기존 판정 순서 유지), 모집 중이고 `!loggedIn`이면 "로그인 후 신청"(from 보존)
- `enrollment/MyEnrollmentsPage.tsx`, `RosterPage.tsx`: `useAuth`와 employeeId key 래퍼 제거. RosterPage의 `key={sessionId}`(회차 바뀌면 초기화)는 유지
- `App.tsx`(나중에 shell로 갈 파일): 조립 담당
  - `/courses/:id` → `<CourseDetailPage renderSessionAction={(s, ctx) => <EnrollButton key={userKey} sessionId={s.id} sessionStatus={s.status} loggedIn={!!user} onEnrolled={ctx.onChanged} />} />`
  - `/my/enrollments`, `/admin/sessions/:sessionId/roster`의 화면을 `key={userKey}`로 감싼다 (`userKey = user?.employeeId ?? 'anonymous'`)
- 테스트
  - `EnrollButton.test`: AuthProvider 대신 `loggedIn` prop. 계정 전환 테스트는 App 테스트로
  - `MyEnrollmentsPage.test`, `RosterPage.test`: 계정 전환 테스트를 App 테스트로 옮기고 나머지는 그대로
  - `CourseDetailPage.test`: 슬롯이 있으면 신청 열·버튼, 없으면 신청 열 없음, 종료 과정은 슬롯이 있어도 없음, `onChanged`가 reload
  - `App.test`: storage 이벤트로 계정 전환 시 내 신청 내역이 다시 조회되고 이전 목록이 사라짐, 상세의 신청 결과 문구가 사라짐(UI-05 W-1 테스트를 App 수준으로)

**완료 확인:** course-mfe 테스트·빌드. 테스트 수가 줄면 옮긴 위치를 보고.

---

## 작업 3. 세 앱으로 나누기 (shell host, 두 remote)
**메인 세션 준비:** `npm install -D @module-federation/vite@<작업 1과 같은 버전> -w apps/shell -w apps/enrollment-mfe`는 앱 package.json이 생긴 뒤 implementer가 아닌 메인 세션이 실행(새 패키지 설치는 메인 세션 승인 범위). implementer는 package.json을 만들고 멈춰 보고한다.

**옮기기 (`git mv`)**
- shell(`apps/shell/src/`): `auth/`(AuthContext·RequireAuth·LoginPage+테스트), `layout/AppHeader`(+테스트), `main.tsx`, `App.tsx`, `App.test.tsx`, `test/`(setup·renderWithProviders). course-mfe에 필요한 `test/setup.ts`는 복사본을 남긴다
- enrollment-mfe(`apps/enrollment-mfe/src/`): `components/EnrollButton`(+테스트), `pages/MyEnrollmentsPage`·`RosterPage`(+테스트), `hooks/useMyEnrollments`·`useRoster`, `labels.ts`

**변경 파일**
- shell
  - `package.json`(`@eduhub/shell`, course-mfe와 같은 의존성 버전, 스크립트 dev/build/test/preview)
  - `vite.config.ts`: 3000 strictPort, `/api` 프록시(server·preview), `federation({ name: 'shell', remotes: { courseMfe: { type: 'module', name: 'courseMfe', entry: 'http://localhost:3001/remoteEntry.js' }, enrollmentMfe: {… 3002} }, shared, dts: false })`, 테스트 설정
  - `index.html`, `tsconfig*.json`(course-mfe를 따라)
  - `src/remotes.d.ts`: `courseMfe/CourseListPage`, `courseMfe/CourseDetailPage`(슬롯 prop 타입), `courseMfe/AdminRoutes`, `enrollmentMfe/EnrollButton`(props 타입), `enrollmentMfe/MyEnrollmentsPage`, `enrollmentMfe/RosterPage`
  - `App.tsx`: 화면 import를 `React.lazy(() => import('courseMfe/…'))`로. 이름 있는 export는 `.then((m) => ({ default: m.X }))`. 라우트마다 `RemoteBoundary`(오류 경계) + `Suspense`. 실패 문구 "화면을 불러오지 못했습니다. 잠시 후 다시 시도하세요."
  - 상세의 신청 열 슬롯 안 `EnrollButton`도 자체 `RemoteBoundary`로 감싼다(enrollment-mfe가 꺼져도 상세는 보이게, M4)
  - `App.test.tsx`: remote 모듈을 `vi.mock('courseMfe/…')`로 대체(가짜 컴포넌트). 보호 라우트·계정 전환 key·오류 경계(remote import 실패 시 문구) 테스트
- course-mfe(remote)
  - `vite.config.ts`: 3001 유지, `federation({ name: 'courseMfe', filename: 'remoteEntry.js', exposes: { './CourseListPage', './CourseDetailPage', './AdminRoutes' }, shared, dts: false })`
  - `main.tsx`: 단독 실행용(BrowserRouter + 목록·상세·관리자 라우트, 슬롯 없음). ThemeProvider 없음
  - 남은 `App.tsx` 없음(shell로 감). `AdminRoutes` 주석: "shell에서 RequireAuth admin으로 감싼다"
- enrollment-mfe(remote)
  - `package.json`(`@eduhub/enrollment-mfe`, 같은 버전), `index.html`, `tsconfig*`, `src/test/setup.ts`
  - `vite.config.ts`: 3002 strictPort, `/api` 프록시, `federation({ name: 'enrollmentMfe', filename: 'remoteEntry.js', exposes: { './EnrollButton', './MyEnrollmentsPage', './RosterPage' }, shared, dts: false })`
  - `main.tsx`: 단독 실행용(BrowserRouter + 내 신청 내역·명단). 로그인 화면 없음
  - 노출 모듈은 `export default`
- 루트 `frontend/package.json`: 필요하면 `dev:all` 같은 스크립트는 넣지 않는다(각자 실행). `npm test`는 workspaces 전체

**테스트:** 세 앱 + api-client 테스트 통과, 세 앱 빌드 통과. 테스트 총수 = 작업 2 끝 기준과 같거나 많음.
**완료 확인:** 세 앱을 `npm run dev`로 띄워 shell(3000)에서 목록이 뜨는지 메인 세션이 확인(작업 4 전에 기본 동작 확인).

---

## 작업 4. PR A 마무리 (메인 세션)
- `.claude/launch.json`에 `shell`(3000), `enrollment-mfe`(3002) 추가
- 브라우저 확인(백엔드 + 세 개발 서버, http://localhost:3000)
  - UI-05 확인 표 15단계(정정본) 전체 → 결과 표
  - M1~M5(설계명세): remoteEntry 로드, 테마 한 벌, course-mfe 끄기, enrollment-mfe 끄기, 탭 간 계정 전환
  - 빌드·미리보기 모드(`npm run build` + `preview`)로 M1·M2와 목록·로그인 한 번 더
- 문서: README(세 앱 실행 순서·포트), CLAUDE.md(현재 단계, 프론트 경계 규칙 4가지 + D-70), requirements는 작업 전 기록 완료
- critical-reviewer(설계명세 + PR A diff + 작업별 검토) → 개발자 보고 → 커밋·PR은 개발자 확인 후
- 이후 데모 데이터가 생기면 PR에 적는다

---

# PR B — Step 4 (한 주소 배포)

## 작업 5. 프론트 deploy 빌드 모드
**변경 파일**
- 세 앱 `package.json`: `"build:deploy": "tsc -b && vite build --mode deploy"`
- course-mfe·enrollment-mfe `vite.config.ts`: `base: mode === 'deploy' ? '/mfe/course/' : '/'`(enrollment는 `/mfe/enrollment/`)
- shell `vite.config.ts`: deploy 모드에서 remote entry를 `/mfe/course/remoteEntry.js`, `/mfe/enrollment/remoteEntry.js`로
- 개발 서버·`build`·`preview` 동작은 그대로

**완료 확인:** 세 앱 `build:deploy` 성공, `dist`의 `remoteEntry.js`·`index.html`에서 경로가 `/mfe/...`인지 확인. 기존 테스트 통과.

## 작업 6. 백엔드가 화면 폴더를 서비스 (D-72)
**변경 파일** (`backend/`)
- `application.yml`: `eduhub.web-root: ${EDUHUB_WEB_ROOT:../run/web}` + 주석
- 신규 `common/web/FrontendResourceConfig.java`(`@ConditionalOnExpression("!'${eduhub.web-root:}'.isBlank()")`): 설계명세의 경로·캐시 규칙. `Path.toAbsolutePath().normalize().toUri()`로 file: 주소, 끝 `/` 보장
- 신규 `common/web/SpaForwardController.java`: `/`, `/login`, `/courses/**`, `/my/**`, `/admin/**` → `forward:/index.html`
- `auth/SecurityConfig.java`: `/api/`로 시작하지 않는 요청 `permitAll`을 `anyRequest()` 앞에. `/api` 규칙·공개 경로 토큰 무시는 그대로
- `common/package-info.java`에 web 하위 패키지 설명 한 줄
- `build.gradle.kts`: `tasks.processResources { exclude("static/**", "public/**") }`
- `src/test/resources/application-test.yml`: 필요하면 `eduhub.web-root`를 테스트용으로(기본 비움)
- 저장소 루트 `.gitignore`: `run/`

**테스트**
- web-root가 비면 두 빈이 없음(화면 경로 404, API 정상)
- 임시 폴더(`@TempDir`)에 `shell/index.html`, `shell/assets/a.js`, `mfe/course/remoteEntry.js`를 만들고: `/` → index.html 내용, `/courses/1`·`/admin/courses` forward, `remoteEntry.js` `Cache-Control: no-cache`, `assets` `max-age=31536000`·`immutable`·`public`
- 보안: 화면 경로는 토큰 없이 200, `/api/v1/me/enrollments`는 여전히 401, `/api/v1/admin/**`는 사원 403. 경로 우회(`/api/../x`, `//api/v1/...`, 대소문자) 시 보호 API가 열리지 않음
- 기존 테스트 전체 통과, `./gradlew check`(Spotless) 통과

## 작업 7. 배포·롤백 스크립트
**변경 파일**
- 신규 `scripts/deploy-frontend.ps1`(Windows PowerShell 5.1+, 교재 Step 4-5 기준): `-App shell|course-mfe|enrollment-mfe`, `-Source`, `-WebRoot`(기본 `..\run\web`), `-Rollback`. `.new` 복사 → 이름 바꿔 교체(재시도), `.prev` 보관, 롤백 시 `.broken`
- 신규 `scripts/deploy-frontend.sh`(같은 동작, LF)
- `.gitattributes`: `.ps1`의 줄바꿈 규칙 확인(PowerShell 5.1은 UTF-8 BOM이 없으면 한글 주석이 깨질 수 있다 → 스크립트는 ASCII 문자열만 출력하거나 BOM 정책을 정해 보고)

**완료 확인:** 메인 세션이 실제로 실행: 빌드 → 세 앱 배포 → `.prev` 생성 → 롤백 → `.broken` 생성.

## 작업 8. PR B 마무리 (메인 세션)
- 개발 서버를 모두 끄고 백엔드(8080)만으로 N1~N8(설계명세) 실행, 결과 표
- 문서: README(빌드·배포·롤백 절차, `EDUHUB_WEB_ROOT`), CLAUDE.md(배포 구성 한 줄)
- critical-reviewer(설계명세 + PR B diff + 작업별 검토, **보안 설정 중점**) → 개발자 보고 → 커밋·PR은 개발자 확인 후

---

## 작업 순서
```
PR A: 1 → 2 → 3 → 4   (main에서)
PR B: 5 → 6 → 7 → 8   (PR A 머지 후 main에서. 5·6·7은 파일이 겹치지 않지만 순서대로 한다)
```

## 위험 영역 (critical-reviewer 중점)
1. **한 벌 보장:** React·react-router·MUI·emotion·api-client가 세 앱에서 singleton이고 같은 범위인지. 401 처리(`http` 인터셉터)가 한 벌인지
2. **D-66·D-67 회귀:** 토큰 처리 위치 이동, 사용자 전달(key·props) 방식 변경 후에도 만료·탭 동기화가 같은지
3. **경계:** remote → shell import 없음, remote끼리 import 없음, remote에 Provider 없음, 생성 코드 무수정
4. **오류 경계:** remote가 꺼져도 shell·다른 remote가 살아 있는지
5. **(PR B) 보안:** `/api` 밖 permitAll이 API 보호를 약하게 하지 않는지, 경로 정규화 우회, 화면 폴더 밖 파일 노출(경로 탐색)
6. **(PR B) 배포 원자성:** 교체 중 반쪽 상태, 롤백 경로
