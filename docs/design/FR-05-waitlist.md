# FR-05 대기자 등록과 대기 순번 — 설계명세

## Context
FR-05는 "정원이 차면 대기자로 등록되고 대기 순번을 알려 준다"이다. 관련 결정은 D-04(순번은 신청 순서, 앞 사람이 빠지면 당겨짐), D-05(대기 상한은 정원의 50% 내림, 상한이 차면 거절), D-31(FR-04는 정원이 차면 409, FR-05에서 대기 등록으로 바꿈)이다.

FR-04 구현(브랜치 `feature/fr-04-enroll`)을 출발점으로 한다.
- 신청은 회차 행 비관적 락(`findByIdForUpdate`) 안에서 판단한다.
- 판단 지점은 `EnrollmentService.decideStatus(...)` 한 곳이다.
- 스키마에는 `WAITING` 상태, `applied_at`, `ix_enrollment_session_status (session_id, status, applied_at, id)`가 이미 있다.

**범위**
- 신청 API가 정원이 차면 대기로 등록하고 대기 순번을 돌려준다.
- 신청 단건 조회 API로 현재 대기 순번을 보여 준다.
- 관리자 정원 축소 검사(D-12)를 상위 서비스로 연결한다.

**범위 밖**
- 취소, 자동 승급, 정원 증가 시 승급(D-11): FR-06
- 내 신청 목록: FR-07
- 과정 상세의 대기 현황(D-38)
- 프론트 화면, 인증(D-16)

**관련 NFR**
- NFR-01: 대기 상한도 정원과 같이 회차 행 락 안에서 센다. 100명이 동시에 신청해도 확정 ≤ 정원, 대기 ≤ 상한이어야 한다.
- NFR-02: 순번 계산은 인덱스 범위 집계 쿼리 1회로 한다.
- NFR-03: 단건 조회는 본인 신청만 볼 수 있다(임시 `X-Employee-Id`, D-32).
- NFR-04: 새 API와 응답 필드는 OpenAPI 문서에 올리고 api-client를 다시 생성한다.

**상태:** 개발자 승인 2026-11-12. 구현계획은 [docs/plans/FR-05-waitlist.md](../plans/FR-05-waitlist.md).

## 결정 사항 (docs/requirements.md D-34~D-38)
| ID | 결정 |
|---|---|
| D-34 | 대기 순번은 같은 회차의 WAITING 신청을 `(applied_at, id)` 오름차순으로 세운 위치(1부터)다. 저장하지 않고 조회할 때 계산한다(D-04). `applied_at`이 같으면 `id`가 작은 쪽이 앞이다 |
| D-35 | 새 신청은 확정 수 < 정원이면 확정, 아니면 대기 수 < 대기 상한(`floor(정원 / 2)`, 현재 정원 기준)이면 대기, 둘 다 차면 409 `WAITLIST_FULL`로 거절한다. FR-04의 `SESSION_FULL` 코드는 없앤다 |
| D-36 | 신청 단건 조회 `GET /api/v1/enrollments/{id}`를 둔다. 신청자는 `X-Employee-Id`로 받고(D-32), 본인 신청이 아니면 404로 응답해 존재를 드러내지 않는다. 대기 중이면 현재 순번을 함께 준다 |
| D-37 | 관리자 회차 수정의 정원 축소 검사(D-12)는 FR-05에서 `facade`의 상위 서비스로 구현한다. 확정 수 > 새 정원이거나 대기 수 > `floor(새 정원 / 2)`이면 409 `CAPACITY_TOO_SMALL`로 거부한다. 정원 증가 시 승급(D-11)은 FR-06이 같은 상위 서비스에 붙인다 |
| D-38 | FR-05에서는 과정 상세 API에 대기 인원·대기 상한을 넣지 않는다. 과정 상세 응답 계약은 그대로 둔다 |

## API

