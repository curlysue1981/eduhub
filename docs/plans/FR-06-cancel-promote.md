# FR-06 신청 취소와 대기 자동 승급 — 구현계획

**상태:** 개발자 승인 2026-11-12. FR-05 구현이 들어온 뒤 시작한다.

- 설계명세: [docs/design/FR-06-cancel-promote.md](../design/FR-06-cancel-promote.md)
- 관련 결정: D-01~D-03, D-06, D-08, D-11, D-21, D-34, D-37, D-40~D-43, NFR-01, NFR-03
- 브랜치: FR-05가 머지된 브랜치에서 시작한다(아래 "시작 조건").
- 진행 방식(CLAUDE.md 개발 진행 절차):
  - 작업 하나마다 implementer가 구현하고 reviewer가 검토한다. 심각·경고 지적은 최대 2회 고친다.
  - 모든 작업이 끝나면 critical-reviewer가 설계명세, 전체 diff, 1차 검토 결과를 본다.

## 시작 조건 (FR-05 선행)
FR-05([설계](../design/FR-05-waitlist.md), [계획](FR-05-waitlist.md))의 구현이 이 브랜치에 들어와 있어야 한다. 시작 전에 다음이 있는지 `grep`으로 확인하고, 이름이 다르면 이 계획의 이름을 실제 이름으로 바꿔 읽는다.
- `Enrollment.waitlist(...)`
- `WaitingPolicy.limitOf(int)`
- `EnrollmentNotFoundException`
- `EnrollmentService.countActive(Long, EnrollmentStatus)`
- `facade/SessionAdminFacade.updateSession`과 그 안의 `// FR-06: D-11` 주석
- `EnrollmentErrorCode.WAITLIST_FULL`
- `EnrollmentController`의 `getEnrollment`(`GET /api/v1/enrollments/{id}`)

하나라도 없으면 시작하지 말고 개발자에게 보고한다.

## 공통 규칙 (모든 작업)
- **명령 실행 위치:** `backend/`. 이 PC는 `JAVA_HOME`이 JDK 8이므로 Git Bash 기준 앞에 `JAVA_HOME="$USERPROFILE/.jdks/azul-21.0.13.0.3"`를 붙인다.
- **완료 명령:** `./gradlew spotlessApply check`. 작업 중에는 `--tests`로 해당 클래스만 돌려도 되지만, 마지막에는 `check` 전체를 통과해야 한다.
- **코드 규칙:** `.claude/skills/eduhub-api/SKILL.md`를 따른다.
  - 생성자 주입, 정적 팩터리, setter 없음
  - Javadoc에 FR·D-xx와 `@throws`를 적는다
  - 테스트 메서드 이름은 `{메서드}_{조건}_{기대}`
  - 공유 DB이므로 테스트마다 고유 값을 쓴다
- **테스트 데이터:**
  - 대기 행은 `Enrollment.waitlist(sessionId, employeeId, appliedAt)`로 만든다. 순서 테스트는 `appliedAt`을 명시해 정한다.
  - 수료(COMPLETED) 행만 네이티브 INSERT로 넣는다. 수료 전이 메서드는 FR-08에서 만든다.
- **범위:** 작업에 적힌 파일만 바꾼다. 다른 파일을 바꿔야 하면 멈추고 보고한다.
- **스키마:** 바꾸지 않는다(D-42). 새 Flyway 파일을 만들지 않는다.

---

## 작업 1. 엔티티 상태 전이와 저장소 조회
**변경 파일**
- `enrollment/Enrollment.java`
  - `public void cancel()`
    - CONFIRMED·WAITING이면 CANCELLED로 바꾼다.
    - 아니면 `IllegalStateException("취소할 수 없는 상태입니다. id=…, status=…")`.
    - Javadoc: D-01.
  - `public void promote()`
    - WAITING이면 CONFIRMED로 바꾼다.
    - 아니면 `IllegalStateException`.
    - `appliedAt`은 그대로 둔다.
    - Javadoc: D-06.
  - 클래스 Javadoc의 "취소 등 상태 전이는 FR-06 이후에 추가한다" 문장을 지금 상태에 맞게 고친다.
