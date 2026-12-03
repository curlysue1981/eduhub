# Eduhub

사내 교육과정 조회/수강 신청 시스템

- 요구사항과 결정 사항: [docs/requirements.md](docs/requirements.md)

## 백엔드 (backend/)

Java 21, Spring Boot 3, Gradle(Kotlin DSL). 데이터베이스는 SQL Server.

### 준비
1. JDK 21을 설치하고 `JAVA_HOME`을 JDK 21로 지정한다.
2. 저장소 루트에서 `.env.example`을 `.env`로 복사하고 SQL Server 접속 정보를 채운다. `.env`는 커밋하지 않는다.
3. `.env`에 `EDUHUB_JWT_SECRET`(32바이트 이상)을 넣는다. 없거나 짧으면 서버와 테스트가 뜨지 않는다. PowerShell에서 만드는 한 줄:
   ```powershell
   $b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
   ```
   (`Get-Random`은 암호용 난수가 아니므로 쓰지 않는다.)
4. OpenAPI 클라이언트 생성(`npm run generate:api`)도 JDK 21이 필요하다. 기본 Java가 JDK 8이면 그 창에서 `JAVA_HOME`과 `PATH`를 JDK 21로 바꾼 뒤 실행한다.

### 명령 (backend 폴더에서 실행)
| 명령 | 하는 일 |
|---|---|
| `./gradlew test` | 테스트 실행. `.env`의 SQL Server에 접속한다 |
| `./gradlew check` | 테스트 + 포맷 검사(Spotless) |
| `./gradlew spotlessApply` | 코드 포맷 자동 수정 |
| `./gradlew bootRun` | dev 프로필로 서버 실행. `.env`의 DB 접속 정보가 필요하다 |

서버를 띄운 뒤 확인할 주소:
- 헬스 체크: http://localhost:8080/api/health
- API 문서(Swagger UI): http://localhost:8080/swagger-ui.html

### 로그인 (개발용 계정)
dev 프로필에서 사원 테이블이 비어 있으면 서버 시작 때 아래 계정이 만들어진다. dev 프로필 전용이다.

| 사번 | 이름 | 역할 | 비밀번호 |
|---|---|---|---|
| E1001 | 김사원 | EMPLOYEE | dev-password |
| E1002 | 이사원 | EMPLOYEE | dev-password |
| A0001 | 박관리 | ADMIN | dev-password |

로그인해서 받은 `accessToken`을 `Authorization: Bearer ...` 헤더에 넣어 부른다.

```bash
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"employeeNo":"E1001","password":"dev-password"}'

curl http://localhost:8080/api/v1/me -H "Authorization: Bearer <accessToken>"

# 내 신청 내역 (FR-07). status는 선택: CONFIRMED, WAITING, CANCELLED, COMPLETED
curl "http://localhost:8080/api/v1/me/enrollments?status=CONFIRMED" -H "Authorization: Bearer <accessToken>"

# 회차 명단과 수료 처리 (FR-08, 관리자 A0001 토큰 필요)
curl http://localhost:8080/api/v1/admin/sessions/{sessionId}/roster -H "Authorization: Bearer <adminToken>"
curl -X POST http://localhost:8080/api/v1/admin/sessions/{sessionId}/completions \
  -H "Authorization: Bearer <adminToken>" -H "Content-Type: application/json" \
  -d '{"employeeIds":[1,2]}'
# 수료 취소: 같은 본문으로 .../completions/cancel
```

```powershell
$r = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/auth/login `
  -ContentType "application/json" `
  -Body '{"employeeNo":"E1001","password":"dev-password"}'
Invoke-RestMethod -Uri http://localhost:8080/api/v1/me `
  -Headers @{ Authorization = "Bearer $($r.accessToken)" }
Invoke-RestMethod -Uri http://localhost:8080/api/v1/me/enrollments `
  -Headers @{ Authorization = "Bearer $($r.accessToken)" }