### 1. 수강 신청 (변경) `POST /api/v1/sessions/{sessionId}/enrollments`
- 경로, 헤더, 본문, operationId(`applyEnrollment`)는 FR-04 그대로다.
- **201:** `EnrollmentResponse { id, sessionId, employeeId, status, appliedAt, waitingNumber }`
  - `status`: `CONFIRMED` 또는 `WAITING`.
  - `waitingNumber`: 새 필드(`Integer`, nullable). WAITING이면 순번(1부터), 아니면 `null`.
  - 대기 등록도 201이다. 신청 행이 새로 생기기 때문이다.

**오류** (FR-04와 같고, `SESSION_FULL`만 `WAITLIST_FULL`로 바뀐다)

| 상태 | code | 조건 |
|---|---|---|
| 400 | — | 헤더가 없거나 숫자가 아님 |
| 404 | — | 회차 없음 |
| 409 | `SESSION_NOT_RECRUITING` | 모집 중이 아님 |
| 409 | `ENROLLMENT_PERIOD_OVER` | 시작일 ≤ 오늘 (D-30) |
| 409 | `ALREADY_ENROLLED` | 같은 회차에 CONFIRMED·WAITING 신청이 있음 (D-03) |
| 409 | `WAITLIST_FULL` | 확정 수 ≥ 정원이고 대기 수 ≥ 대기 상한 (D-05, D-35). 정원 1명이면 대기 상한 0이라 바로 이 오류 |

### 2. 신청 단건 조회 (신규) `GET /api/v1/enrollments/{enrollmentId}`
- **컨트롤러:** `EnrollmentController`에 메서드를 추가한다. 클래스의 `@RequestMapping("/api/v1/sessions")`는 신청 API 전용이므로, 단건 조회는 메서드에 전체 경로를 쓰도록 클래스 매핑을 `/api/v1`로 바꾼다. 신청 API 경로는 그대로 유지된다.
- **operationId:** `getEnrollment`, tag `Enrollment`
- **헤더:** `X-Employee-Id: <long>` (임시, D-32). `TODO(NFR-03)`를 남긴다.
- **200:** `EnrollmentResponse`. 대기 중이면 `waitingNumber`는 **지금 시점의** 순번이다. 앞 사람이 빠지면 당겨진 값이 나온다(D-04).
- **오류**

| 상태 | 조건 |
|---|---|
| 400 | 헤더가 없거나 숫자가 아님 |
| 404 | 신청이 없거나 본인 신청이 아님 (D-36, `EnrollmentNotFoundException` 신규) |

- 락을 걸지 않는 읽기 전용 조회다. 동시에 승급이 일어나면 바로 직전 커밋 기준 순번이 보일 수 있다. 조회 결과로 상태를 바꾸지 않으므로 문제없다.

### 3. 관리자 회차 수정 (위치 이동 + 검사 추가) `PUT /api/v1/admin/sessions/{sessionId}`
- 경로, 요청·응답, tag(`CourseAdmin`), operationId(`updateSession`)는 그대로 둔다. 생성 클라이언트 `CourseAdminApi.updateSession`이 바뀌지 않아야 한다.
- course는 enrollment를 볼 수 없으므로(D-21) 이 엔드포인트를 `facade`로 옮긴다. FR-04에서 과정 상세를 옮긴 방식과 같다.
- **추가 오류:** 409 `CAPACITY_TOO_SMALL` (D-12, D-37). 관리자 화면은 이미 ProblemDetail의 `detail`을 보여 주므로 프론트는 바꾸지 않는다. `detail` 문구에는 확정 수·대기 수와 새 정원·새 상한을 넣는다.

## 스키마
변경 없음. V2의 `WAITING` 상태와 `ix_enrollment_session_status (session_id, status, applied_at, id)`를 그대로 쓴다. 새 마이그레이션은 없다.

## 패키지와 클래스