- `enrollment/EnrollmentRepository.java`
  - `@Query("select e.sessionId from Enrollment e where e.id = :id") Optional<Long> findSessionIdById(@Param("id") Long id)`
    - Javadoc: "락 전에 엔티티를 영속성 컨텍스트에 올리지 않으려고 회차 ID만 읽는다 (NFR-01)."
  - `List<Enrollment> findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(Long sessionId, EnrollmentStatus status, Pageable pageable)`
    - Javadoc: "대기 순서 D-34·D-40. 회차 락 안에서만 호출한다."

**테스트**
- 신규 `enrollment/EnrollmentTest.java` (단위 테스트, 스프링 없음)
  - `cancel_confirmed_becomesCancelled`
  - `cancel_waiting_becomesCancelled`
  - `cancel_cancelled_throwsIllegalState`
  - `promote_waiting_becomesConfirmed_keepsAppliedAt`
  - `promote_confirmed_throwsIllegalState`
  - COMPLETED 상태 검사는 엔티티 단위로 만들 수 없다. 작업 2의 서비스 테스트(네이티브 INSERT)에서 다룬다.
- `enrollment/EnrollmentRepositoryTest.java`에 추가
  - `findSessionIdById_returnsSessionIdOnly`. 없는 ID면 `Optional.empty()`.
  - `findBySessionIdAndStatusOrderByAppliedAtAscIdAsc_ordersByAppliedAtThenId`: `appliedAt`이 같은 두 행과 이른 한 행을 넣고 `PageRequest.of(0, 2)`로 앞의 2개를 확인한다.
  - 영속 상태에서 `cancel()` 후 `saveAndFlush`가 유일 인덱스와 CHECK 제약을 통과하는지 확인한다(`cancel_thenSaveAndFlush_persistsCancelled`).

**완료 확인:** `./gradlew spotlessApply test --tests "*EnrollmentTest" --tests "*EnrollmentRepositoryTest"`

---

## 작업 2. 취소·승급 서비스
**변경 파일**
- `enrollment/EnrollmentErrorCode.java`
  - `NOT_CANCELLABLE`("취소할 수 없는 신청입니다", D-01)와 `notCancellable(Long enrollmentId)`
  - `CANCEL_PERIOD_OVER`("취소 기간이 지났습니다", D-02)와 `cancelPeriodOver(Long enrollmentId)`
- `enrollment/EnrollmentService.java`
  - SLF4J `Logger`를 추가한다.
  - `@Transactional public EnrollmentResponse cancel(Long enrollmentId, Long employeeId)`
    - 설계명세 "취소" 1~9단계 순서 그대로 구현한다.
    - 4단계(본인 아님)는 1단계(없음)와 같은 `EnrollmentNotFoundException(enrollmentId)`를 던진다(D-41).
    - 7단계는 `enrollment.cancel()` 뒤 `enrollmentRepository.flush()`다.
    - 8단계는 취소 전 상태가 CONFIRMED일 때만 `promoteWaiting(sessionId)`를 부른다.
  - `@Transactional public int promoteWaiting(Long sessionId)`
    - 설계명세 "승급" 1~6단계를 그대로 구현한다.
    - Javadoc에 "취소(FR-06)와 정원 증가(D-11, `SessionAdminFacade`)가 같이 쓴다. 호출자 트랜잭션에 참여한다"를 적는다.
    - 승급 로그 형식: `log.info("대기 승급 enrollmentId={} sessionId={} employeeId={}", …)`. 같은 줄에 `// TODO(FR-09): 알림 DB 기록`을 남긴다.
  - **주의:** `cancel`이 `promoteWaiting`을 클래스 내부에서 호출해 프록시를 우회해도 된다. 이미 `cancel`의 트랜잭션 안이고, `promoteWaiting`의 락 재요청은 같은 트랜잭션에서 그대로 지나가기 때문이다. Javadoc에 이 이유를 적는다.
- `enrollment/package-info.java`: FR-06 줄을 추가한다. "취소·승급도 회차 행 락 안에서 한다. 승급 순서는 D-34."

