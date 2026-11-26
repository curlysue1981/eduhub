# NFR-03 인증 기반 (개발용 로그인과 JWT) — 설계명세

## Context
NFR-03은 "로그인한 사용자만 신청 가능, 본인 신청만 취소 가능, 비밀 정보는 저장소에 두지 않음"이다. 관련 결정은 다음과 같다.
- D-16: 자체 로그인. 개발·테스트용 가짜 사용자(임직원, 관리자)를 둔다
- D-27: 관리자 API는 `/api/v1/admin/...`. D-16 구현 때 이 경로 전체에 관리자 권한을 요구한다
- D-32: 인증 전에는 신청자를 `X-Employee-Id` 헤더로 받는다. D-16 구현 때 **Controller만** 로그인 사용자로 바꾼다. 사원 ID 컬럼에는 FK를 두지 않는다
- D-36, D-41: 본인 신청이 아니면 404 (이미 서비스가 처리함)

**왜 지금:** FR-07(내 신청 내역)은 "로그인한 본인", FR-08(명단·수료)은 "관리자만"이 전제다. 그래서 FR-07보다 먼저 한다. 5회차 교재 Step 9-1에 해당한다.

**출발점:** main(FR-06까지 머지). 백엔드에 인증 코드와 사원 테이블이 없다. 신청 API 3개가 `X-Employee-Id` 헤더를 받는다.

**범위**
- 사원(계정) 테이블과 엔티티
- 로그인 API(JWT 발급), 현재 사용자 API
- Spring Security 설정: 경로별 공개·로그인·관리자 권한, 401·403 응답 형식
- 신청 API 3개의 `X-Employee-Id`를 토큰의 사용자로 교체
- dev 프로필 개발용 계정 3개와 데모용 신청 데이터
- OpenAPI에 Bearer 인증 표시, 프론트 API 클라이언트 재생성

**범위 밖**
- 회원가입, 비밀번호 변경, 리프레시 토큰, 로그아웃 API(토큰을 버리는 것은 화면에서)
- FR-07·08 API (다음 설계)
- 프론트 로그인 화면 (5회차 Step 13~14, 별도 설계)

**상태:** 개발자 승인 2026-11-26. 구현계획은 [docs/plans/NFR-03-auth.md](../plans/NFR-03-auth.md).

## 결정 사항 (docs/requirements.md D-44~D-52)
D-51·D-52는 최종 검토(critical-reviewer) 후 추가했다. 아래 "최종 검토 반영" 절 참고.

| ID | 결정 | 근거 |
|---|---|---|
| D-44 | 인증은 JWT(Bearer) 방식이고 서버는 세션을 저장하지 않는다. 서명은 HS256 공유 비밀키, 만료 60분. 검증은 Spring Security 리소스 서버(`oauth2ResourceServer().jwt()`)를 쓰고 토큰을 직접 파싱하는 필터를 만들지 않는다 | 6회차에 앱 3개가 같은 API를 부른다. 서명·만료 검사 누락 방지 |
| D-45 | 로그인은 사번 + 비밀번호(BCrypt 해시)다. 사번이 없든 비밀번호가 틀리든 같은 401 `LOGIN_FAILED`로 응답한다 | 어느 쪽이 틀렸는지 드러내지 않는다 |
| D-46 | JWT 비밀키는 환경 변수·`.env`의 `EDUHUB_JWT_SECRET`(32바이트 이상)으로만 넣는다. dev·test 모두 같다. 값이 없거나 짧으면 애플리케이션이 뜨지 않는다 | NFR-03, 팀 규칙(설정 파일에 비밀 금지), D-24와 같은 방식 |
| D-47 | 인증 API 경로는 `/api/v1/auth/login`, `/api/v1/me`다 | 기존 `/api/v1` 규칙 |
| D-48 | 접근 규칙: 로그인, 과정 조회(`GET /api/v1/courses/**`), 헬스 체크, API 문서는 누구나. `/api/v1/admin/**`는 ADMIN. 그 밖은 로그인 필요 | D-27, FR-01·02는 둘러보기 |
| D-49 | 사원 테이블(`employee`)을 만들지만 `enrollment.employee_id`에 FK는 아직 걸지 않는다. 토큰의 `sub`는 `employee.id`이고 이것이 신청의 사원 ID다 | dev DB에 계정 없이 쌓인 신청 행이 있어 FK 추가가 실패한다. D-32 유지 |
| D-50 | dev 프로필은 사원 테이블이 비어 있을 때만 계정 3개(사원 E1001·E1002, 관리자 A0001, 공통 비밀번호 `dev-password`)를 넣는다. 종료된 회차 하나("자바 기초")에 두 사원의 확정 신청(FR-08 수료 확인용)은 E1001·E1002가 있고 두 사원의 신청이 하나도 없을 때만 넣는다. 기존 과정 12개 개발 데이터는 그대로 둔다 | 개발자 결정(2026-11-26) |
| D-51 | 프로필 없이 실행하면 빈 DB에 개발용 계정이 생기는 것을 받아들인다. 개발용이 아닌 DB에는 dev가 아닌 프로필을 지정한다 | 개발자 결정(최종 검토 W4) |
| D-52 | 공개 API는 Authorization 헤더를 무시한다. 만료·위조 토큰이 붙어도 401로 막지 않는다 | 개발자 결정(최종 검토 W1) |

