# FR-05 대기자 등록과 대기 순번 — 구현계획

**상태:** 개발자 승인 2026-11-12.

- 설계명세: [docs/design/FR-05-waitlist.md](../design/FR-05-waitlist.md)
- 관련 결정: D-03, D-04, D-05, D-12, D-21, D-31, D-32, D-34~D-38
- 브랜치: FR-04(`feature/fr-04-enroll`)가 커밋·머지된 뒤 그 위에서 `feature/fr-05-waitlist`를 만든다. FR-04 코드가 커밋되기 전에는 시작하지 않는다.
- 진행 방식(CLAUDE.md 개발 진행 절차):
  - 작업 하나마다 implementer가 구현하고 reviewer가 검토한다. 심각·경고 지적은 최대 2회 고친다.
  - 모든 작업이 끝나면 critical-reviewer가 설계명세, 전체 diff, 1차 검토 결과를 본다.

## 공통 규칙 (모든 작업)
- **명령 실행 위치:** `backend/`. 이 PC는 `JAVA_HOME`이 JDK 8이므로 Git Bash 기준 앞에 `JAVA_HOME="$USERPROFILE/.jdks/azul-21.0.13.0.3"`를 붙인다.
- **완료 명령:** `./gradlew spotlessApply check`. 작업 중에는 해당 테스트만 `--tests`로 돌려도 되지만, 마지막에는 `check` 전체를 통과해야 한다.
- **코드 규칙:** `.claude/skills/eduhub-api/SKILL.md`를 따른다.
  - 생성자 주입, 정적 팩터리, setter 없음
  - Javadoc에 FR·D-xx와 `@throws`를 적는다
  - 테스트 메서드 이름은 `{메서드}_{조건}_{기대}`
  - 공유 DB이므로 테스트마다 고유 값을 쓴다
- **경로 표기:** 아래 Java 경로는 `src/main/java/com/example/eduhub/`(테스트는 `src/test/java/com/example/eduhub/`) 기준이다.
- **범위:** 작업에 적힌 파일만 바꾼다. 다른 파일을 바꿔야 하면 멈추고 보고한다.
- **스키마:** 바꾸지 않는다. 새 Flyway 파일을 만들지 않는다.

---

## 작업 1. 대기 규칙·엔티티·저장소
**변경 파일**
- 신규 `enrollment/WaitingPolicy.java`
  - `public final class`, private 생성자
  - `public static int limitOf(int capacity)`: `capacity / 2`를 반환한다. Javadoc에 D-05 예시(5→2, 1→0)를 적는다.
- `enrollment/Enrollment.java`
  - `public static Enrollment waitlist(Long sessionId, Long employeeId, LocalDateTime appliedAt)`을 추가한다. 기존 private 생성자를 그대로 쓴다.
  - 클래스 Javadoc의 "대기 등록은 FR-05에서 추가한다" 문구를 정리한다.
- `enrollment/EnrollmentRepository.java`: 다음 쿼리를 추가한다.
  ```java
  @Query("select count(e) from Enrollment e where e.sessionId = :sessionId"
      + " and e.status = com.example.eduhub.enrollment.EnrollmentStatus.WAITING"
      + " and (e.appliedAt < :appliedAt or (e.appliedAt = :appliedAt and e.id < :id))")
  long countWaitingAhead(@Param("sessionId") Long sessionId,
      @Param("appliedAt") LocalDateTime appliedAt, @Param("id") Long id);
  ```
  - Javadoc에 D-34와 "순번 = 결과 + 1"을 적는다.
  - JPQL enum 리터럴이 어려우면 `@Param("status")`로 받아도 된다.