### `enrollment`
- **`Enrollment`:** `static Enrollment waitlist(Long sessionId, Long employeeId, LocalDateTime appliedAt)`을 추가한다. 내부 생성자는 `confirm`과 공유한다.
- **`EnrollmentRepository`:** 다음 메서드를 추가한다.
  - `long countWaitingAhead(Long sessionId, LocalDateTime appliedAt, Long id)`: `@Query`로 같은 회차의 WAITING 중 `(applied_at < :appliedAt) or (applied_at = :appliedAt and id < :id)`인 행 수를 센다. 인덱스 `ix_enrollment_session_status` 범위 스캔으로 처리된다.
- **`WaitingPolicy` (신규, 패키지 내부 final 클래스):** 규칙을 한 곳에 둔다.
  - `static int limitOf(int capacity)`: `capacity / 2` (D-05, 정수 나눗셈이 곧 내림).
  - FR-06 승급 순서와 FR-07 목록 순번도 이 규칙과 `countWaitingAhead`를 쓴다.
  - D-37 검사에서도 쓰므로 `public`으로 둔다.
- **`EnrollmentResponse`:** 필드 `Integer waitingNumber`를 마지막에 추가한다.
  - `from(Enrollment)`는 `waitingNumber = null`이다.
  - `from(Enrollment, long ahead)`는 WAITING이면 `ahead + 1`, 아니면 null이다.
  - 생성 클라이언트에서 선택 속성(`waitingNumber?: number | null`)이 된다. `@Schema(nullable = true, description = "대기 순번(1부터). 대기가 아니면 null")`을 붙인다.
- **`EnrollmentErrorCode`:**
  - `SESSION_FULL`과 `sessionFull(...)`을 지운다.
  - `WAITLIST_FULL`과 `waitlistFull(Long sessionId)`를 추가한다. 메시지는 "정원과 대기 인원이 모두 찼습니다."
- **`EnrollmentNotFoundException` (신규):** `common.error.NotFoundException`을 상속한다(`SessionNotFoundException`과 같은 방식). 메시지는 "신청을 찾을 수 없습니다. id=..."이고, 본인 것이 아닐 때도 같은 메시지를 쓴다.
- **`EnrollmentService`**
  - `decideStatus(session)`: 반환값으로 신청을 만들도록 바꾼다. 자세한 흐름은 아래 "트랜잭션·동시성"에 있다.
  - `@Transactional(readOnly = true) EnrollmentResponse get(Long enrollmentId, Long employeeId)`: `findById`로 찾는다. 없거나 `employeeId`가 다르면 `EnrollmentNotFoundException`. WAITING이면 `countWaitingAhead`로 순번을 붙인다.
  - `long countActive(Long sessionId, EnrollmentStatus status)`: facade의 D-12 검사용 읽기 메서드다. 호출자가 회차 락을 잡은 뒤에 불러야 한다고 Javadoc에 적는다. 상세 facade(D-33)는 저장소를 직접 쓰지만, 수량 판단은 enrollment 서비스를 거쳐 규칙을 한 곳에 모은다.
- **`EnrollmentController`:** `getEnrollment`를 추가한다. 신청 API 설명에 대기 등록과 `waitingNumber`를 반영한다. 409 설명의 `SESSION_FULL`을 `WAITLIST_FULL`로 바꾼다.

### `facade`
- **`SessionAdminFacade` (신규):** `@Service @Transactional`
  - `SessionResponse updateSession(Long sessionId, SessionRequest request)`가 아래 "정원 변경" 순서로 동작한다.
- **`SessionAdminController` (신규):** `@Tag(name = "CourseAdmin")`, `@RequestMapping("/api/v1/admin")`
  - `@PutMapping("/sessions/{sessionId}") updateSession(...)`
  - 기존 `@Operation`·`@ApiResponse`를 옮기고 409 설명에 `CAPACITY_TOO_SMALL`을 더한다.
  - `CourseAdminController`의 클래스 수준 400·404·409 `@ApiResponse`도 같이 단다.
- **`FacadeErrorCode` (신규):** `CAPACITY_TOO_SMALL`과 `capacityTooSmall(...)` 팩터리를 둔다.