**테스트:** `enrollment/EnrollmentServiceTest.java`에 추가 (고정 Clock 2026-11-12)
- `cancel_confirmedWithoutWaiting_cancels`
- `cancel_confirmed_promotesEarliestWaiting`: 대기 2명 중 이른 쪽만 CONFIRMED, 나머지는 WAITING
- `cancel_confirmed_sameAppliedAt_promotesLowerId`
- `cancel_waiting_doesNotPromote`: 확정 수 그대로, 남은 대기의 순번이 당겨지는지 `countWaitingAhead`로 확인 (D-04)
- `cancel_registrationClosed_cancelsWithoutPromotion` (D-08)
- `cancel_ended_cancelsWithoutPromotion` (D-08)
- `cancel_startsToday_throwsCancelPeriodOver`
- `cancel_startsTomorrow_cancels`
- `cancel_otherEmployee_throwsNotFound_andKeepsStatus` (D-41)
- `cancel_unknown_throwsNotFound`
- `cancel_alreadyCancelled_throwsNotCancellable`
- `cancel_completed_throwsNotCancellable`: COMPLETED 행은 네이티브 INSERT
- `cancel_thenApplyAgain_confirms` (D-03)
- `promoteWaiting_fillsUpToCapacity`: 정원 3, 확정 1, 대기 3 → 2명 승급, 반환값 2
- `promoteWaiting_noVacancy_returnsZero`
- 409 검증은 예외 타입과 `getCode()`를 함께 확인한다.
- 마감·종료 상태를 만들 때는 `CourseSession.closeRegistration()`·`end()`를 쓴다.
  - 확정·대기 행을 먼저 넣고 상태를 바꾼다.
  - 마감 뒤에는 `apply`가 막히므로 행은 `Enrollment.confirm`/`waitlist`로 직접 저장한다.

**완료 확인:** `./gradlew spotlessApply test --tests "*EnrollmentServiceTest" --tests "*EnrollmentRepositoryTest"`

---

## 작업 3. 취소 API (Controller·OpenAPI)
**변경 파일**
- `enrollment/EnrollmentController.java`
  - `@PostMapping("/api/v1/enrollments/{enrollmentId}/cancel") public EnrollmentResponse cancelEnrollment(@PathVariable Long enrollmentId, @RequestHeader("X-Employee-Id") Long employeeId)` (200)
    - 클래스 수준 `@RequestMapping`이 `/api/v1/sessions`면 메서드 수준 전체 경로로 옮긴다. FR-05의 `getEnrollment`가 이미 그렇게 했으면 그 방식을 따른다.
    - 신청 경로 `POST /api/v1/sessions/{sessionId}/enrollments`와 조회 경로는 바뀌면 안 된다.
  - 메서드 위에 `// TODO(NFR-03): D-16 인증 구현 시 X-Employee-Id 대신 로그인 사용자로 바꾼다 (D-32)`를 남긴다.
  - `@Operation(summary = "수강 신청 취소", description = "본인의 확정·대기 신청을 취소한다(D-01). 회차 시작일 전날까지 가능(D-02). 확정을 취소하면 모집 중 회차에서 대기 1순위가 자동 확정된다(D-06, D-08).")`
  - `@ApiResponse`
    - 200
    - 400(헤더)
    - 404("신청이 없거나 본인 신청이 아님")
    - 409("code: NOT_CANCELLABLE(이미 취소·수료), CANCEL_PERIOD_OVER(취소 기간 지남)")
    - 400·404·409는 `application/problem+json` + `ProblemDetail` 스키마

**테스트:** `enrollment/EnrollmentControllerTest.java`에 추가
- `cancelEnrollment_returns200WithCancelledBody`: `status == "CANCELLED"`, `waitingNumber`가 null 또는 없음. 서비스 인자를 `ArgumentCaptor`로 확인한다.
- `cancelEnrollment_withoutEmployeeHeader_returns400`
- `cancelEnrollment_notFound_returns404ProblemDetail`
- `cancelEnrollment_notCancellable_returns409WithCode`
- `cancelEnrollment_periodOver_returns409WithCode`
- 기존 신청·조회 테스트가 경로 변경 없이 통과해야 한다.

**완료 확인**
- `./gradlew spotlessApply test --tests "*EnrollmentControllerTest"`
- `bootRun` 후 `/v3/api-docs`에 `/api/v1/enrollments/{enrollmentId}/cancel`(operationId `cancelEnrollment`)이 있는지 curl로 확인한다.

---