**테스트**
- 신규 `enrollment/WaitingPolicyTest.java`(순수 단위): `limitOf_halfRoundedDown` — 1→0, 2→1, 5→2, 10→5.
- `enrollment/EnrollmentRepositoryTest.java`에 추가
  - `countWaitingAhead_ordersByAppliedAtThenId`
    - 같은 회차에 WAITING 3건을 `Enrollment.waitlist`로 저장한다. 두 건은 같은 `appliedAt`, 한 건은 1초 이른 `appliedAt`이다.
    - 기대 결과: 이른 행 0, 같은 시각 중 id 작은 행 1, 큰 행 2.
  - `countWaitingAhead_ignoresOtherSessionsAndStatuses`: 다른 회차의 WAITING과 같은 회차의 CONFIRMED·CANCELLED(네이티브 INSERT)는 세지 않는다.

**완료 확인:** `./gradlew spotlessApply test --tests "*WaitingPolicyTest" --tests "*EnrollmentRepositoryTest"`

---

## 작업 2. 신청 서비스: 대기 등록과 순번 (D-05, D-35)
**변경 파일**
- `enrollment/EnrollmentErrorCode.java`
  - `SESSION_FULL`과 `sessionFull`을 지운다.
  - `WAITLIST_FULL = "WAITLIST_FULL"`(Javadoc: D-05, D-35)과 `waitlistFull(Long sessionId)`를 추가한다. 메시지는 `"정원과 대기 인원이 모두 찼습니다. id=" + sessionId`.
- `enrollment/EnrollmentResponse.java`
  - 마지막 컴포넌트로 `@Schema(nullable = true, description = "대기 순번(1부터). 대기가 아니면 null (D-34)") Integer waitingNumber`를 추가한다.
  - `from(Enrollment)`는 `waitingNumber = null`이다.
  - 신규 `from(Enrollment e, long waitingAhead)`는 `e.getStatus() == WAITING`이면 `(int) waitingAhead + 1`, 아니면 null이다.
- `enrollment/EnrollmentService.java`
  - `decideStatus(CourseSession)`
    - 확정 수 < 정원이면 `CONFIRMED`.
    - 아니면 `countBySessionIdAndStatus(WAITING) < WaitingPolicy.limitOf(capacity)`이면 `WAITING`.
    - 아니면 `waitlistFull`을 던진다.
    - Javadoc을 D-35로 바꾸고, "대기자가 있으면 확정 수 = 정원이라는 불변식(FR-06·D-11이 유지)"을 적는다.
  - `apply(...)`
    - `EnrollmentStatus status = decideStatus(session)`로 받는다.
    - `status == CONFIRMED ? Enrollment.confirm(...) : Enrollment.waitlist(...)`로 만들고, 유일 위반 처리는 그대로 둔다.
    - 신청 시각은 `LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS)`로 만든다. DB가 `DATETIME2(6)`이라, 자르지 않으면 메모리 값과 저장 값이 달라 `countWaitingAhead`의 같은 시각 비교가 틀어진다(FR-04 critical-reviewer 제안 이관).
    - 저장 후 WAITING이면 `countWaitingAhead(sessionId, saved.getAppliedAt(), saved.getId())`를 불러 `EnrollmentResponse.from(saved, ahead)`로 반환한다. CONFIRMED면 `from(saved)`.
    - 메서드 Javadoc의 순서 설명과 `@throws`(SESSION_FULL → WAITLIST_FULL)를 갱신한다.
  - 클래스 Javadoc에 FR-05를 추가한다.

**테스트** (`enrollment/EnrollmentServiceTest.java`)
- 지운다: `apply_capacityReached_throwsSessionFull`
- 추가:
  - `apply_capacityReached_waitlistsWithNumber1`: 정원 2, 확정 2 → status WAITING, `waitingNumber` 1.
  - `apply_secondWaiter_getsNumber2`: 정원 4(상한 2), 확정 4, 대기 1 → `waitingNumber` 2.
  - `apply_waitlistLimitReached_throwsWaitlistFull`: 정원 4, 확정 4, 대기 2 → `WAITLIST_FULL`.
  - `apply_capacityOne_throwsWaitlistFullImmediately`: 정원 1, 확정 1 → `WAITLIST_FULL`.
  - `apply_capacityFive_allowsTwoWaiters`: 정원 5, 사원 8명이 차례로 신청 → 확정 5, 대기 2(순번 1, 2), 8번째는 `WAITLIST_FULL`.
  - `apply_confirmed_waitingNumberIsNull`: 기존 `apply_recruitingSession_confirms`에 단언을 추가해도 된다.
