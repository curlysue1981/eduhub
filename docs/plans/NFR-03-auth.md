# NFR-03 인증 기반 (개발용 로그인과 JWT) — 구현계획

**상태:** 개발자 승인 2026-11-26.

- 설계명세: [docs/design/NFR-03-auth.md](../design/NFR-03-auth.md)
- 관련 결정: D-16, D-24, D-27, D-32, D-36, D-41, D-44~D-50, NFR-03, NFR-04
- 브랜치: `feature/nfr-03-auth` (origin/main 기준)
- 진행 방식(CLAUDE.md 개발 진행 절차):
  - 작업 하나마다 implementer가 구현하고 reviewer가 검토한다. 심각·경고 지적은 최대 2회 고친다.
  - 모든 작업이 끝나면 critical-reviewer가 설계명세, 전체 diff, 1차 검토 결과를 본다.

## 시작 조건 (개발자가 직접)
- 저장소 루트 `.env`에 `EDUHUB_JWT_SECRET`(32바이트 이상)을 추가한다. `.env`는 훅으로 보호되어 Claude가 고칠 수 없다.
  ```powershell
  "EDUHUB_JWT_SECRET=" + [Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 })) | Add-Content ..\.env
  ```
  (저장소 루트에서는 `..\.env` 대신 `.env`)
- 작업 2부터 이 값이 없으면 스프링 컨텍스트를 띄우는 테스트가 실패한다. implementer가 실패를 보면 코드를 고치지 말고 보고한다.

## 공통 규칙 (모든 작업)
- **명령 실행 위치:** `backend/`. 이 PC는 `JAVA_HOME`이 JDK 8이므로 Git Bash 기준 앞에 `JAVA_HOME="$USERPROFILE/.jdks/azul-21.0.13.0.3"`를 붙인다.
- **완료 명령:** `./gradlew spotlessApply check`. 작업 중에는 `--tests`로 해당 클래스만 돌려도 되지만, 마지막에는 `check` 전체를 통과해야 한다. **작업마다 기존 테스트가 모두 통과한 상태로 끝낸다.**
- **코드 규칙:** `.claude/skills/eduhub-api/SKILL.md`를 따른다.
  - 생성자 주입, 정적 팩터리, setter 없음
  - Javadoc에 NFR·D-xx와 `@throws`를 적는다
  - 테스트 메서드 이름은 `{메서드}_{조건}_{기대}`
  - 공유 DB이므로 테스트마다 고유 값(사번은 `T` + 랜덤 8자리 등)을 쓴다
- **의존 방향:** `course`·`enrollment`는 `auth`를 import하지 않는다. 사용자는 `common.security.CurrentUser`로만 받는다. `auth`는 `course`·`enrollment`·`facade`를 import하지 않는다.
- **비밀:** 비밀키 값을 코드·yml·테스트에 쓰지 않는다. 테스트 토큰은 `spring-security-test`의 `jwt()`로 만들고, 실제 서명이 필요한 테스트만 `.env`의 키를 쓰는 실제 빈을 쓴다.
- **범위:** 작업에 적힌 파일만 바꾼다. 다른 파일을 바꿔야 하면 멈추고 보고한다.
- **스키마:** 새 파일 `V3__create_employee.sql` 하나만 만든다. V1·V2는 건드리지 않는다.

---

## 작업 1. 사원 테이블과 엔티티
**변경 파일**
- 신규 `src/main/resources/db/migration/V3__create_employee.sql`: 설계명세 "스키마" 그대로.
- 신규 `auth/package-info.java`: 인증·사원 계정. "`auth`는 `common`만 참조한다. 도메인 패키지는 `auth`를 참조하지 않는다(D-49와 설계명세 패키지 표)."
- 신규 `auth/EmployeeRole.java`: `enum { EMPLOYEE, ADMIN }`
- 신규 `auth/Employee.java`
  - 필드: `id`, `employeeNo`, `name`, `passwordHash`, `role`(`@Enumerated(STRING)`), `createdAt`
  - `public static Employee create(String employeeNo, String name, String passwordHash, EmployeeRole role, LocalDateTime now)`
  - getter만. `passwordHash` getter는 패키지 비공개.
- 신규 `auth/EmployeeRepository.java`: `Optional<Employee> findByEmployeeNo(String employeeNo)`, `boolean existsByEmployeeNo(String)`

**테스트**
- 신규 `auth/EmployeeRepositoryTest.java` (`@DataJpaTest` 또는 기존 `CourseRepositoryTest`와 같은 방식)
  - `save_thenFindByEmployeeNo_returnsEmployee`
  - `save_duplicateEmployeeNo_throwsDataIntegrityViolation` (`saveAndFlush`)
  - `findByEmployeeNo_unknown_returnsEmpty`

