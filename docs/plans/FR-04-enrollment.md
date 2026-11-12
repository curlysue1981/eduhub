# FR-04 수강 신청 — 구현계획

**상태:** 개발자 승인 2026-11-12.

- 설계명세: [docs/design/FR-04-enrollment.md](../design/FR-04-enrollment.md)
- 관련 결정: D-03, D-07, D-10, D-21, D-30~D-33
- 브랜치: `feature/fr-04-enroll` (origin/main `cd4e3bb` 기준)
- 진행 방식(CLAUDE.md 개발 진행 절차):
  - 작업 하나마다 implementer가 구현하고 reviewer가 검토한다. 심각·경고 지적은 최대 2회 고친다.
  - 모든 작업이 끝나면 critical-reviewer가 전체 diff를 본다.

## 공통 규칙 (모든 작업)
- **명령 실행 위치:** `backend/`. 이 PC는 `JAVA_HOME`이 JDK 8이므로 Git Bash 기준 앞에 `JAVA_HOME="$USERPROFILE/.jdks/azul-21.0.13.0.3"`를 붙인다.
- **완료 명령:** `./gradlew spotlessApply check`. 작업 중에는 해당 테스트 클래스만 `--tests`로 돌려도 되지만, 마지막에는 `check` 전체를 통과해야 한다.
- **코드 규칙:** `.claude/skills/eduhub-api/SKILL.md`를 따른다.
  - 생성자 주입, 정적 팩터리, setter 없음
  - Javadoc에 FR·D-xx와 `@throws`를 적는다
  - 테스트 메서드 이름은 `{메서드}_{조건}_{기대}`
  - 공유 DB이므로 테스트마다 고유 값을 쓴다
- **범위:** 작업에 적힌 파일만 바꾼다. 다른 파일을 바꿔야 하면 멈추고 보고한다.

---

## 작업 1. 스키마·엔티티·저장소
**변경 파일**
- 신규 `src/main/resources/db/migration/V2__create_enrollment.sql`: 설계명세의 SQL 그대로. 테이블, `ck_enrollment_status`, 필터링된 유일 인덱스 `ux_enrollment_session_employee_active`, `ix_enrollment_session_status`.
- 신규 `enrollment/EnrollmentStatus.java`: `CONFIRMED, WAITING, CANCELLED, COMPLETED`.
- 신규 `enrollment/Enrollment.java`
  - 필드: `id`, `sessionId`(Long, 연관 매핑 없음), `employeeId`, `status`(`@Enumerated(STRING)`, length 20), `appliedAt`(`LocalDateTime`, `applied_at`).
  - 생성은 `static Enrollment confirm(Long sessionId, Long employeeId, LocalDateTime appliedAt)`.
  - 테스트용 상태 변경은 두지 않는다. 취소는 FR-06에서 추가한다.
- 신규 `enrollment/EnrollmentRepository.java`
  - `boolean existsBySessionIdAndEmployeeIdAndStatusIn(Long sessionId, Long employeeId, Collection<EnrollmentStatus> statuses)`
  - `long countBySessionIdAndStatus(Long sessionId, EnrollmentStatus status)`
  - `@Query("select e.sessionId as sessionId, count(e) as count from Enrollment e where e.sessionId in :sessionIds and e.status = :status group by e.sessionId") List<SessionCount> countBySessionIds(...)`. 반환은 인터페이스 프로젝션 `SessionCount { Long getSessionId(); long getCount(); }`이고 저장소 안에 중첩해서 둔다.

**테스트:** 신규 `enrollment/EnrollmentRepositoryTest.java` (`@DataJpaTest`, `replace = NONE`, `@ActiveProfiles("test")`)
- `save_sameSessionAndEmployeeConfirmedTwice_violatesUniqueIndex`: `saveAndFlush` 두 번째에서 `DataIntegrityViolationException`.
- `save_cancelledAndConfirmedForSameEmployee_isAllowed`: CANCELLED 행은 테스트 안에서 네이티브 INSERT로 넣는다. 엔티티에 상태 변경 메서드가 없기 때문이다.
- `countBySessionIds_countsOnlyGivenStatusPerSession`
- 회차·과정은 `Course.create`, `CourseSession.create`로 만들고 `TestEntityManager`로 저장한다.

**완료 확인:** `./gradlew spotlessApply test --tests "*EnrollmentRepositoryTest"`가 통과하고, 앱 기동 시 `validate`에서 오류가 없어야 한다(`EduhubApplicationTests`).

---