- 그대로 통과해야 한다: `apply_alreadyWaiting_throwsAlreadyEnrolled`, `apply_untilCapacity_confirmsEach`.
- 확정·대기 행 준비는 서비스 `apply`를 사원 ID를 바꿔 반복 호출해도 된다(고정 Clock이라 `applied_at`이 같으므로 id 순서가 적용된다).

**완료 확인:** `./gradlew spotlessApply test --tests "*EnrollmentServiceTest"`
- 이 시점에 `EnrollmentControllerTest`와 `EnrollmentConcurrencyTest`는 `SESSION_FULL` 참조 때문에 컴파일이 깨진다. 작업 3·4에서 고치므로, 이 작업에서는 해당 두 파일의 `SESSION_FULL` 참조만 `WAITLIST_FULL`로 바꿔 컴파일만 맞춘다. 기대값 수정은 작업 3·4에서 한다.

---

## 작업 3. 신청 단건 조회와 컨트롤러 (D-36)
**변경 파일**
- 신규 `enrollment/EnrollmentNotFoundException.java`: `extends NotFoundException`, 메시지는 `"신청을 찾을 수 없습니다. id=" + id`.
- `enrollment/EnrollmentService.java`
  - `@Transactional(readOnly = true) public EnrollmentResponse get(Long enrollmentId, Long employeeId)`
    - `findById(enrollmentId)`로 찾는다. 없거나 `!employeeId.equals(e.getEmployeeId())`이면 `EnrollmentNotFoundException(enrollmentId)`.
    - WAITING이면 `countWaitingAhead`로 순번을 붙이고, 아니면 `from(e)`.
    - Javadoc에 D-36(타인 것은 404)과 "락 없이 읽는다, 순번은 조회 시점 값(D-04)"을 적는다.
- `enrollment/EnrollmentController.java`
  - 클래스 `@RequestMapping`을 `"/api/v1"`로 바꾸고, 신청 메서드 매핑을 `@PostMapping("/sessions/{sessionId}/enrollments")`로 바꾼다. 최종 경로는 같다.
  - 신규 `@GetMapping("/enrollments/{enrollmentId}") public EnrollmentResponse getEnrollment(@PathVariable Long enrollmentId, @Parameter(in = HEADER, ...) @RequestHeader("X-Employee-Id") Long employeeId)`
    - `@Operation(summary = "수강 신청 조회", description = "본인 신청 하나를 조회한다. 대기 중이면 현재 대기 순번을 준다 (D-04, D-36).")`
    - `@ApiResponse` 200, 400, 404(ProblemDetail)
    - `TODO(NFR-03)` 주석은 신청 메서드와 같은 문구로 단다.
  - 신청 메서드
    - description: "정원이 남으면 확정(CONFIRMED), 정원이 찼고 대기 상한 안이면 대기(WAITING)로 등록하고 대기 순번(waitingNumber)을 준다 (D-05, D-35)."
    - 201 설명: "신청됨(확정 또는 대기)"
    - 409 설명의 `SESSION_FULL(정원 참)`을 `WAITLIST_FULL(정원과 대기 모두 참)`으로 바꾼다.
- `enrollment/package-info.java`: FR-05 범위(대기 등록, 순번 계산 D-34) 한 줄을 추가한다.

**테스트**
- `enrollment/EnrollmentServiceTest.java`에 추가
  - `get_waiting_returnsCurrentNumber`: 대기 2명을 만들고 2번째의 순번이 2인지 본다. 1번째를 `UPDATE enrollment SET status='CANCELLED' WHERE id=?`(네이티브)로 바꾼 뒤 다시 조회하면 1이어야 한다(D-04).
  - `get_confirmed_returnsNullNumber`
  - `get_otherEmployee_throwsNotFound`
  - `get_unknown_throwsNotFound`