**완료 확인:** `./gradlew spotlessApply test --tests "*EmployeeRepositoryTest"` 후 `./gradlew check` (스키마 validate 포함)

---

## 작업 2. Spring Security와 JWT 검증, 접근 규칙
**변경 파일**
- `build.gradle.kts`: `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`, `testImplementation("org.springframework.security:spring-security-test")`
- `src/main/resources/application.yml`: `eduhub.jwt.secret: ${EDUHUB_JWT_SECRET}`, `eduhub.jwt.ttl-minutes: 60` (주석: D-46, 값은 .env에만)
- 저장소 루트 `.env.example`: `EDUHUB_JWT_SECRET=` 줄과 만드는 방법 주석(PowerShell·bash 한 줄씩). 값은 쓰지 않는다.
- 신규 `auth/JwtConfig.java`
  - 생성자에서 `eduhub.jwt.secret`을 받아 UTF-8 바이트가 32 미만이면 `IllegalStateException("EDUHUB_JWT_SECRET은 32바이트 이상이어야 합니다.")`
  - `@Bean JwtEncoder`(NimbusJwtEncoder + ImmutableSecret), `@Bean JwtDecoder`(NimbusJwtDecoder.withSecretKey, HS256)
- 신규 `auth/SecurityConfig.java`
  - 설계명세 "접근 규칙" 표의 순서 그대로 `authorizeHttpRequests`
  - CSRF 끔, STATELESS, httpBasic·formLogin 끔
  - `oauth2ResourceServer(jwt → roleConverter)`: `role` 클레임 → `ROLE_` 접두사
  - `exceptionHandling`과 `oauth2ResourceServer`의 `authenticationEntryPoint`·`accessDeniedHandler`에 아래 두 핸들러
  - `@Bean PasswordEncoder` (BCrypt)
- 신규 `common/security/CurrentUser.java`: 설계명세의 record. `from(Jwt)`에서 `sub`가 숫자가 아니면 `IllegalStateException`.
- 신규 `common/security/ProblemAuthenticationEntryPoint.java`: 401 ProblemDetail(`code=UNAUTHORIZED`, "로그인이 필요합니다."). `WWW-Authenticate: Bearer` 헤더 유지(`BearerTokenAuthenticationEntryPoint`에 위임한 뒤 본문 작성).
- 신규 `common/security/ProblemAccessDeniedHandler.java`: 403 ProblemDetail(`code=FORBIDDEN`, "관리자만 사용할 수 있습니다.")
  - 두 핸들러는 기존 `GlobalExceptionHandler`가 만드는 ProblemDetail JSON과 같은 키를 쓴다. `ObjectMapper`로 `ProblemDetail`을 직렬화한다(content-type `application/problem+json`).
- `common/package-info.java`: `security` 항목 추가. "도메인 패키지는 사용자를 `CurrentUser`로만 받는다."

**기존 테스트 수정 (시나리오·기대값은 바꾸지 않는다)**
- 신규 `src/test/.../support/TestAuth.java`
  - `employee(long id)`, `admin(long id)`: `jwt().jwt(j -> j.subject(..).claim("role", ..).claim("employeeNo", ..).claim("name", ..)).authorities(ROLE_..)`
- 신규 `src/test/.../support/WebMvcSecurityTestConfig.java`
  - `@TestConfiguration @Import({SecurityConfig.class, ProblemAuthenticationEntryPoint.class, ProblemAccessDeniedHandler.class})`
  - `JwtDecoder`는 `@MockitoBean`이나 테스트 빈으로 대체한다(`jwt()` 사용 시 호출되지 않음). `JwtConfig`는 가져오지 않는다 → `@WebMvcTest`는 비밀키 없이 돈다.
- `@WebMvcTest` 6개에 `@Import(WebMvcSecurityTestConfig.class)` 추가
  - `HealthControllerTest`, `CourseControllerTest`, `CourseDetailControllerTest`: 토큰 없이 그대로 통과해야 한다(공개 규칙 확인).
  - `CourseAdminControllerTest`, `SessionAdminControllerTest`: 모든 `perform`에 `.with(TestAuth.admin(1L))`
  - `EnrollmentControllerTest`: 모든 `perform`에 `.with(TestAuth.employee(77L))`. 헤더는 작업 3에서 없앤다(이 작업에서는 그대로 둔다).

