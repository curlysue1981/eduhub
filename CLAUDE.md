# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 프로젝트
EduHub: 사내 교육과정 조회/수강 신청 시스템. 정원이 차면 대기자로 등록되고, 취소 시 대기자가 자동 승급된다.

**요구사항의 기준 문서는 [docs/requirements.md](docs/requirements.md)이다.** FR(기능), NFR(비기능), 결정 사항(D-01~)이 있다. 업무 규칙(취소 기한, 대기 상한, 승급 조건, 수료 대상 등)은 코드보다 이 문서의 D-xx가 우선한다. 규칙이 모호하면 추측하지 말고 묻고, 답을 받으면 결정 사항에 D-xx로 추가한다.

현재 단계: backend에 헬스 체크, 과정·회차 조회·관리 API(Flyway V1), 수강 신청 API(FR-04, Flyway V2), 인증(NFR-03: 개발용 로그인·JWT, Flyway V3), 내 신청 내역 API(FR-07, Flyway V4), 회차 명단·수료 처리 API(FR-08)가 있다. 프론트엔드(React + Module Federation)는 세 앱으로 나뉜다(D-68): `apps/shell`(3000, host: 상단 바·로그인·라우팅·권한), `apps/course-mfe`(3001, remote: 목록·상세·관리자 과정 화면), `apps/enrollment-mfe`(3002, remote: 신청 버튼·내 신청 내역·회차 명단). 공통 API·토큰 처리는 `packages/api-client`(생성 코드는 `src/generated`, 손코드 `auth.ts`·`errors.ts`·`index.ts`, D-69). 한 주소 배포(Step 4)는 아직 없다. 화면 작업 기록은 [docs/plans/UI-05-login-and-screens.md](docs/plans/UI-05-login-and-screens.md), [docs/plans/UI-06-mfe-split.md](docs/plans/UI-06-mfe-split.md).

## 명령 (backend/ 폴더에서 실행)
JDK 21이 필요하다. `JAVA_HOME`이 JDK 8을 가리키면 Spring Boot 3 Gradle 플러그인이 동작하지 않는다.

```bash
./gradlew test                                        # 테스트 (루트 .env의 SQL Server 필요, D-24)
./gradlew test --tests "com.example.eduhub.common.api.HealthControllerTest"   # 테스트 클래스 하나
./gradlew check                                       # 테스트 + Spotless 포맷 검사
./gradlew spotlessApply                               # 포맷 자동 수정 (google-java-format, build 스크립트는 ktlint)
./gradlew bootRun                                     # dev 프로필 실행, 저장소 루트 .env의 DB 접속 정보 필요
```

- 코드를 고친 뒤에는 `./gradlew spotlessApply`로 포맷을 맞춘다. `./gradlew test`만으로는 포맷 검사가 돌지 않는다.
- **저장소 경로에 한글을 쓰지 않는다** (현재 `D:\90_edu\eduhub`). 한글 경로에서는 Windows + JDK 21에서 테스트가 `ClassNotFoundException`으로 실패한다. Gradle이 테스트 JVM 클래스패스 인자 파일을 UTF-8로 쓰는데 `java` 실행기는 MS949로 읽기 때문이다. 경로를 바꿀 수 없으면 `-Dorg.gradle.jvmargs=-Dfile.encoding=MS949`로 우회하되, 저장소의 `gradle.properties`에는 넣지 않는다(CI 러너가 Linux라서).
- 줄바꿈은 LF로 통일한다(`.gitattributes`, Spotless `lineEndings = UNIX`). `.bat` 파일만 CRLF다.
- **PowerShell 스크립트(`scripts/*.ps1`)와 워크플로의 `shell: powershell` `run:` 블록은 주석까지 ASCII(영어)만 쓴다.** Windows PowerShell 5.1이 BOM 없는 파일을 CP949로 읽어 한글 주석이 다음 줄 코드를 삼킨다(재현함).

## 아키텍처 (backend)
Spring Boot 3.5 / Java 21 / Spring Data JPA / Flyway / springdoc / SQL Server. 패키지 루트는 `com.example.eduhub`.

- **도메인 패키지:** `course`(과정과 회차), `enrollment`(신청, 대기, 취소, 승급, 수료), `facade`(상위 서비스, D-33), `auth`(계정·로그인·보안 설정, 도메인 패키지는 참조 금지), `common`(도메인과 무관한 공통 코드). `common.security`에 `CurrentUser`와 401·403 ProblemDetail이 있다.
  - 회차(Session)는 `course`에 둔다(D-19). 정원과 회차 행 락도 여기에 있다.
  - 도메인 간 의존 방향은 `enrollment → course`만 허용한다. `course`는 `enrollment`를 참조하지 않는다(D-21). 상위 서비스 `facade`는 `course`, `enrollment`를 참조할 수 있고, 도메인 패키지는 `facade`를 참조하지 않는다(D-33).
  - 과정 쪽 변경이 신청에 영향을 주는 작업은 상위 서비스가 한 트랜잭션에서 두 도메인을 차례로 호출해 처리한다. 대상은 과정 종료 시 회차 종료(D-10), 정원 증가 시 자동 승급(D-11), 정원 축소 검사(D-12)다. 도메인 이벤트는 쓰지 않는다.
  - 각 패키지의 `package-info.java`에 이 규칙이 적혀 있다.