```

dev 로그는 SQL 바인딩 값을 찍으므로 계정 생성 시 비밀번호 해시가 로그에 남는다.

### 패키지 구조 (`com.example.eduhub`)
| 패키지 | 역할 |
|---|---|
| `course` | 과정과 회차. enrollment를 참조하지 않는다 |
| `enrollment` | 신청, 대기, 취소, 승급, 수료. course를 참조한다 |
| `auth` | 계정, 로그인, JWT, 보안 설정. 도메인 패키지는 auth를 참조하지 않는다 |
| `common` | 도메인과 무관한 공통 코드 (헬스 체크, OpenAPI 설정, `common.security`의 현재 사용자·401·403 응답) |

### 설정 프로필
| 파일 | 용도 |
|---|---|
| `application.yml` | 모든 프로필 공통 설정. 기본 프로필은 dev |
| `application-dev.yml` | 개발용 SQL Server 접속. 접속 정보는 환경 변수(`.env`)로 받는다 |
| `application-test.yml` (src/test) | 테스트용 설정. dev와 같은 SQL Server에 Flyway 마이그레이션을 적용한다 |

## 프론트엔드 (frontend/)

React + MUI + Vite + Module Federation(`@module-federation/vite`). 세 앱으로 나뉜다(D-68).

| 앱 | 포트 | 역할 |
|---|---|---|
| `apps/shell` | 3000 | host. 상단 바·로그인·라우팅·권한 확인. remote 화면을 불러와 조립하고 로그인 정보는 key·props로 넘긴다(D-70) |
| `apps/course-mfe` | 3001 | remote. 과정 목록·상세(신청 칸은 슬롯)·관리자 과정 화면 |
| `apps/enrollment-mfe` | 3002 | remote. 신청 버튼·내 신청 내역·회차 명단 |
| `packages/api-client` | - | 생성된 API 클라이언트(`src/generated`) + 토큰·401 처리(`auth.ts`)·오류(`errors.ts`) |

### 실행
1. 백엔드를 먼저 띄운다(`backend`에서 `./gradlew bootRun`).
2. `frontend`에서 `npm install` 후 세 개발 서버를 각각 띄운다(터미널 3개, remote 먼저).
   - `npm run dev -w apps/course-mfe` (3001)
   - `npm run dev -w apps/enrollment-mfe` (3002)
   - `npm run dev -w apps/shell` (3000) → http://localhost:3000 으로 접속
   - 개발 서버가 `/api` 요청을 8080으로 넘긴다(`vite preview`도 같다). 빌드본 확인은 세 앱을 `npm run build -w apps/<앱>` 후 `npm run preview -w apps/<앱>`.
   - remote 하나가 꺼져 있으면 그 화면 자리에만 "화면을 불러오지 못했습니다"가 뜬다. remote를 다시 띄운 뒤 새로고침한다.
3. 상단 "로그인"에서 위 개발용 계정으로 로그인한다. 관리 화면(`/admin/courses`)은 A0001만 쓸 수 있다.

| 화면 | 경로 | 권한 |
|---|---|---|
| 과정 목록·상세(회차별 신청 버튼) | `/`, `/courses/:id` | 누구나(신청은 로그인 필요) |
| 내 신청 내역(상태 필터, 신청 취소) | `/my/enrollments` | 로그인 |
| 과정 관리(등록·수정·회차, 회차 행 "명단") | `/admin/courses` | 관리자 |
| 회차 명단(수료 처리·수료 취소) | `/admin/sessions/:id/roster` | 관리자 |

| 명령 (frontend 폴더) | 하는 일 |
|---|---|
| `npm test` | 화면 테스트(Vitest) |
| `npx vitest run --no-file-parallelism` (각 앱 폴더에서) | 느린 PC에서 테스트가 타임아웃으로 가끔 실패할 때 |
| `npm run build -w apps/<앱>` | 타입 검사 + 빌드 (`shell`, `course-mfe`, `enrollment-mfe`) |
| `npm run generate:api` | 백엔드 OpenAPI에서 API 클라이언트 재생성(백엔드 실행 중, JDK 21 필요) |

- 로그인 토큰은 브라우저 `localStorage`(`eduhub.accessToken`, `eduhub.user`)에 저장한다(D-63). 개발용 로그인·로컬 실행 전제다.
- 화면의 권한 확인은 편의다. 실제 차단은 백엔드 401·403이다.