- `enrollment/EnrollmentControllerTest.java`
  - 바꾼다: `applyEnrollment_sessionFull_returns409WithCode`를 `applyEnrollment_waitlistFull_returns409WithCode`로 바꾸고 `$.code == "WAITLIST_FULL"`을 확인한다.
  - 추가: `applyEnrollment_waiting_returns201WithWaitingNumber`(`$.status == "WAITING"`, `$.waitingNumber == 1`)
  - 추가: `applyEnrollment_confirmed_waitingNumberIsNull`(`$.waitingNumber`가 null)
  - 추가: `getEnrollment_returns200`. 서비스 인자 `(enrollmentId, employeeId)`는 `ArgumentCaptor`나 `verify`로 확인한다.
  - 추가: `getEnrollment_withoutEmployeeHeader_returns400`
  - 추가: `getEnrollment_notFound_returns404ProblemDetail`(content-type `application/problem+json`)

**완료 확인:** `./gradlew spotlessApply test --tests "*Enrollment*"`. 단, 동시성 테스트는 작업 4에서 고치므로 여기서는 `--tests "*EnrollmentServiceTest" --tests "*EnrollmentControllerTest" --tests "*EnrollmentRepositoryTest"`로 한정한다.

---

## 작업 4. 동시성 테스트 갱신 (NFR-01)
**변경 파일:** `src/test/java/com/example/eduhub/enrollment/EnrollmentConcurrencyTest.java`
- `apply_100EmployeesForLastSeat_onlyOneConfirmed`(정원 1, 상한 0)
  - 성공 1, `WAITLIST_FULL` 99, DB CONFIRMED 1, WAITING 0.
- `apply_50EmployeesForFiveSeats_exactlyFiveConfirmed`(정원 5, 상한 2)
  - 메서드 이름을 `apply_50EmployeesForFiveSeats_fiveConfirmedTwoWaiting`으로 바꾼다.
  - 성공 7(확정 5 + 대기 2), `WAITLIST_FULL` 43, DB CONFIRMED 5, WAITING 2.
- 신규 `apply_100EmployeesForTenSeats_tenConfirmedFiveWaiting`(정원 10, 상한 5)
  - 성공 15, `WAITLIST_FULL` 85, DB CONFIRMED 10, WAITING 5.
  - 성공 응답의 `waitingNumber`를 모아 `{1,2,3,4,5}`와 같은지 본다(중복·누락 없음).
  - 성공 결과를 담도록 결과 수집 구조(`outcome`)에 응답 목록을 추가한다.
- `apply_sameEmployeeConcurrently_onlyOneSucceeds`는 그대로 둔다.
- DB 상태별 개수는 `JdbcTemplate`로 센다. 정리(`@AfterEach`)는 기존 방식(enrollment → session → course)을 그대로 쓴다.

**완료 확인:** `./gradlew test --tests "*EnrollmentConcurrencyTest"`를 3회 연속 통과해야 한다.

---

## 작업 5. 정원 축소 검사 상위 서비스 (D-12, D-37)
**변경 파일**
- `enrollment/EnrollmentService.java`
  - `@Transactional(readOnly = true)`는 붙이지 않는다. 호출자 트랜잭션에 참여해야 하므로 기본 `@Transactional`을 쓴다.
  - `public long countActive(Long sessionId, EnrollmentStatus status)`: `countBySessionIdAndStatus`에 위임한다.
  - Javadoc: "수량 판단용. 호출자가 회차 행 락을 잡은 뒤 같은 트랜잭션에서 부른다(NFR-01, D-37)."