`dev-password`는 dev 프로필 전용 가짜 계정의 비밀번호다. 비밀 정보가 아니고 데모 문서에 적는다. 저장소에는 BCrypt 해시가 아니라 코드에서 해시해 넣는다.

## 패키지와 의존 방향
새 패키지 `auth`와 `common.security`를 둔다.

| 패키지 | 내용 | 참조할 수 있는 것 |
|---|---|---|
| `auth` | `Employee`, `EmployeeRole`, `EmployeeRepository`, `AuthService`, `AuthController`, `TokenService`, `SecurityConfig`, `JwtConfig`, `PasswordConfig`, `AuthDevDataInitializer`, DTO | `common` |
| `common.security` | `CurrentUser`(토큰 → 현재 사용자), `ProblemAuthenticationEntryPoint`·`ProblemAccessDeniedHandler`(401·403 ProblemDetail) | Spring Security만 |
| `enrollment` | 컨트롤러가 `CurrentUser`를 쓴다 | `course`, `common` (변화 없음: `auth`는 참조하지 않는다) |
| `facade` | `DevEnrollmentDataInitializer`(dev 신청 데이터) | `course`, `enrollment`, `auth`(사번으로 사원 조회) |

- 계획 외 추가: `common/error/UnauthorizedException`(401 기반 예외).
- 도메인 패키지(`course`, `enrollment`)는 `auth`를 참조하지 않는다. 사용자는 `common.security.CurrentUser`로만 받는다.
- `auth`는 `course`, `enrollment`, `facade`를 참조하지 않는다.
- `common/package-info.java`, `facade/package-info.java`에 위 규칙을 추가하고 `auth/package-info.java`를 만든다. CLAUDE.md 아키텍처 절에도 한 줄 추가한다.

## 스키마 (Flyway V3__create_employee.sql)
```sql
CREATE TABLE employee (
    id            BIGINT IDENTITY(1,1) NOT NULL,
    employee_no   VARCHAR(20)   NOT NULL,      -- 사번 (로그인 ID)
    name          NVARCHAR(50)  NOT NULL,
    password_hash VARCHAR(100)  NOT NULL,      -- BCrypt
    role          VARCHAR(20)   NOT NULL,      -- EMPLOYEE / ADMIN
    created_at    DATETIME2(6)  NOT NULL,
    CONSTRAINT pk_employee PRIMARY KEY (id),
    CONSTRAINT ck_employee_role CHECK (role IN ('EMPLOYEE','ADMIN'))
);
CREATE UNIQUE INDEX ux_employee_employee_no ON employee (employee_no);
```
- `enrollment`는 바꾸지 않는다(D-49).
- 엔티티 `Employee`: 생성 팩토리 `Employee.create(employeeNo, name, passwordHash, role, now)`. setter 없음.

## 설정
```yaml
# application.yml (공통)
eduhub:
  jwt:
    secret: ${EDUHUB_JWT_SECRET}   # 값은 환경 변수·.env에만 (D-46)
    ttl-minutes: 60
```
- dev·test 프로필은 이미 `../.env`를 읽는다. `.env.example`에 `EDUHUB_JWT_SECRET=` 줄과 만드는 방법 주석을 추가한다.
- `JwtConfig`가 시작할 때 비밀키 길이(32바이트 미만)를 검사해 실패시킨다.
- 의존성: `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`, 테스트에 `spring-security-test`.