**새 테스트**
- 신규 `auth/JwtConfigTest.java` (단위): `constructor_shortSecret_throwsIllegalState`, `encodeThenDecode_roundTrip`(테스트 안에서 만든 임시 32바이트 키, 상수로 저장하지 않고 `SecureRandom`)
- 신규 `common/security/SecurityRulesTest.java` (`@WebMvcTest(controllers = {CourseAdminController.class, SessionAdminController.class, CourseController.class})` + 위 설정, 서비스는 `@MockitoBean`)
  - `adminCreateCourse_noToken_401WithProblemCode`
  - `adminCreateCourse_employeeToken_403WithProblemCode`
  - `adminCreateCourse_adminToken_201`
  - `adminUpdateSession_employeeToken_403`
  - `courseList_noToken_200`
- `common/error/OpenApiCodedProblemTest`(기존 `@SpringBootTest`)가 실제 `SecurityConfig`·`JwtConfig`로 통과하는지 확인 → `/v3/api-docs` 공개 확인을 겸한다.

**완료 확인:** `./gradlew spotlessApply check`

---

## 작업 3. 신청 API를 토큰 사용자로 바꾸기 (D-32 TODO 해결)
**변경 파일**
- `enrollment/EnrollmentController.java`
  - 3개 메서드의 `@RequestHeader("X-Employee-Id") Long employeeId`를 `@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt`로 바꾸고 `CurrentUser.from(jwt).employeeId()`를 서비스에 넘긴다.
  - `TODO(NFR-03)` 주석 3개 삭제, Javadoc에 "신청자는 토큰의 사원(NFR-03, D-32)".
  - OpenAPI: 헤더 파라미터 문서 삭제, 401 응답(`CodedProblemDetail`) 추가. 기존 400 "헤더 오류" 응답 문서는 삭제.
  - 경로, operationId, tag, 요청·응답 본문은 바꾸지 않는다.
- `enrollment/package-info.java`: D-32 문장을 "사용자는 `common.security.CurrentUser`로 받는다"로 고친다.

**테스트 (`EnrollmentControllerTest`)**
- 헤더 사용을 모두 없앤다.
- 헤더 형식 오류 테스트(`"abc"`, 빈 값 등 파라미터화)를 삭제하고 대신
  - `apply_noToken_401`
  - `cancel_noToken_401`
  - `apply_passesTokenSubjectAsEmployeeId`: 서비스 mock에 `77L`이 넘어가는지 `verify`
- 나머지 시나리오(신청, 409, 대기, 조회, 취소, 남의 신청 404)는 기대값 그대로.

**완료 확인:** `./gradlew spotlessApply check` 와 `grep -rn "X-Employee-Id" src` 결과 0건

---

## 작업 4. 로그인·현재 사용자 API와 OpenAPI Bearer
**변경 파일**
- 신규 `auth/TokenService.java`
  - 생성자: `JwtEncoder`, `Clock`, `@Value("${eduhub.jwt.ttl-minutes:60}")`
  - `String issue(Employee e)`: 설계명세 "토큰" 클레임 표 그대로. 시각은 `Instant.now(clock)`.
  - `long ttlSeconds()`
- 신규 `auth/LoginRequest.java`(record, `@NotBlank employeeNo`, `@NotBlank password`), `auth/LoginResponse.java`(record: `accessToken`, `tokenType`="Bearer", `expiresIn`, `user`), `auth/UserResponse.java`(record: `employeeId`, `employeeNo`, `name`, `role`; `static from(CurrentUser)`, `static from(Employee)`)
- 신규 `auth/LoginFailedException.java`: 401, `code=LOGIN_FAILED`. 기존 `common/error`의 예외 처리 방식에 맞춘다(필요하면 `GlobalExceptionHandler`에 401 처리 한 곳 추가 — 이 파일 변경은 허용).
- 신규 `auth/AuthService.java`
  - `@Transactional(readOnly = true) LoginResponse login(LoginRequest req)`
  - 사번이 없으면 미리 만든 더미 해시로 `passwordEncoder.matches`를 한 번 호출한 뒤 `LoginFailedException`
  - 비밀번호가 틀려도 같은 예외(D-45)
- 신규 `auth/AuthController.java` (`@RequestMapping("/api/v1")`, tag "인증")
  - `POST /auth/login` → `AuthService.login`. `@SecurityRequirements()`(공개). 응답 200·400·401 문서.
  - `GET /me` → `UserResponse.from(CurrentUser.from(jwt))`. 응답 200·401 문서.