- 신규 `facade/FacadeErrorCode.java`
  - `CAPACITY_TOO_SMALL`
  - `capacityTooSmall(Long sessionId, long confirmed, long waiting, int newCapacity)`가 `ConflictException`을 만든다.
  - 메시지 예: `"정원을 줄일 수 없습니다. 확정 3명, 대기 3명 / 새 정원 4명, 새 대기 상한 2명. id=10"`
- 신규 `facade/SessionAdminFacade.java`: `@Service @Transactional`. 생성자 인자는 `CourseSessionRepository`, `CourseAdminService`, `EnrollmentService`.
  - `public SessionResponse updateSession(Long sessionId, SessionRequest request)`
    1. `findByIdForUpdate(sessionId)`, 없으면 `SessionNotFoundException`.
    2. `!session.isEnded() && request.capacity() < session.getCapacity()`일 때만 확정·대기 수를 `countActive`로 센다. `confirmed > newCap || waiting > WaitingPolicy.limitOf(newCap)`이면 `capacityTooSmall`.
    3. `return courseAdminService.updateSession(sessionId, request);`
    4. 3번 앞뒤에 `// FR-06: 정원 증가 시 D-11 승급을 여기서 호출한다` 주석을 단다.
  - Javadoc: D-12, D-21, D-37, `@throws`(404, 409 종료 회차, 409 `CAPACITY_TOO_SMALL`, 400 과거 시작일).
- 신규 `facade/SessionAdminController.java`
  - `@Tag(name = "CourseAdmin", description = "관리자 과정·회차 등록, 수정, 종료")`로 기존과 문구까지 같게 한다.
  - `@RestController @RequestMapping("/api/v1/admin")`
  - 클래스 수준 400·404·409 `@ApiResponse`는 `CourseAdminController`에서 그대로 복사한다. 409 설명에 "정원 축소 불가(code CAPACITY_TOO_SMALL, D-12)"를 덧붙인다.
  - `@PutMapping("/sessions/{sessionId}") public SessionResponse updateSession(@PathVariable Long sessionId, @Valid @RequestBody SessionRequest request)`
    - 메서드 이름 `updateSession`을 유지해 operationId를 지킨다.
    - `@Operation` description에 "정원을 줄이면 확정 수와 대기 수가 새 정원·새 대기 상한 안이어야 한다 (D-12)"를 추가한다.
  - Javadoc: 회차 수정은 신청 수를 알아야 해서 facade에 둔다(D-37).
- `course/CourseAdminController.java`: `updateSession` 메서드와 쓰지 않게 된 import만 지운다. 클래스 Javadoc에 "회차 수정은 facade `SessionAdminController`(D-37)"를 한 줄 추가한다.
- `course/CourseAdminService.java`: `updateSession`의 `TODO(3주차, D-28)` 주석을 `// D-12 검사는 facade.SessionAdminFacade(D-37), D-11 승급은 FR-06`으로 바꾼다. 메서드 Javadoc의 "신청이 아직 없으므로 D-11·D-12는 할 일이 없다 (D-28)"도 같은 내용으로 고친다. 코드 로직은 바꾸지 않는다.
- `facade/package-info.java`: 정원 변경 상위 서비스(D-12, D-37) 한 줄을 추가한다.

**테스트**
- 신규 `facade/SessionAdminFacadeTest.java`
  - `@DataJpaTest`, `replace = NONE`, `@ActiveProfiles("test")`
  - `@Import({SessionAdminFacade.class, CourseAdminService.class, EnrollmentService.class, FixedClockConfig})`. `CourseAdminService`의 생성자 의존성을 확인해 필요한 빈을 더 Import한다.
  - 신청 행은 `EnrollmentService.apply`나 네이티브 INSERT로 만든다.
  - 시나리오:
    - `updateSession_shrinkBelowConfirmed_throwsCapacityTooSmall`: 정원 3, 확정 3 → 정원 2.
    - `updateSession_shrinkWaitingOverNewLimit_throwsCapacityTooSmall`: 정원 6, 확정 3·대기 3(네이티브 INSERT) → 정원 4. 대기 3 > 2라 거부.
    - `updateSession_shrinkWithinLimits_succeeds`: 확정 2·대기 0, 정원 4 → 2(경계값) 성공. DB의 capacity가 2인지 확인한다.
    - `updateSession_increase_skipsCheck`: 정원 6 → 10 성공.
    - `updateSession_endedSession_throwsEndedConflict`: 종료 회차 + 축소 요청. code가 `CAPACITY_TOO_SMALL`이 아닌 기존 종료 409여야 한다(`getCode()`가 null).
    - `updateSession_unknown_throwsNotFound`