## 접근 규칙 (SecurityConfig, D-48)
| 순서 | 요청 | 규칙 |
|---|---|---|
| 1 | `POST /api/v1/auth/login` | 누구나 |
| 2 | `GET /api/v1/courses`, `GET /api/v1/courses/**` | 누구나 (FR-01·02) |
| 3 | `GET /api/health`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` | 누구나 |
| 4 | `/api/v1/admin/**` (모든 메서드) | `ROLE_ADMIN` |
| 5 | 그 밖 모든 요청 | 로그인 |

- CSRF 끔(쿠키가 아니라 헤더 토큰), 세션 STATELESS, httpBasic·formLogin 끔.
- `role` 클레임을 `ROLE_` 접두사 권한으로 바꾸는 `JwtAuthenticationConverter`.
- CORS 설정은 두지 않는다. 프론트는 Vite 프록시로 같은 출처에서 부른다(현재와 같음).

## API

### 1. 로그인 (신규)
`POST /api/v1/auth/login`
- **요청:** `{ "employeeNo": "E1001", "password": "dev-password" }` (둘 다 `@NotBlank`)
- **200:** `LoginResponse`
  ```json
  { "accessToken": "eyJ...", "tokenType": "Bearer", "expiresIn": 3600,
    "user": { "employeeId": 1, "employeeNo": "E1001", "name": "김사원", "role": "EMPLOYEE" } }
  ```
- **400:** 요청 형식 오류 (기존 검증 처리와 같음)
- **401 `LOGIN_FAILED`:** 사번 없음, 비밀번호 틀림 모두 같은 응답. `detail`은 "사번 또는 비밀번호가 올바르지 않습니다."
- 사번이 없을 때도 더미 해시로 `matches`를 한 번 돌려 응답 시간 차이를 줄인다.

### 2. 현재 사용자 (신규)
`GET /api/v1/me` (로그인 필요)
- **200:** `UserResponse` `{ employeeId, employeeNo, name, role }` — 토큰의 클레임에서 만든다(DB 조회 없음).
- **401 `UNAUTHORIZED`:** 토큰 없음·위조·만료

### 3. 기존 신청 API 3개 (변경)
| API | 바뀌는 것 |
|---|---|
| `POST /api/v1/sessions/{sessionId}/enrollments` | `X-Employee-Id` 헤더 삭제 → `CurrentUser.employeeId()` |
| `GET /api/v1/enrollments/{enrollmentId}` | 같음 |
| `POST /api/v1/enrollments/{enrollmentId}/cancel` | 같음 |
- 경로, 요청·응답 본문, 서비스 시그니처는 바꾸지 않는다(D-32: Controller만 바꾼다).
- 토큰이 없으면 401이 된다(지금은 헤더가 없으면 400).

### 4. 관리자 API (변경 없음, 권한만 추가)
`/api/v1/admin/**` 전체: 토큰 없음 401, 사원 토큰 403, 관리자 토큰은 지금과 같다.

### 토큰 (JWT 클레임)
| 클레임 | 값 |
|---|---|
| `iss` | `eduhub` |
| `sub` | `employee.id` (문자열) |
| `employeeNo`, `name` | 사번, 이름 |
| `role` | `EMPLOYEE` / `ADMIN` |
| `iat`, `exp` | 발급 시각, 발급 + 60분. 시각은 기존 `Clock` 빈에서 얻는다 |

### CurrentUser (common.security)
```java
public record CurrentUser(Long employeeId, String employeeNo, String name, String role) {
  public static CurrentUser from(Jwt jwt) { ... }   // 컨트롤러는 이것으로만 사용자를 얻는다
  public boolean isAdmin() { ... }
}
```
컨트롤러는 `@AuthenticationPrincipal Jwt jwt`를 받아 `CurrentUser.from(jwt)`를 부른다. OpenAPI 문서에는 `jwt` 파라미터를 숨긴다(`@Parameter(hidden = true)`).

### 401·403 응답 형식
기존 오류처럼 ProblemDetail로 통일한다.
| 상황 | status | code | detail |
|---|---|---|---|
| 토큰 없음·위조·만료 | 401 | `UNAUTHORIZED` | 로그인이 필요합니다. |
| 권한 없음(사원이 관리자 API) | 403 | `FORBIDDEN` | 관리자만 사용할 수 있습니다. |
| 로그인 실패 | 401 | `LOGIN_FAILED` | 사번 또는 비밀번호가 올바르지 않습니다. |
- 401에는 `WWW-Authenticate: Bearer` 헤더도 붙인다(Spring 기본 동작 유지).

### OpenAPI
- `bearerAuth`(HTTP bearer, JWT) 보안 스키마를 등록하고 전체 API 기본값으로 둔다. 공개 API(로그인, 과정 조회, 헬스)는 `@SecurityRequirements()`로 비운다.
- 각 API에 401(`CodedProblemDetail`), 관리자 API에 403 응답을 문서로 적는다.
- 백엔드 머지 후 `npm run generate:api`로 `packages/api-client`를 다시 만든다. 기존 화면은 `X-Employee-Id`를 쓰지 않으므로 화면 코드는 바뀌지 않는다. 다만 관리자 화면은 이제 토큰 없이 401을 받는다 — 로그인 화면(Step 13~14)이 붙기 전까지 관리자 화면은 동작하지 않는다(아래 위험 참고).

## 개발용 데이터 (dev 프로필, D-50)
1. `CourseDevDataInitializer`(기존, `@Order(1)`): 과정 테이블이 비었을 때 과정 12개.
2. `AuthDevDataInitializer`(`@Order(2)`): 사원 테이블이 비었을 때 계정 3개.
   | 사번 | 이름 | 역할 |
   |---|---|---|
   | E1001 | 김사원 | EMPLOYEE |
   | E1002 | 이사원 | EMPLOYEE |
   | A0001 | 박관리 | ADMIN |
3. `DevEnrollmentDataInitializer`(facade, `@Order(3)`): E1001·E1002가 있고 두 사원의 신청이 하나도 없을 때만(사원 수 조건은 두지 않는다. 구현에서 설계의 "사원 수가 정확히 3"을 뺐다) "자바 기초" 과정의 **종료된 회차**에 E1001·E1002 확정 신청을 넣는다.
   - 시작일이 지난 회차라 `EnrollmentService.apply`(D-30)를 거치지 않고 `Enrollment` 엔티티를 직접 저장한다. 이 경로는 dev 데이터 전용이다.
   - 해당 회차가 없으면(과정 데이터를 다른 사람이 넣은 경우) 경고 로그만 남기고 넘어간다.
- 대기 흐름 데모는 기존 "Git 협업 워크숍"(정원 1, 모집 중) 회차로 한다.
- dev DB에 이미 계정 없이 쌓인 신청 행(예: 사원 ID 1, 2)은 계정의 id와 우연히 겹칠 수 있다. dev 데이터라 지우지 않고, 데모 전에 DB를 비우는 방법을 런북에 적는다.

## 트랜잭션·동시성
- 로그인은 읽기 전용 트랜잭션(사원 조회 + 해시 비교).
- 신청·취소의 락·제약(NFR-01)은 바꾸지 않는다. 사원 ID를 얻는 곳만 바뀐다.
- dev 초기화는 각각 `@Transactional`.

## 테스트 시나리오
테스트용 토큰은 `spring-security-test`의 `jwt()`로 만든다. 공통 도우미 `TestAuth.employee(id)`, `TestAuth.admin(id)`를 `src/test/.../support`에 둔다.

**AuthControllerTest (신규, 실제 로그인)**
1. 맞는 사번·비밀번호 → 200, `user.role`, 받은 토큰으로 `/api/v1/me` 200
2. 비밀번호 틀림 → 401 `LOGIN_FAILED`
3. 없는 사번 → 401 `LOGIN_FAILED` (2와 본문이 같음)
4. 빈 사번 → 400
5. `/api/v1/me` 토큰 없음 401, 위조 토큰 401, 만료 토큰 401 (`Clock`을 과거로 둔 `TokenService`로 발급)

**SecurityRulesTest (신규, 접근 규칙 표)**
6. 과정 목록·상세 GET: 토큰 없이 200
7. 관리자 과정 등록 `POST /api/v1/admin/courses`: 토큰 없음 401, 사원 403, 관리자 201
8. 관리자 회차 수정 `PUT /api/v1/admin/sessions/{id}`: 사원 403
9. 헬스 체크·`/v3/api-docs`: 토큰 없이 200
10. 401·403 본문이 ProblemDetail이고 `code`가 `UNAUTHORIZED`·`FORBIDDEN`

**EnrollmentControllerTest (기존 수정)**
11. 헤더 대신 `jwt()`로 바꾼다. 기존 시나리오(신청, 중복 409, 대기, 단건 조회, 취소, 남의 신청 404)는 그대로 통과해야 한다
12. 토큰 없이 신청 → 401 (기존 "헤더 없음 400" 테스트를 바꾼다)
13. 신청자는 토큰의 `sub`다: 저장된 행의 `employee_id` 확인

**기존 관리자 테스트 (CourseAdminControllerTest, SessionAdminControllerTest)**
14. 모든 요청에 `TestAuth.admin()`을 붙인다. 시나리오는 그대로

**JwtConfig**
15. 비밀키가 32바이트 미만이면 생성 시 예외 (단위 테스트)

**dev 초기화**
16. `AuthDevDataInitializer`: 비어 있을 때 3개, 있으면 건너뜀 (메서드 직접 호출, test 프로필)
17. `DevEnrollmentDataInitializer`: 종료 회차에 확정 2건, 회차가 없으면 아무것도 안 넣음

## 위험과 확인할 점
- **관리자 화면이 잠시 동작하지 않는다.** 머지 후 프론트 로그인(Step 13~14) 전까지 `/admin` 화면은 401을 받는다. 과정 목록·상세 화면은 그대로 동작한다. → 인증과 로그인 화면을 이어서 진행한다.
- **기존 테스트 대량 수정:** 관리자·신청 컨트롤러 테스트 4개 파일에 토큰을 붙인다. 시나리오·기대값은 바꾸지 않는 것을 리뷰에서 확인한다.
- **경로 규칙 누락:** 새 API를 `/api/v1/admin` 밖에 관리자용으로 만들면 "로그인만"으로 열린다. FR-08 설계에서 경로를 `/api/v1/admin/**`로 두는 것을 확인한다.
- **비밀키:** 팀원 모두 `.env`에 `EDUHUB_JWT_SECRET`를 추가해야 테스트와 실행이 된다. README·`.env.example`에 적는다.

## 최종 검토 반영 (critical-reviewer, 2026-11-26)
| 지적 | 처리 |
|---|---|
| W1 만료·위조 토큰이 붙으면 공개 API(로그인, 과정 조회)도 401 | 백엔드에서 고침(D-52). 공개 경로에서는 `BearerTokenResolver`가 토큰을 무시한다. 공개 경로 목록은 접근 규칙과 한곳에서 공유한다 |
| W2 ERROR 디스패치가 막혀 익명 요청의 서버 오류가 401로 보임 | `DispatcherType.ERROR` 허용, 처리 안 된 예외는 500 `INTERNAL_ERROR` ProblemDetail |
| W3 role → 권한 변환기를 실행하는 테스트 없음 | 실제 로그인 토큰으로 관리자 200·사원 403, 다른 키 토큰 401 테스트 |
| W4 기본 프로필 dev라 프로필 없이 실행하면 공개 비밀번호의 관리자 계정이 생김 | 결정으로 수용(D-51) |
| 참고 | 디코더에 `iss=eduhub`·`exp` 필수 검증 추가, `LoginRequest.toString`에서 비밀번호 가림, 신청 API 400 문서 복구, README 비밀키 생성은 암호용 난수로 |

**남은 위험(범위 밖):** 역할 변경·계정 삭제가 토큰 만료(최대 60분)까지 반영되지 않는다. 로그인 시도 횟수 제한이 없다. 둘 다 로컬 실행(D-18) 기준으로 지금은 두지 않는다.

**FR-08 등 다음 설계에서 반드시 확인할 것 (재검토 참고)**
- **공개 경로에서는 로그인 사용자도 익명이다(D-52).** `GET /api/v1/courses/**` 아래에 사용자 정보가 필요한 조회(예: 상세의 "내 신청 상태")를 만들면 사용자를 얻을 수 없다. 그런 API는 이 경로 밖에 두거나 D-48·D-52를 다시 정한다.
- **메서드 보안(`@PreAuthorize`)을 도입하면** 컨트롤러 안에서 나는 `AccessDeniedException`·`AuthenticationException`이 `GlobalExceptionHandler`의 500 처리로 들어간다. 도입할 때 403·401로 매핑하는 처리와 회귀 테스트를 함께 둔다.
- **테스트로 증명되지 않는 것:** `DispatcherType.ERROR` 허용(MockMvc는 ERROR 디스패치를 하지 않음), 공개 경로와 같은 path의 다른 메서드 + 위조 토큰 → 401.