## 작업 2. 신청 서비스와 예외 코드
**변경 파일**
- `common/error/ConflictException.java`
  - `private final String code` 필드와 `ConflictException(String code, String message)` 생성자, `getCode()`를 추가한다.
  - 기존 `ConflictException(String message)`는 `code = null`로 유지한다.
- `common/error/GlobalExceptionHandler.java`: `handleConflict`에서 `code != null`이면 `problem.setProperty("code", code)`.
- 신규 `common/config/ClockConfig.java`: `@Bean Clock clock()`이 `Clock.systemDefaultZone()`을 반환한다.
- 신규 `enrollment/EnrollmentErrorCode.java`
  - 상수 클래스 또는 enum: `SESSION_NOT_RECRUITING`, `ENROLLMENT_PERIOD_OVER`, `ALREADY_ENROLLED`, `SESSION_FULL`
  - 각 코드를 `ConflictException`으로 만드는 정적 메서드를 둔다.
- 신규 `enrollment/EnrollmentResponse.java`: record `(Long id, Long sessionId, Long employeeId, EnrollmentStatus status, LocalDateTime appliedAt)`와 `from(Enrollment)`.
- 신규 `enrollment/EnrollmentService.java`
  - `@Service`, 생성자 인자는 `EnrollmentRepository`, `CourseSessionRepository`, `Clock`.
  - `@Transactional public EnrollmentResponse apply(Long sessionId, Long employeeId)`는 설계명세 "트랜잭션·동시성" 1~6단계 순서 그대로 구현한다.
  - `private EnrollmentStatus decideStatus(CourseSession session)`: 확정 수가 정원 이상이면 `SESSION_FULL`을 던지고, 아니면 `CONFIRMED`를 반환한다. Javadoc에 "FR-05: 여기서 D-05 상한 검사 후 WAITING 반환"을 적는다.
  - `saveAndFlush`에서 `DataIntegrityViolationException`이 나면 `ALREADY_ENROLLED`로 바꾼다.
  - 404는 `SessionNotFoundException`을 그대로 쓴다. course 패키지 클래스를 enrollment가 참조하는 것은 허용된 방향이다(D-21).

**테스트**
- 신규 `enrollment/EnrollmentServiceTest.java`
  - `@DataJpaTest` + `@Import({EnrollmentService.class, EnrollmentServiceTest.FixedClockConfig.class})`
  - 고정 Clock은 2026-11-12로 하고, 회차 시작일은 이 날짜를 기준으로 만든다.
  - 시나리오:
    - `apply_recruitingSession_confirms`
    - `apply_unknownSession_throwsNotFound`
    - `apply_closedRegistration_throwsNotRecruiting`
    - `apply_endedSession_throwsNotRecruiting`
    - `apply_startsToday_throwsPeriodOver`
    - `apply_startsTomorrow_confirms`
    - `apply_alreadyConfirmed_throwsAlreadyEnrolled`
    - `apply_afterCancelled_confirmsAgain`: CANCELLED 행은 네이티브 INSERT로 넣는다.
    - `apply_capacityReached_throwsSessionFull`
    - `apply_untilCapacity_confirmsEach`
  - 409 검증은 예외 타입과 `getCode()`를 함께 확인한다.
- `common` 쪽: 기존 컨트롤러 테스트 중 409를 확인하는 것(`CourseAdminControllerTest`)이 그대로 통과해야 한다. `code`가 없는 409에 `code` 속성이 없는지는 작업 3의 컨트롤러 테스트에서 함께 확인한다.

**완료 확인:** `./gradlew spotlessApply test --tests "*Enrollment*" --tests "*CourseAdmin*"`

---

## 작업 3. 신청 API (Controller·OpenAPI)
**변경 파일**
- 신규 `enrollment/EnrollmentController.java`
  - `@Tag(name = "Enrollment", description = "수강 신청")`, `@RequestMapping("/api/v1/sessions")`
  - `@PostMapping("/{sessionId}/enrollments") @ResponseStatus(CREATED) public EnrollmentResponse apply(@PathVariable Long sessionId, @RequestHeader("X-Employee-Id") Long employeeId)`
  - 메서드 위에 `// TODO(NFR-03): D-16 인증 구현 시 X-Employee-Id 대신 로그인 사용자로 바꾼다 (D-32)`를 남긴다.
  - `@Operation`과 `@ApiResponse`: 201, 400(헤더), 404, 409. 409 description에 네 가지 code를 나열한다.
  - `@Parameter(in = HEADER, description = "임시 사원 ID (D-32)")`
- `enrollment/package-info.java`에 FR-04 범위와 락 규칙을 한 줄 추가한다.