- 신규 `facade/SessionAdminControllerTest.java`(`@WebMvcTest(SessionAdminController.class)`, `@MockitoBean SessionAdminFacade`)
  - `CourseAdminControllerTest.updateSession_notFound_returns404`를 옮긴다.
  - 추가: `updateSession_returns200`
  - 추가: `updateSession_invalidBody_returns400`(정원 0 등 `@Valid` 위반)
  - 추가: `updateSession_capacityTooSmall_returns409WithCode`
- `course/CourseAdminControllerTest.java`: `updateSession_notFound_returns404`를 지운다.
- `course/CourseAdminServiceTest.java`: `updateSession_*`는 서비스 메서드가 그대로이므로 수정하지 않는다.

**완료 확인:** `./gradlew spotlessApply check` 전체 통과. 추가로 `grep -rn "import com.example.eduhub.\(enrollment\|facade\)" src/main/java/com/example/eduhub/course`의 결과가 비어 있어야 한다(D-21).

---

## 작업 5b. 409 `code`를 OpenAPI 스키마에 넣기 (FR-04 critical-reviewer 경고 2 이관, 2026-11-12 추가)
지금은 409 응답 스키마가 `ProblemDetail`이라 `code`가 생성 클라이언트 타입에 없다(`properties` 맵 안에만 있음).

**변경 파일**
- 신규 `common/error/CodedProblemDetail.java`: 문서 전용 record `(String type, String title, int status, String detail, String instance, String code)`.
  - 실제 응답은 계속 `ProblemDetail`(GlobalExceptionHandler)이 만든다. 이 타입은 `@Content(schema = @Schema(implementation = ...))`에만 쓴다.
  - `code`에는 `@Schema(nullable = true, description = "409 사유 코드. 값은 각 API 설명 참고")`를 붙인다.
  - Javadoc에 "응답 생성에 쓰지 않는다, 필드는 ProblemDetail JSON과 같다"를 적는다.
- `enrollment/EnrollmentController.java`: 신청 API의 409 `@ApiResponse` 스키마를 `CodedProblemDetail`로 바꾼다.
- `facade/SessionAdminController.java`: 회차 수정의 409 스키마를 `CodedProblemDetail`로 바꾼다. 클래스 수준 409는 두지 않고 메서드 수준 409 `@ApiResponse`만 둔다(구현 중 클래스 수준 409가 함께 있으면 `ProblemDetail`로 문서화되는 것을 확인함).
- 다른 API의 409(`CourseAdminController`)는 code가 없으므로 그대로 둔다.

**테스트:** 신규 `common/error/OpenApiCodedProblemTest.java`
- `@SpringBootTest(webEnvironment = MOCK)` + `@AutoConfigureMockMvc`로 `/v3/api-docs`를 받는다.
- `components.schemas.CodedProblemDetail.properties.code`가 있어야 한다.
- 신청 API 409의 `$ref`가 `CodedProblemDetail`이어야 한다.
- 실제 409 JSON 키(`EnrollmentControllerTest`)가 스키마 필드와 같은지는 작업 3 테스트가 이미 확인한다.

**완료 확인:** `./gradlew spotlessApply test --tests "*OpenApiCodedProblemTest"`. 작업 6 diff에 `CodedProblemDetail` 타입(`code?: string | null`)이 생겨야 한다.

---