- `common/config/OpenApiConfig.java`: `bearerAuth` 보안 스키마(HTTP, bearer, JWT) 등록, 전역 `SecurityRequirement` 추가.
- 공개 API에 `@SecurityRequirements()` 추가: `CourseController`(목록), `CourseDetailController`(상세), `HealthController`. 관리자 컨트롤러 2개에는 403 응답 문서를 클래스 수준이나 메서드마다 추가(설명 문구만, 동작 변경 없음).

**테스트**
- 신규 `auth/AuthServiceTest.java` (`@SpringBootTest`, test 프로필, 실제 DB, `@Transactional`)
  - `login_correct_returnsTokenAndUser`
  - `login_wrongPassword_throwsLoginFailed`
  - `login_unknownEmployeeNo_throwsLoginFailed` (메시지가 위와 같은지)
- 신규 `auth/AuthControllerTest.java` (`@SpringBootTest @AutoConfigureMockMvc`, 실제 `JwtConfig`)
  - `login_thenMe_returnsSameUser` (받은 토큰으로 `/api/v1/me`)
  - `login_wrongPassword_401LoginFailed`
  - `login_blankEmployeeNo_400`
  - `me_noToken_401`, `me_forgedToken_401` (`Bearer abc.def.ghi`)
  - `me_expiredToken_401`: 2시간 전으로 고정한 `Clock`으로 만든 `TokenService`를 테스트 안에서 직접 생성해 발급
- `common/error/OpenApiCodedProblemTest`에 추가: `/v3/api-docs`에 `components.securitySchemes.bearerAuth`가 있고, 로그인 operation의 `security`가 빈 배열인지

**완료 확인:** `./gradlew spotlessApply check`

---

## 작업 5. dev 개발용 계정과 신청 데이터 (D-50)
**변경 파일**
- `course/CourseDevDataInitializer.java`: `@Order(1)` 추가만.
- 신규 `auth/AuthDevDataInitializer.java` (`@Component @Profile("dev") @Order(2) ApplicationRunner`)
  - 사원이 0명이면 E1001 김사원·E1002 이사원(EMPLOYEE), A0001 박관리(ADMIN)를 `passwordEncoder.encode("dev-password")`로 만든다.
  - 넣었으면 info 로그 "개발용 계정 3개를 넣었습니다 (비밀번호는 README 참고)". 비밀번호 값을 로그에 쓰지 않는다.
  - 테스트용으로 `int seed()`를 패키지 비공개로 분리(기존 `CourseDevDataInitializer.seed`와 같은 방식).
- 신규 `facade/DevEnrollmentDataInitializer.java` (`@Component @Profile("dev") @Order(3)`)
  - E1001·E1002를 `EmployeeRepository.findByEmployeeNo`로 찾는다. 둘 중 하나라도 없으면 건너뜀.
  - 두 사원의 신청이 이미 하나라도 있으면 건너뜀(`EnrollmentRepository`에 `existsByEmployeeIdIn` 같은 조회가 없으면 추가 — 이 파일 변경 허용).
  - "자바 기초" 과정의 ENDED 회차를 `CourseSessionRepository`에서 찾는다(없으면 warn 로그 후 건너뜀). 필요한 조회 메서드가 없으면 `CourseSessionRepository`에 추가.
  - `Enrollment` 확정 행을 직접 만들어 저장한다. 확정 행을 만드는 정적 팩터리가 이미 있으면 그것을 쓰고, `appliedAt`은 회차 시작일 7일 전 09:00.
  - 클래스 Javadoc: "D-30을 거치지 않는 dev 전용 경로. 운영 코드에서 쓰지 않는다."
- `facade/package-info.java`: "facade는 dev 데이터 초기화를 위해 `auth`를 참조할 수 있다" 추가.

**테스트** (test 프로필에서는 빈이 등록되지 않으므로 직접 생성해 `seed` 호출, `@Transactional` 롤백)
- 신규 `auth/AuthDevDataInitializerTest.java`
  - `seed_createsThreeAccounts_withEncodedPassword` (공유 DB라 사원 수 조건 대신 `seed()`를 직접 호출하고 세 사번 존재·`matches("dev-password")` 확인. 이미 같은 사번이 있으면 테스트가 깨지지 않도록 사번 존재 시 건너뛰는 동작인지 함께 확인)
- 신규 `facade/DevEnrollmentDataInitializerTest.java`
  - `seed_endedSessionExists_createsTwoConfirmed`
  - `seed_noEndedSession_createsNothing`
- 수동 확인: 비운 dev DB(또는 사원 테이블만 빈 상태)에서 `bootRun` 후 로그 3줄과 `ehubdb` MCP로 `employee` 3행, 확정 신청 2행 조회.

**완료 확인:** `./gradlew spotlessApply check`

---