### `course`
- **`CourseAdminController`:** `updateSession` 메서드를 지운다. 나머지는 그대로 둔다.
- **`CourseAdminService.updateSession`:** 코드는 그대로 두고, `TODO(3주차, D-28)` 주석을 "D-12 검사는 `SessionAdminFacade`(D-37), D-11 승급은 FR-06"으로 바꾼다. 이 메서드는 facade에서만 호출된다.
- **`CourseSessionRepository.findByIdForUpdate`:** 이미 public이다. facade가 같은 트랜잭션에서 먼저 락을 잡는 데 쓴다.

## 트랜잭션·동시성

### 신청 (`EnrollmentService.apply`, FR-04 흐름에서 5·6단계만 바뀜)
1~4. FR-04와 같다: 회차 행 락 → 모집 중 확인 → 시작일 확인(D-30) → 중복 확인(D-03).
5. `decideStatus(session)`, 모두 락 안에서 실행한다.
   - `confirmed = count(CONFIRMED)`. `confirmed < capacity`이면 `CONFIRMED`.
   - 아니면 `waiting = count(WAITING)`. `waiting < WaitingPolicy.limitOf(capacity)`이면 `WAITING`.
   - 아니면 409 `WAITLIST_FULL`.
6. 상태에 맞게 `Enrollment.confirm` 또는 `Enrollment.waitlist`로 만들어 `saveAndFlush`한다. 유일 위반 처리는 FR-04와 같다.
7. WAITING이면 `countWaitingAhead(sessionId, appliedAt, id) + 1`을 응답의 `waitingNumber`로 넣는다.
   - 같은 회차의 다른 신청은 락으로 막혀 있으므로, 이 값은 5단계의 `waiting + 1`과 같다.
   - 계산을 조회 API와 같은 쿼리로 통일하려고 쿼리를 다시 부른다.

**정합성 근거**
- 확정 수와 대기 수의 판단과 저장은 모두 회차 행 락 안이다. 같은 회차 신청은 직렬화되므로 확정 ≤ 정원, 대기 ≤ 상한이 유지된다(NFR-01).
- `applied_at`은 락 안에서 `Clock`으로 찍고 `id`는 INSERT 때 IDENTITY로 붙는다. 따라서 `(applied_at, id)` 순서는 락을 얻은 순서, 곧 신청 순서와 같다(D-04, D-34). 시스템 시계가 뒤로 가는 경우만 예외이고, 이는 위험 항목에 적는다.

**불변식과 FR-04와의 차이:** "확정 수 < 정원이면 확정"은 대기자가 있어도 확정으로 판단한다. 모집 중인 회차에서 대기자가 있으면 확정 수 = 정원이라는 불변식을 전제한다.
- 취소 시 승급(FR-06)과 정원 증가 시 승급(D-11, FR-06)이 이 불변식을 지킨다.
- 마감 상태에서 자리가 생겨도(D-08) 마감 회차에는 신청이 없고, 회차 상태는 모집 중으로 돌아가지 않는다(D-07).
- FR-05만 머지되고 FR-06 전인 동안에는 관리자가 정원을 늘리면 빈자리와 대기자가 함께 생기고, 새 신청자가 대기자보다 먼저 확정될 수 있다. FR-05·06은 같은 3주차에 머지하므로 별도 차단은 두지 않는다. 위험 항목에 적는다.

### 정원 변경 (`SessionAdminFacade.updateSession`, D-12, D-37)
1. `courseSessionRepository.findByIdForUpdate(sessionId)`로 회차 행에 락을 건다. 없으면 404.
2. 새 정원이 기존 정원보다 작을 때만 D-12를 검사한다.
   - `confirmed = enrollmentService.countActive(sessionId, CONFIRMED)`
   - `waiting = enrollmentService.countActive(sessionId, WAITING)`
   - `confirmed > newCapacity` 또는 `waiting > WaitingPolicy.limitOf(newCapacity)`이면 409 `CAPACITY_TOO_SMALL`.