- **동시성(NFR-01):** 신청, 취소, 승급, 정원 변경은 회차 행에 비관적 락을 걸고 정원·대기 상한을 확인한다. 중복 신청 금지는 상태가 확정·대기인 행에만 거는 필터링된 유니크 인덱스로 막는다. 취소 후 재신청을 허용하기 때문이다(D-03). 대기 순번은 저장하지 않고 신청 순서로 계산한다(D-04).
- **스키마:** Flyway 마이그레이션(`src/main/resources/db/migration`, SQL Server 문법)으로만 바꾼다. `ddl-auto: validate`다. 한글 컬럼은 `NVARCHAR`로 만든다.
- **설정 프로필:**
  - `application.yml`: 공통 설정. 기본 프로필은 dev이고, `open-in-view: false`, ProblemDetail 오류 형식을 쓴다.
  - `application-dev.yml`: 원격 SQL Server 접속. `EDUHUB_DB_*` 환경 변수나 `../.env`에서 값을 읽는다.
  - `application-staging.yml`, `application-prod.yml`: 접속 정보·비밀은 환경 변수로만 받고 기본값이 없다. `.env`를 읽지 않고, Swagger UI를 끄고, 로그는 INFO다(D-74). `application-prod.yml`은 `.claude/settings.json`의 deny 대상이라 Claude가 읽거나 쓰지 못한다.
  - `src/test/resources/application-test.yml`: dev와 같은 SQL Server(`EDUHUB_DB_*`)에 Flyway 마이그레이션을 적용해 테스트한다(D-24). Docker·Testcontainers·H2는 쓰지 않는다.
- **API:** 경로는 `/api/...`다. 모든 API에 OpenAPI 문서를 둔다(Swagger UI `/swagger-ui.html`, 스펙 `/v3/api-docs`). 나중에 프론트 클라이언트를 이 스펙에서 생성할 예정이다(NFR-04).

## 아키텍처 (frontend)
npm workspaces(`frontend/apps/*`, `frontend/packages/*`). 명령은 `frontend/`에서 `npm run <스크립트> -w apps/<앱>`, 테스트는 앱 폴더에서 `npx vitest run --no-file-parallelism`(watch 금지).

- **경계 규칙:**
  1. remote(course-mfe, enrollment-mfe)는 shell 파일을 import하지 않고, remote끼리도 import하지 않는다. 화면 간 연결은 shell이 조립한다(예: 상세의 `renderSessionAction` 슬롯에 shell이 `EnrollButton`을 넣는다).
  2. remote는 `ThemeProvider`·`AuthProvider`·`BrowserRouter`를 만들지 않는다(단독 실행용 `main.tsx`만 예외).
  3. remote는 로그인 상태를 직접 읽지 않는다(D-70). shell이 `loggedIn` 같은 props와 `key={user?.employeeId ?? 'anonymous'}`로 넘겨 계정이 바뀌면 화면을 새로 마운트한다.
  4. API 호출은 `@eduhub/api-client`의 인스턴스로만 한다. 화면 코드에 `axios.create`·`fetch`·`localhost:8080`을 쓰지 않는다. `src/generated`는 손으로 고치지 않는다.
- **federation:** 세 앱의 `shared`는 같은 내용이어야 한다(react·react-dom·react-router-dom·@mui/material·@emotion/react·@eduhub/api-client singleton). Vitest에서는 federation 플러그인을 빼고, shell 테스트는 remote 모듈을 `vi.mock('courseMfe/…')`로 대체한다. shell은 라우트마다 `RemoteBoundary`(오류 경계 + Suspense)로 remote 실패를 그 자리에만 보여 준다.
- **경로:** 화면 경로는 UI-05와 같다(D-71). 새 remote 화면을 노출하면 그 앱 `vite.config.ts`의 `exposes`와 shell `src/remotes.d.ts`를 같이 고친다.

## 기타 결정 (docs/requirements.md 참고)
- **인증:** 사번 + 비밀번호 로그인, JWT(Bearer, HS256, 60분)로 인증한다. 키는 `EDUHUB_JWT_SECRET`(`.env`, Base64, 디코드 결과 32바이트 이상)이고, dev 프로필에 개발용 계정 3개를 넣는다(D-16, D-44~D-50).
- **CI:** GitHub Actions `.github/workflows/ci.yml`(D-17, D-73). CI만 SQL Server 서비스 컨테이너를 쓴다(D-24 예외). 서비스 계층 커버리지 70%는 `./gradlew jacocoTestCoverageVerification`으로 검사한다.
- **배포:** 로컬 실행(D-18).
- **과정 제목 검색:** 부분 일치(D-20). SQL Server라서 `LIKE '%x%'`를 쓴다.

## 팀 규칙
- 요구사항은 docs/requirements.md를 기준으로 한다 (결정 사항 D-xx 포함)
- 백엔드 빌드·테스트: cd backend && ./gradlew test
- 계층 규칙: Controller → Service → Repository. Controller에서 Repository 직접 호출 금지
- 엔티티를 API 응답으로 그대로 반환하지 않는다 (DTO 사용)
- 비밀 정보는 코드와 설정 파일에 쓰지 않는다. 환경 변수와 .env(커밋 금지)만 사용


## 개발 진행 절차 (기능 단위)
1. 시작: /fr-start <요구사항ID> → 설계명세(docs/design/) → 개발자 승인 → 구현계획(docs/plans/) → 개발자 승인
2. 구현: 계획의 작업마다 implementer에게 맡기고, 끝나면 reviewer로 검토한다
   - 심각·경고는 implementer에게 수정시킨다. 수정·재검토는 최대 2회, 넘으면 개발자에게 보고한다
3. 최종 검토: 모든 작업이 끝나면 critical-reviewer에게 설계명세 + 전체 diff + 1차 검토 결과를 넘긴다
4. 서브에이전트를 호출할 때 model은 지정하지 않는다 (정의 파일의 model을 따른다)
5. 3개 이상 파일·여러 계층에 걸친 작업이나 diff 1,000줄 이상은 개발자에게 알리고 지시를 받는다
6. 수량 변경(정원, 대기 순번)에는 반드시 락, 중복 방지는 DB 유일 제약으로 보장한다