## 작업 6. 문서
**변경 파일**
- `docs/requirements.md`: D-44~D-50 (설계명세 표 그대로. 이 계획 승인 시 이미 추가되어 있으면 건너뜀)
- `README.md`: 실행 전 `.env`에 `EDUHUB_JWT_SECRET` 필요, 개발용 계정 표(사번, 이름, 역할, 비밀번호 `dev-password`), 로그인 curl·PowerShell 예시
- `CLAUDE.md`: 현재 단계 문장에 인증 추가, 아키텍처 도메인 패키지 줄에 `auth`(계정·로그인, 도메인 패키지는 참조 금지)와 `common.security`(CurrentUser) 추가, "인증: 아직 구현 안 됨" 삭제

**완료 확인:** 링크·D 번호 확인 (코드 변경 없음)

---

## 작업 7. 프론트 API 클라이언트 재생성
**변경 파일:** `frontend/packages/api-client/src/**` (생성 코드만, 직접 고치지 않는다)

**절차**
1. 다른 8080 서버가 떠 있으면 먼저 내린다.
2. `backend`에서 `bootRun`을 실행한다.
3. `frontend`에서 `npm run generate:api`를 실행한다.

**확인**
- 새로 생기는 것: `AuthApi`(`login`, `me` 또는 생성기가 붙인 이름), `LoginRequest`·`LoginResponse`·`UserResponse` 타입
- `EnrollmentApi` 3개 메서드에서 `xEmployeeId` 인자가 사라진 것
- `CourseApi`, `CourseAdminApi` 메서드 시그니처가 바뀌지 않은 것
- `frontend`에서 `npm test`와 `npx tsc -b apps/course-mfe`

**완료 확인:** 프론트 테스트·타입 검사 통과, 생성 코드 diff 요약을 보고에 첨부한다.

---

## 작업 순서
```
1 → 2 → 3 → 4 → 5 → 6 → 7
```
- 한 세션에서 차례로 한다. 2·3·4가 `SecurityConfig`·컨트롤러 테스트를 함께 건드리므로 병렬로 하지 않는다.
- 각 작업이 끝나면 reviewer가 검토한다. 작업 7 다음에 critical-reviewer에게 설계명세, 전체 diff, 1차 검토 결과를 넘긴다.
- **CLAUDE.md 절차 5:** 작업 2·4·5는 여러 파일·계층에 걸친다. 이 계획 승인이 곧 해당 범위의 승인이다. 전체 diff가 생성 코드를 빼고 1,000줄을 넘으면 그때 다시 보고한다.

## 위험 영역 (critical-reviewer 중점)
1. **접근 규칙 구멍:** `/api/v1/admin/**`가 메서드와 무관하게 ADMIN인지, `GET /api/v1/courses/**` 공개 규칙이 관리자 경로를 덮지 않는지, `anyRequest().authenticated()`가 마지막인지. 사원 토큰으로 관리자 쓰기 API가 열리지 않는지 테스트가 실제로 증명하는지.
2. **직접 구현 금지:** 토큰 파싱 필터를 만들지 않았는지(`OncePerRequestFilter` grep). 서명 알고리즘이 HS256으로 고정되고 `none`이 허용되지 않는지.
3. **비밀 유출:** 비밀키·`dev-password`의 해시나 키 값이 yml·코드·로그에 없는지. `.env.example`에 값이 없는지. 로그에 토큰이 찍히지 않는지.
4. **사용자 출처:** 신청 3개 API가 요청에서 사원 ID를 받을 길이 남아 있지 않은지(`X-Employee-Id` 0건, 본문 필드 없음). `CurrentUser.from` 외에서 `jwt.getSubject()`를 직접 쓰지 않는지.
5. **로그인 실패 정보 노출:** 없는 사번과 틀린 비밀번호의 상태·코드·본문이 같은지. 더미 해시 비교로 응답 시간 차이가 크지 않은지.
6. **401·403 형식:** 시큐리티 필터 단계 오류도 ProblemDetail이고 `code`가 붙는지. 403에서 토큰을 지우는 쪽(프론트)이 401과 구분할 수 있는지.
7. **dev 전용 경로:** `DevEnrollmentDataInitializer`가 `@Profile("dev")`인지, D-30을 우회하는 코드가 운영 경로에서 쓰이지 않는지.
8. **의존 방향:** `course`·`enrollment`에 `auth` import가 없는지, `auth`에 `course`·`enrollment`·`facade` import가 없는지(`grep`).
9. **API 계약 회귀:** 신청 API의 경로·operationId·tag·응답이 그대로인지(작업 7 diff).