3. `courseAdminService.updateSession(sessionId, request)`를 호출한다. 같은 트랜잭션이라 내부의 락 재요청은 이미 잡은 락을 그대로 쓴다. 이 메서드가 기존처럼 종료 회차 409, 과거 시작일 400을 판단한다.
   - 순서 문제: 종료된 회차의 정원 축소는 2단계에서 `CAPACITY_TOO_SMALL`이 먼저 나올 수 있다. 종료 회차 수정 거부가 우선이도록, 2단계 앞에서 `session.isEnded()`면 검사를 건너뛰고 3단계에 맡긴다.
4. 정원 증가 시 승급(D-11)은 FR-06이 3단계 뒤에 붙인다. 이 자리에 `// FR-06: D-11` 주석을 남긴다.
- **락 순서:** 신청·정원 변경 모두 회차 행 하나만 잠그므로 교착이 없다.

## FR-06과의 경계
| 항목 | FR-05 (이 문서) | FR-06 |
|---|---|---|
| 대기 순번 규칙 | `(applied_at, id)` 순서(D-34), `WaitingPolicy`, `countWaitingAhead` 정의 | 같은 규칙으로 1순위를 고른다. 새 순서 규칙을 만들지 않는다 |
| 순번 당김(D-04) | 저장하지 않으므로 조회 시 자동 반영. 단건 조회가 현재 순번을 보여 줌 | 취소·승급이 WAITING 행을 빼면 끝. 순번 갱신 작업은 없다 |
| 취소·승급 | 없음 | 취소 API, D-01·D-02·D-06·D-08, 승급 |
| 정원 변경 상위 서비스 | `SessionAdminFacade` 생성, D-12 축소 검사 | 같은 서비스에 D-11 증가 시 승급을 붙인다 |
| 엔티티 상태 전이 | `waitlist` 생성만 | `cancel`, `promote` 등 전이 메서드 |
| 대기 상한 | 신청 시 검사(D-05), 축소 시 검사(D-12) | 승급은 대기 수를 줄이므로 상한 검사 없음 |

## 테스트 시나리오
- **`EnrollmentServiceTest`**(기존 확장, 고정 Clock)
  - `apply_capacityReached_waitlistsWithNumber1`: 정원 2, 확정 2 → WAITING, `waitingNumber` 1.
  - `apply_secondWaiter_getsNumber2`
  - `apply_waitlistLimitReached_throwsWaitlistFull`: 정원 4(상한 2), 확정 4 + 대기 2 → 409 `WAITLIST_FULL`.
  - `apply_capacityOne_throwsWaitlistFullImmediately`: 상한 0 (D-05 예시).
  - `apply_capacityFive_allowsTwoWaiters`: 상한 2 (D-05 예시).
  - `apply_alreadyWaiting_throwsAlreadyEnrolled`: FR-04에 이미 있다(네이티브 INSERT). 그대로 통과해야 한다.
  - 기존 `apply_capacityReached_throwsSessionFull`은 위 시나리오로 대체한다.
  - `get_waiting_returnsCurrentNumber`: 앞 대기자를 네이티브 UPDATE로 CANCELLED 처리 → 순번이 2에서 1로 당겨진다(D-04).
  - `get_confirmed_returnsNullNumber`
  - `get_otherEmployee_throwsNotFound`
  - `get_unknown_throwsNotFound`
  - `countActive_countsGivenStatusOnly`
- **`EnrollmentRepositoryTest`**
  - `countWaitingAhead_ordersByAppliedAtThenId`: 같은 `applied_at` 두 행은 id 순, 다른 회차·다른 상태는 세지 않는다.
- **`WaitingPolicyTest`**(단위): `limitOf` 1→0, 2→1, 5→2, 10→5.
- **`EnrollmentControllerTest`**
  - `apply_waiting_returns201WithWaitingNumber`
  - `apply_confirmed_waitingNumberIsNull`
  - `apply_waitlistFull_returns409WithCode`(기존 `SESSION_FULL` 테스트 대체)
  - `get_returns200`
  - `get_withoutHeader_returns400`
  - `get_notFound_returns404ProblemDetail`