## 작업 6. 프론트 API 클라이언트 재생성
**변경 파일:** `frontend/packages/api-client/src/**` (생성 코드만, 직접 고치지 않는다)

**절차**
1. 다른 8080 서버가 떠 있으면 먼저 내린다.
2. `backend`에서 `bootRun`을 실행한다.
3. `frontend`에서 `npm run generate:api`를 실행한다.

**확인**
- `git diff frontend/packages/api-client`
  - 바뀌지 않아야 하는 것: `CourseAdminApi.updateSession` 시그니처, `SessionResponse`, `CourseDetailResponse`.
  - 새로 생기거나 바뀌는 것: `EnrollmentApi.getEnrollment`, `EnrollmentResponse.waitingNumber`, `CodedProblemDetail` 타입뿐이어야 한다.
- `frontend`에서 `npm test`와 `npx tsc -b apps/course-mfe`를 실행한다.

**완료 확인:** 프론트 테스트·타입 검사 통과, 생성 코드 diff를 보고에 첨부한다.

---

## 작업 순서
```
1 → 2 → 3 → 4
    └→ 5 (2 이후 가능. 3과 EnrollmentService.java가 겹치므로 3 다음에 한다)
3·5 → 5b → 6
```
- 한 세션에서 1→2→3→4→5→5b→6 순서로 진행한다.
- 브랜치: 개발자 지시로 FR-04 머지를 기다리지 않고 `feature/fr-04-enroll`(`4914d85`) 위에서 `feature/fr-05-waitlist`를 만들었다. PR #11이 바뀌면 rebase한다.
- 각 작업이 끝나면 reviewer가 검토한다. 작업 6 다음에 critical-reviewer에게 설계명세, 전체 diff, 1차 검토 결과를 넘긴다.

## 위험 영역 (critical-reviewer 중점)
1. **락 안 판단**
   - `decideStatus`의 확정 수·대기 수 집계가 `findByIdForUpdate` 뒤, 같은 트랜잭션 안에서 실행되는지 본다.
   - `SessionAdminFacade`가 D-12 검사 전에 락을 잡는지 본다.
   - `EnrollmentService.countActive`가 `readOnly` 별도 트랜잭션으로 분리되지 않는지 본다.
2. **순번 정확성(D-34)**
   - `countWaitingAhead`의 조건이 `(applied_at, id)` 사전식 비교와 정확히 같은지 본다. 같은 시각 처리가 핵심이다.
   - `DATETIME2(6)` 정밀도와 `LocalDateTime` 비교가 맞는지 확인한다(나노초가 잘리면 같은 시각 판정이 달라질 수 있음). 고정 Clock 테스트와 실제 Clock 동시성 테스트로 확인한다.
3. **대기 상한 경계(D-05)**
   - 정원 1(상한 0), 홀수 정원의 내림을 확인한다.
   - 상한을 "현재 정원" 기준으로 계산하는지 본다.
4. **API 계약 회귀**
   - `EnrollmentController`의 클래스 매핑을 바꿔도 신청 경로·operationId(`applyEnrollment`)가 그대로인지 본다.
   - `updateSession` 이동 후 tag(`CourseAdmin`)·operationId가 그대로인지 작업 6 diff로 확인한다.
   - `SESSION_FULL`이 코드·문서·OpenAPI 설명에 남아 있지 않은지 grep한다.
5. **본인 확인(NFR-03, D-36):** 타인 신청과 없는 신청이 같은 404·같은 메시지인지 본다. 응답으로 존재가 드러나면 안 된다.
6. **오류 우선순위:** 종료 회차 수정이 `CAPACITY_TOO_SMALL`보다 먼저 판정되는지 본다.
7. **의존 방향:** `course`에 `enrollment`·`facade` import가 없고, `enrollment`에 `facade` import가 없는지 확인한다(D-21, D-33).
8. **FR-06 전 공백:** 정원 증가 시 승급이 없다는 점이 `SessionAdminFacade`에 주석으로 남아 있는지 본다(설계명세 위험 항목).