## 작업 4. 정원 증가 시 승급과 회차 수정 응답 (D-11, D-43)
**변경 파일**
- `facade/SessionAdminFacade.java` (FR-05가 만든 클래스)
  - `// FR-06: D-11` 자리, 즉 `courseAdminService.updateSession(...)` 호출 뒤에 다음을 넣는다.
    - `enrollmentService.promoteWaiting(sessionId)`
    - `long confirmed = enrollmentService.countActive(sessionId, CONFIRMED)`
    - `response.withRemainingSeats((int) Math.max(0, response.capacity() - confirmed))`
  - Javadoc에 D-11, D-43과 "D-12 검사(FR-05) → 수정 → 승급 → 남은 자리" 순서를 적는다.
- `facade/SessionAdminController.java`: 회차 수정 `@Operation` description에 "정원을 늘리면 모집 중 회차에서 대기자를 순서대로 자동 승급한다(D-11)"를 더한다. 경로, tag, operationId는 바꾸지 않는다.
- `course/CourseAdminService.java`: `updateSession` 주석의 "D-11 승급은 FR-06"을 "`SessionAdminFacade`가 D-11 승급(D-43)"으로 바꾼다. 코드는 바꾸지 않는다.
- `course/SessionResponse.java`: 바꾸지 않는다. `withRemainingSeats`는 FR-04에서 이미 있다.

**테스트**
- `facade/SessionAdminFacadeTest.java`(FR-05 클래스)에 추가
  - `updateSession_increaseCapacity_promotesWaitingInOrder`: 정원 4, 확정 4, 대기 2 → 정원 6. 둘 다 승급하고 `remainingSeats` 0.
  - `updateSession_increaseCapacityPartially_promotesFirstOnly`: 정원 4, 확정 4, 대기 2 → 정원 5. 앞 1명만 승급한다.
  - `updateSession_increaseCapacityClosedRegistration_doesNotPromote`: `remainingSeats` = 새 정원 − 확정 (D-08 기준)
  - `updateSession_placeOnly_returnsRemainingSeats`: 정원 그대로, `remainingSeats` = 정원 − 확정
  - FR-05의 D-12 테스트가 그대로 통과해야 한다.
- `facade/SessionAdminControllerTest.java`: `updateSession_returnsRemainingSeatsFromFacade` 하나를 추가한다(서비스 목).

**완료 확인:** `./gradlew spotlessApply test --tests "*SessionAdmin*" --tests "*CourseAdmin*"`

---

## 작업 5. 동시성 테스트 (NFR-01)
**변경 파일**
- 신규 `src/test/java/com/example/eduhub/enrollment/EnrollmentCancelConcurrencyTest.java`
  - FR-04 `EnrollmentConcurrencyTest`와 같은 구조로 만든다.
    - `@SpringBootTest`(웹 NONE), 클래스 `@Transactional` 없음
    - `TransactionTemplate`으로 준비 데이터를 커밋한다.
    - `ExecutorService`(32), `CountDownLatch ready/start`, 결과는 `ConcurrentHashMap`으로 센다.
    - `@AfterEach`에서 `JdbcTemplate`으로 enrollment → course_session → course를 삭제한다.
    - `awaitTermination(60s)`. 넘으면 실패시킨다.
  - 반복되는 준비·실행 코드가 FR-04 테스트와 많이 겹치면 `enrollment` 테스트 패키지에 `ConcurrencyTestSupport` 헬퍼로 뽑는다. 이때 FR-04 테스트도 그 헬퍼를 쓰게 바꿔도 된다. 바꾸면 reviewer에게 알린다.
  - 시나리오(설계명세 그대로):
    - `cancelAndApply_concurrently_waitingPromotedBeforeNewcomers`: 정원 4(상한 2), 확정 4(A 포함), 대기 W1·W2. A 취소와 신규 20명 신청을 동시에 실행한다.
      - 확정 4이고 W1을 포함한다.
      - 신규 신청자 중 확정 0.
      - 대기 ≤ 2.
    - `cancel_sameEnrollmentTenTimes_onlyOneSucceeds`: 성공 1, `NOT_CANCELLABLE` 9. CONFIRMED 수 = 정원, 승급 1건(W1).
    - `cancel_allConfirmedConcurrently_promotesAllWaiting`: 정원 4, 확정 4, 대기 2를 모두 취소한다. 최종 확정 2(W1, W2), 대기 0.
    - `increaseCapacityAndApply_concurrently_waitingFirst`: 정원 2, 확정 2, 대기 1(W1). 정원 2→4 수정 1건(`SessionAdminFacade`)과 신규 10명 신청을 동시에 실행한다.
      - 확정 ≤ 4, 대기 ≤ 2.
      - W1은 반드시 CONFIRMED다.