- **`EnrollmentConcurrencyTest`**
  - `apply_100EmployeesForLastSeat_onlyOneConfirmed`는 정원 1(상한 0)이므로 성공 1, `WAITLIST_FULL` 99로 기대값만 바꾼다.
  - `apply_100EmployeesForTenSeats_tenConfirmedFiveWaiting`(신규): 정원 10. 확정 10, 대기 5, `WAITLIST_FULL` 85. DB의 대기 순번이 1~5로 빠짐없이 한 번씩 나와야 한다(`countWaitingAhead`로 확인).
  - `apply_50EmployeesForFiveSeats_exactlyFiveConfirmed`: 기대값을 확정 5, 대기 2, `WAITLIST_FULL` 43으로 바꾼다.
  - `apply_sameEmployeeConcurrently_onlyOneSucceeds`는 그대로 둔다.
- **`SessionAdminFacadeTest`**(`@DataJpaTest` + `@Import({SessionAdminFacade, CourseAdminService, EnrollmentService, Clock})`)
  - `updateSession_shrinkBelowConfirmed_throwsCapacityTooSmall`
  - `updateSession_shrinkWaitingOverNewLimit_throwsCapacityTooSmall`: 정원 6에 확정 3·대기 3(상한 3)을 넣고 정원 4로 줄이면, 확정 3 ≤ 4지만 대기 3 > 2라 거부.
  - `updateSession_shrinkWithinLimits_succeeds`: 같은 데이터에서 정원 6 → 6(장소만 수정)은 성공. 확정 2·대기 0인 회차를 정원 2로 줄이면 성공(경계값).
  - `updateSession_increase_skipsCheck`
  - `updateSession_endedSession_throwsEndedConflict`: 종료 회차는 D-12 코드가 아니라 기존 종료 오류.
  - `updateSession_unknown_throwsNotFound`
- **`SessionAdminControllerTest`**(`@WebMvcTest`): 기존 `CourseAdminControllerTest`의 `updateSession_*` 테스트를 옮기고, 409 `CAPACITY_TOO_SMALL` 응답을 더한다.
- **회귀**
  - `./gradlew spotlessApply check`
  - `frontend`에서 `npm run generate:api` 후 diff를 본다. `CourseAdminApi.updateSession`은 변하지 않아야 한다. 새로 생기는 것은 `EnrollmentApi.getEnrollment`와 `EnrollmentResponse.waitingNumber`뿐이다.
  - `npm test`, `npx tsc -b apps/course-mfe`
- **수동 확인:** Swagger UI에서 신청 응답의 `waitingNumber`, 단건 조회 API, 회차 수정 409 설명을 확인한다.

## 위험·미결 사항
- **FR-06 전 공백:** FR-05만 있는 동안 정원 증가 시 대기자가 승급되지 않는다(D-11 미구현). 위 "불변식" 참고. FR-06 머지 전에 운영 데이터가 생기지 않으므로 받아들인다.
- **시스템 시계:** `applied_at`이 서버 시계가 뒤로 가는 순간에 역전되면 순번이 신청 순서와 달라질 수 있다. 로컬 단일 서버(D-18)라 받아들이고, 문제가 되면 순서 기준을 `id`만으로 바꾼다.
- **관리자 상세의 남은 자리:** `CourseAdminService.detail`은 여전히 정원을 그대로 쓴다(FR-04 위험 항목). 이번 범위에 넣지 않는다. 후속 작업으로 남긴다.
- **API 계약:** `SESSION_FULL` 코드가 사라진다. 프론트는 아직 이 코드를 쓰지 않는다(grep으로 확인). `updateSession`을 facade로 옮길 때 tag나 operationId가 바뀌면 생성 클라이언트가 깨지므로 작업 6 diff로 확인한다.
- **변경 규모:** 여러 계층에 걸쳐 파일 3개 이상을 바꾼다(CLAUDE.md 절차 5). 구현계획에서 작업을 나눠 승인을 받는다.