**테스트:** 신규 `enrollment/EnrollmentControllerTest.java` (`@WebMvcTest(EnrollmentController.class)`, `@MockitoBean EnrollmentService`)
- `apply_returns201WithBody`: `jsonPath` id, status, appliedAt. 서비스 인자는 `ArgumentCaptor`로 확인한다.
- `apply_withoutEmployeeHeader_returns400ProblemDetail`
- `apply_nonNumericEmployeeHeader_returns400`
- `apply_sessionNotFound_returns404ProblemDetail`
- `apply_sessionFull_returns409WithCode`: `$.code == "SESSION_FULL"`, content-type `application/problem+json`
- `conflictWithoutCode_hasNoCodeProperty`: 서비스가 `new ConflictException("x")`를 던지면 `$.code`가 없어야 한다.

**완료 확인**
- `./gradlew spotlessApply test --tests "*EnrollmentControllerTest"`
- `bootRun` 후 `/v3/api-docs`에 `/api/v1/sessions/{sessionId}/enrollments`가 있는지 curl로 확인한다.

---

## 작업 4. 동시성 테스트 (NFR-01)
**변경 파일**
- 신규 `src/test/java/com/example/eduhub/enrollment/EnrollmentConcurrencyTest.java`
  - `@SpringBootTest`(웹 환경 NONE), `@ActiveProfiles("test")`. 클래스에 `@Transactional`을 붙이지 않는다. 실제로 커밋해야 하기 때문이다.
  - 준비: `TransactionTemplate`으로 과정(제목 `"conc-" + UUID 8자리`)과 회차(시작일 = 오늘 + 7, 정원 N)를 커밋한다.
  - 실행: `ExecutorService`(스레드 32), `CountDownLatch ready/start`. 각 작업은 `enrollmentService.apply`를 부르고, 성공 수와 `getCode()`별 실패 수를 `ConcurrentHashMap`으로 센다.
  - 시나리오:
    - `apply_100EmployeesForLastSeat_onlyOneConfirmed`: 정원 1. 성공 1, `SESSION_FULL` 99, DB의 CONFIRMED 수 1.
    - `apply_50EmployeesForFiveSeats_exactlyFiveConfirmed`
    - `apply_sameEmployeeConcurrently_onlyOneSucceeds`: 정원 10, 같은 사원 10회. 성공 1, `ALREADY_ENROLLED` 9.
  - 정리(`@AfterEach`): `JdbcTemplate`으로 해당 회차 enrollment → course_session → course를 삭제한다.
  - 시간 제한: `executor.awaitTermination(60s)`. 넘으면 실패시킨다.

**완료 확인:** `./gradlew test --tests "*EnrollmentConcurrencyTest"`를 3회 연속 통과해야 한다. 같은 결과가 나오는지 본다.

---

## 작업 5. 상위 조회 서비스로 남은 자리 반영 (D-33)
**변경 파일**
- `course/SessionResponse.java`: `SessionResponse withRemainingSeats(int remainingSeats)`를 추가한다. Javadoc의 "3주차에 확정 신청 수를 뺀다"는 "facade에서 계산(D-33), 관리자 상세는 아직 정원"으로 바꾼다.
- `course/CourseDetailResponse.java`: `CourseDetailResponse withConfirmedCounts(Map<Long, Long> confirmedBySessionId)`를 추가한다.
  - `remainingSeats = max(0, capacity - count)`
  - Map은 course 타입만 쓰므로 enrollment를 참조하지 않는다.
- `course/CourseController.java`: `getCourse` 메서드와 관련 import를 지운다. 목록 API는 그대로 둔다.
- 신규 `facade/package-info.java`: 상위 서비스 패키지. 의존 방향 `facade → course, enrollment`, D-10·11·12 조율 서비스도 여기에 둔다.
- 신규 `facade/CourseDetailFacade.java`
  - `@Service @Transactional(readOnly = true)`
  - `getCourse(Long id)`: `courseQueryService.getCourse(id)` → 회차 ID 목록 → `enrollmentRepository.countBySessionIds(ids, CONFIRMED)` 한 번 → `withConfirmedCounts`
  - 회차가 없으면 쿼리하지 않는다.
- 신규 `facade/CourseDetailController.java`
  - `@Tag(name = "Course")`(기존과 같은 태그), `@RequestMapping("/api/v1/courses")`
  - `@GetMapping("/{id}") public CourseDetailResponse getCourse(@PathVariable Long id)`
  - 메서드 이름이 operationId가 되므로 `getCourse`를 유지한다. `@Operation`과 `@ApiResponse`는 기존 것을 그대로 옮긴다.