**완료 확인:** `./gradlew test --tests "*EnrollmentCancelConcurrencyTest"`를 3회 연속 통과해야 한다. 결과가 매번 같아야 한다.

---

## 작업 6. 프론트 API 클라이언트 재생성
**변경 파일:** `frontend/packages/api-client/src/**` (생성 코드만, 직접 고치지 않는다)

**절차**
1. 다른 8080 서버가 떠 있으면 먼저 내린다.
2. `backend`에서 `bootRun`을 실행한다.
3. `frontend`에서 `npm run generate:api`를 실행한다.

**확인**
- `git diff frontend/packages/api-client`에서 새로 생기는 것이 `EnrollmentApi.cancelEnrollment`뿐인지 본다.
- `CourseAdminApi.updateSession`과 `SessionResponse`, `EnrollmentResponse` 타입이 바뀌지 않았는지 본다. 설명 문구 변경은 괜찮다.
- `frontend`에서 `npm test`와 `npx tsc -b apps/course-mfe`를 실행한다.

**완료 확인:** 프론트 테스트·타입 검사 통과, 생성 코드 diff를 보고에 첨부한다.

---

## 작업 순서
```
1 → 2 → 3
     └→ 4 (2 이후, 3과 파일이 겹치지 않음)
2·4 → 5
3·4 → 6
```
- 한 세션에서 1→2→3→4→5→6 순서로 한다.
- 각 작업이 끝나면 reviewer가 검토한다. 작업 6 다음에 critical-reviewer에게 설계명세, 전체 diff, 1차 검토 결과를 넘긴다.
- **CLAUDE.md 절차 5:** 작업 2·4·5는 여러 파일·계층에 걸친다. 이 계획 승인이 곧 해당 범위의 승인이다. diff가 1,000줄을 넘으면 그때 다시 보고한다.

## 위험 영역 (critical-reviewer 중점)
1. **락 전 엔티티 로드 금지:**
   - `cancel`이 회차 락 전에 `Enrollment` 엔티티를 읽지 않는지 본다(`findSessionIdById`만 사용).
   - 락 전에 읽으면 동시 이중 취소에서 낡은 WAITING/CONFIRMED를 보고 승급이 두 번 일어날 수 있다.
2. **flush 순서:**
   - 취소 뒤 `flush()` 없이 확정 수를 세면 자동 flush에 기대게 된다. 명시적 `flush()`가 있는지 본다.
   - 정원 증가 경로에서 `promoteWaiting`이 새 정원(같은 영속 엔티티)을 읽는지 본다.
3. **트랜잭션 경계:**
   - `cancel`·`promoteWaiting`·`SessionAdminFacade.updateSession`이 모두 하나의 트랜잭션인지 본다.
   - D-12 거부(FR-05)나 다른 예외가 나면 승급까지 함께 롤백되는지 본다.
4. **D-08 경계:** 마감·종료 회차에서 취소는 되고 승급은 안 되는지, 정원 증가 경로도 같은 조건인지 본다.
5. **D-41 정보 노출:** 남의 신청과 없는 신청의 404 메시지·응답이 같은지 본다. 로그에 다른 사원 정보가 과도하게 남지 않는지도 본다(승급 로그는 사원 ID만).
6. **시간 경계:** `!startDate.isAfter(today)`와 `Clock`이 신청(D-30)과 같은 기준인지 본다.
7. **API 계약 회귀:** 신청·조회·회차 수정의 경로, operationId, tag가 바뀌지 않았는지 본다(작업 6 diff).
8. **의존 방향:** `course`에 `enrollment`·`facade` import가 없는지 본다. `enrollment`에 `facade` import가 없는지도 본다(`grep`).
9. **동시성 테스트 격리:** 공유 DB에 데이터가 남지 않는지, 커넥션 풀(10)보다 많은 스레드에서 타임아웃이 나지 않는지 본다.