- `CLAUDE.md` 아키텍처 절: 도메인 패키지 목록에 `facade`(상위 서비스, D-33)를 추가한다. "현재 단계" 문장도 실제 상태로 고친다.

**테스트**
- `course/CourseControllerTest.java`: `getCourse_*` 두 테스트를 지운다.
- 신규 `facade/CourseDetailControllerTest.java`: 지운 두 테스트를 옮긴다(`@WebMvcTest(CourseDetailController.class)`, `@MockitoBean CourseDetailFacade`).
- 신규 `facade/CourseDetailFacadeTest.java` (`@DataJpaTest` + `@Import({CourseDetailFacade.class, CourseQueryService.class})`)
  - `getCourse_confirmedEnrollments_reduceRemainingSeats`
  - `getCourse_cancelledAndWaiting_notCounted`: 네이티브 INSERT를 쓴다.
  - `getCourse_noSessions_returnsEmpty`
  - `getCourse_unknown_throwsNotFound`
- N+1 확인: `getCourse_multipleSessions_countsInOneQuery`. Hibernate `Statistics`(`hibernate.generate_statistics`를 테스트 속성으로 켬)로 enrollment 집계 쿼리가 1회인지 본다. 구현이 어려우면 reviewer와 상의해 쿼리 로그 수동 확인으로 바꾼다.

**완료 확인:** `./gradlew spotlessApply check` 전체 통과.

---

## 작업 6. 프론트 API 클라이언트 재생성
**변경 파일:** `frontend/packages/api-client/src/**` (생성 코드만, 직접 고치지 않는다)

**절차**
1. 다른 8080 서버가 떠 있으면 먼저 내린다.
2. `backend`에서 `bootRun`을 실행한다.
3. `frontend`에서 `npm run generate:api`를 실행한다.

**확인**
- `git diff frontend/packages/api-client`에서 `CourseApi.getCourse` 시그니처와 `CourseDetailResponse`, `SessionResponse` 타입이 바뀌지 않았는지 본다. 새로 생기는 것은 `EnrollmentApi`와 `EnrollmentResponse`뿐이어야 한다.
- `frontend`에서 `npm test`와 `npx tsc -b apps/course-mfe`(`-b`와 `-p`는 함께 쓸 수 없다)를 실행한다.

**완료 확인:** 프론트 테스트·타입 검사 통과, 생성 코드 diff를 보고에 첨부한다.

---

## 작업 순서
```
1 → 2 → 3 → 4
        └→ 5 (2 이후 가능, 3·4와 파일이 겹치지 않음)
3·5 → 6
```
- 한 세션에서 진행하므로 1→2→3→4→5→6 순서로 한다.
- 각 작업이 끝나면 reviewer가 검토한다. 작업 6 다음에 critical-reviewer에게 설계명세, 전체 diff, 1차 검토 결과를 넘긴다.

## 위험 영역 (critical-reviewer 중점)
1. **락 범위:**
   - `findByIdForUpdate`가 집계·중복 검사보다 먼저 호출되는지 본다.
   - 서비스가 `@Transactional`이고, 클래스 내부 호출로 프록시를 우회하지 않는지 본다.
   - SQL Server에서 Hibernate가 `UPDLOCK, HOLDLOCK, ROWLOCK`을 내는지 테스트 로그로 확인한다.
2. **필터링 인덱스:** SQL Server 필터링 인덱스는 연결의 `QUOTED_IDENTIFIER`·`ANSI_NULLS`가 ON이어야 DML이 성공한다. JDBC 기본값은 ON이지만, 작업 1 테스트에서 INSERT가 실제로 되는지 확인한다.
3. **유일 제약 위반 처리:** `DataIntegrityViolationException`을 잡는 범위가 유일 인덱스 위반만인지 본다. FK 위반 같은 다른 위반까지 409로 바꾸지 않는지 확인한다. 예를 들어 SQL Server 오류 번호 2601·2627 또는 제약 이름으로 구분한다.
4. **동시성 테스트 격리:**
   - 공유 DB에 쓰레기 데이터가 남지 않게 정리하는지 본다.
   - 커넥션 풀(10)보다 스레드가 많을 때 타임아웃이 나지 않는지 본다.
5. **시간 경계:** D-30 비교(`!startDate.isAfter(today)`)와 `Clock` 시간대(서버 기본)를 확인한다.
6. **API 계약 회귀:** 상세 API의 operationId, tag, JSON이 바뀌어 생성 클라이언트가 깨지지 않는지 본다(작업 6 diff).
7. **의존 방향:** `course` 패키지에 `enrollment`나 `facade` import가 없는지 확인한다(`grep`).
