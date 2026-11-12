# FR-06 신청 취소와 대기 자동 승급 — 설계명세

## Context
FR-06은 "신청을 취소하면 대기 1순위가 자동으로 신청 확정된다"이다. 관련 결정은 다음과 같다.
- 취소: D-01(대기도 취소 가능), D-02(시작 1일 전까지), D-03(취소 후 재신청 허용)
- 승급: D-06(수락 없이 자동 확정), D-08(마감·종료 회차에서는 승급 없음)
- 정원 변경 연결: D-11(증가 시 승급), D-12·D-28·D-37(축소 검사는 FR-05)
- 구조: D-21(의존 방향), D-33(facade)
- 보안: NFR-03(본인 신청만 취소)

**출발점:** FR-04 구현(`feature/fr-04-enroll`) 위에 FR-05(대기 등록, [설계](FR-05-waitlist.md))가 머지된 상태다. FR-06은 FR-05 다음에 구현한다. 그때 이미 있는 것:
- `enrollment` 테이블의 `CANCELLED` 상태
- 필터링 유일 인덱스(`CONFIRMED`, `WAITING`만 대상)
- 순번용 인덱스 `ix_enrollment_session_status(session_id, status, applied_at, id)`
- 회차 행 비관적 락 `findByIdForUpdate`
- FR-05 산출물
  - `Enrollment.waitlist`
  - `WaitingPolicy`
  - `EnrollmentNotFoundException`
  - `EnrollmentService.countActive`
  - `SessionAdminFacade`·`SessionAdminController`(D-12 검사 포함)
  - `WAITLIST_FULL` 코드(`SESSION_FULL` 삭제)

**범위**
- 취소 API
- 취소 시 대기 1순위 승급
- `SessionAdminFacade`에 D-11 정원 증가 시 승급 추가
- 회차 수정 응답의 남은 자리 계산

**범위 밖**
- 대기 등록·순번(FR-05)
- D-12 축소 검사(FR-05, D-37)
- 알림 DB 기록(FR-09)
- 내 신청 내역(FR-07)
- 인증(D-16)
- 프론트 화면

**상태:** 개발자 승인 2026-11-12. 구현계획은 [docs/plans/FR-06-cancel-promote.md](../plans/FR-06-cancel-promote.md).
- 승인 뒤 FR-05 설계(D-34~D-38)가 먼저 승인된 것을 확인하고 FR-05와 겹치는 부분을 맞췄다.
  - D-12 검사와 회차 수정 API 이동은 FR-05로 넘겼다. 그래서 이 문서의 `CAPACITY_BELOW_*` 코드를 없앴다.
  - `EnrollmentNotFoundException`은 FR-05 것을 쓴다.
  - D-40·D-43 문구도 같이 고쳤다.

## 결정 사항 (docs/requirements.md D-40~D-43)
| ID | 결정 |
|---|---|
| D-40 | 대기 1순위 승급은 D-34의 대기 순서(`(applied_at, id)` 오름차순)를 그대로 쓴다 |
| D-41 | 본인 것이 아닌 신청의 취소는 신청이 없을 때와 같은 404로 응답한다 (D-36 조회와 같은 방식) |
| D-42 | 취소·승급은 상태만 바꾼다. 스키마는 바꾸지 않는다. 승급 기록은 로그로 남기고, DB 기록은 FR-09에서 한다 |
| D-43 | D-12 검사와 회차 수정 API 이동은 FR-05가 한다(D-37). FR-06은 `SessionAdminFacade`에 D-11 승급만 붙이고 취소 승급과 같은 로직을 쓴다. 회차 수정 응답의 남은 자리는 정원 − 확정 수(승급 반영 후)다 |

**이미 정해진 해석**
- **취소 기한(D-02):** "회차 시작 1일 전까지"는 `startDate > 오늘`일 때만 취소할 수 있다는 뜻이다. D-30에서 신청 기한과 같은 기준으로 정했다. 시작일 당일부터 취소를 거절한다.
- **마감·종료 회차의 취소:** D-08이 "마감·종료 회차에서 취소가 나와도"라고 하므로 취소 자체는 허용한다. 기한만 본다. 승급은 하지 않는다.
- **취소한 상태에 따른 승급:**
  - 확정을 취소하면 빈자리가 생기므로 승급한다.
  - 대기를 취소하면 순번만 당겨진다(D-04). 순번은 계산 값이라 할 일이 없다(FR-05 경계표).
- **승급과 대기 상한:** 승급은 대기 수를 줄이므로 상한 검사를 하지 않는다(FR-05 경계표).

## FR-05와의 경계·의존
| 항목 | FR-05 | FR-06 |
|---|---|---|
| 대기 순서 | D-34, `WaitingPolicy`, `countWaitingAhead` | D-40: 같은 순서로 1순위를 고르는 조회 메서드만 추가 |
| `SessionAdminFacade` | 생성, D-12 검사(`CAPACITY_TOO_SMALL`) | 3단계 뒤 `// FR-06: D-11` 자리에 승급 호출, 응답 남은 자리 계산 |
| `EnrollmentNotFoundException` | 생성 | 취소의 404에 재사용 |
| 엔티티 전이 | `waitlist` 생성만 | `cancel`, `promote` |
| 테스트 데이터 | `Enrollment.waitlist` | 대기 행은 `Enrollment.waitlist(…, appliedAt)`으로 만든다. 수료 행만 네이티브 INSERT |

**구현 순서:** FR-05가 이 브랜치(또는 main)에 들어온 뒤 FR-06을 시작한다. `Enrollment`, `EnrollmentService`, `EnrollmentRepository`, `EnrollmentErrorCode`, `EnrollmentController`, `SessionAdminFacade`가 겹치기 때문이다.

## API

### 1. 신청 취소 (신규)
`POST /api/v1/enrollments/{enrollmentId}/cancel`
- **헤더:** `X-Employee-Id: <long>` (임시, D-32)
- **본문:** 없음
- **200:** `EnrollmentResponse`
  - `status`는 `"CANCELLED"`다.
  - `waitingNumber`는 null이다. FR-05에서 추가한 필드이고, 취소된 신청은 대기가 아니기 때문이다.
- **응답에 넣지 않는 것:** 승급된 다른 사람의 정보는 넣지 않는다.
- **DELETE가 아닌 이유:** 행을 지우지 않고 상태만 바꾸므로 POST 동작 경로로 한다. FR-03의 `/close`, `/end`와 같은 형식이다.
- **operationId:** `cancelEnrollment`

**오류** (모두 `application/problem+json`, 409에는 `code` 속성)

| 상태 | code | 조건 |
|---|---|---|
| 400 | — | 헤더가 없거나 숫자가 아님 |
| 404 | — | 신청이 없거나 본인 신청이 아님 (D-41, 같은 메시지) |
| 409 | `NOT_CANCELLABLE` | 이미 취소됐거나 수료한 신청 (CONFIRMED·WAITING만 취소 가능, D-01) |
| 409 | `CANCEL_PERIOD_OVER` | 회차 시작일 ≤ 오늘 (D-02) |

### 2. 관리자 회차 수정 (FR-05의 facade 확장)
`PUT /api/v1/admin/sessions/{sessionId}`
- **바뀌지 않는 것:** 경로, 요청, 응답 형태, tag, operationId, FR-05의 오류(`CAPACITY_TOO_SMALL` 포함)
- **바뀌는 것 1:** 정원을 늘리면 모집 중 회차에서 대기자를 대기 순서대로 승급한다(D-11).
- **바뀌는 것 2:** 응답의 `remainingSeats`는 정원 − 확정 수(승급 반영 후)다(D-43). 지금은 정원 값을 그대로 돌려준다.
- **새 오류:** 없다.

## 스키마
변경 없음(D-42).

## 패키지와 클래스

### `enrollment`
- **`Enrollment`**
  - `cancel()`: CONFIRMED·WAITING → CANCELLED. 다른 상태면 `IllegalStateException`.
  - `promote()`: WAITING → CONFIRMED. 다른 상태면 `IllegalStateException`.
  - `appliedAt`은 바꾸지 않는다.
- **`EnrollmentRepository`** 추가 메서드:
  - `@Query("select e.sessionId from Enrollment e where e.id = :id") Optional<Long> findSessionIdById(@Param("id") Long id)`
    - 엔티티를 영속성 컨텍스트에 올리지 않고 회차 ID만 얻는다.
    - 락을 잡기 전에 엔티티를 읽으면 낡은 상태가 캐시되기 때문이다.
  - `List<Enrollment> findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(Long sessionId, EnrollmentStatus status, Pageable pageable)`: 대기 앞에서부터 N명을 고른다(D-34, D-40).
- **`EnrollmentErrorCode`:** `NOT_CANCELLABLE`, `CANCEL_PERIOD_OVER`와 각 팩터리 메서드를 추가한다.
- **`EnrollmentService`**
  - `cancel(enrollmentId, employeeId)`: 아래 "트랜잭션·동시성" 참고.
  - `int promoteWaiting(Long sessionId)`: public. 취소와 정원 증가가 같이 쓴다(D-43).
- **`EnrollmentController`:** `cancelEnrollment`를 추가한다.
  - 경로가 `/api/v1/enrollments/...`다. FR-05의 `getEnrollment`가 쓰는 경로 구성과 맞춘다.
  - FR-05 구현 결과를 보고 클래스 수준 `@RequestMapping`을 정리한다.
  - `TODO(NFR-03)` 주석을 남긴다.

### `facade`
- **`SessionAdminFacade.updateSession`** (FR-05가 만든 메서드)
  - `// FR-06: D-11` 자리에서 `enrollmentService.promoteWaiting(sessionId)`를 부른다.
  - 확정 수를 세어 `SessionResponse.withRemainingSeats(capacity − confirmed)`로 돌려준다.
- **`SessionAdminController`:** 회차 수정 설명에 "정원을 늘리면 대기자를 자동 승급(D-11)"을 더한다.

### `course`
- `CourseAdminService.updateSession`의 주석 "D-11 승급은 FR-06"을 "`SessionAdminFacade`가 D-11 승급(D-43)"으로 바꾼다. 코드는 그대로 둔다.

## 트랜잭션·동시성

### 취소 `EnrollmentService.cancel(enrollmentId, employeeId)` (`@Transactional`)
1. `findSessionIdById(enrollmentId)`로 회차 ID를 얻는다. 없으면 `EnrollmentNotFoundException`(404).
2. `courseSessionRepository.findByIdForUpdate(sessionId)`로 회차 행 락을 잡는다. FK가 있어 회차는 반드시 있다.
3. 락 안에서 `findById(enrollmentId)`로 신청을 처음 읽는다. 최신 값이다.
4. `employeeId`가 다르면 404 (D-41).
5. 상태가 CONFIRMED·WAITING이 아니면 409 `NOT_CANCELLABLE`.
6. `startDate`가 오늘 이후가 아니면 409 `CANCEL_PERIOD_OVER`. 오늘은 `Clock`으로 구한다.
7. 취소 전 상태를 기억하고 `enrollment.cancel()`을 한 뒤 `flush()`한다.
8. 취소 전 상태가 CONFIRMED면 `promoteWaiting(sessionId)`.
9. `EnrollmentResponse.from(enrollment)`를 돌려준다.

### 승급 `EnrollmentService.promoteWaiting(sessionId)` (`@Transactional`, 호출자 트랜잭션에 참여)
1. `findByIdForUpdate(sessionId)`. 같은 트랜잭션이면 이미 잡은 락이라 그대로 지나간다. 단독 호출돼도 안전하다.
2. RECRUITING이 아니면 0을 돌려준다 (D-08, D-11).
3. `빈자리 = capacity − count(CONFIRMED)`. 0 이하면 0을 돌려준다.
4. `findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(sessionId, WAITING, PageRequest.of(0, 빈자리))`로 대상을 고르고 각각 `promote()`한다 (D-06, D-40).
5. 승급마다 `log.info`로 enrollmentId, sessionId, employeeId를 남긴다. `TODO(FR-09)`: 알림 DB 기록.
6. 승급 건수를 돌려준다.

취소에서는 빈자리가 보통 1이다. 그래도 "정원까지 채운다"로 일반화해 D-11과 같은 코드를 쓴다.

### 정원 변경 `SessionAdminFacade.updateSession`
FR-05 1~3단계: 락 → D-12 검사 → `courseAdminService.updateSession`. 그 뒤에 다음을 붙인다.

4. `enrollmentService.promoteWaiting(sessionId)` (D-11).
   - 정원이 그대로거나 줄었으면 빈자리가 없어 아무것도 안 한다.
   - JPQL 집계 전 자동 flush로 같은 트랜잭션의 새 정원 기준으로 센다. 정원은 `CourseSession` 필드에서 바로 읽는다.
5. `countActive(sessionId, CONFIRMED)`로 확정 수를 세어 `remainingSeats`를 넣은 응답을 돌려준다.

### 정합성 근거 (NFR-01)
- 신청, 취소, 승급, 정원 변경이 모두 **같은 회차 행 락**을 먼저 잡는다. 같은 회차의 수량 변경은 직렬화된다.
- **취소와 신규 신청이 겹칠 때:** 빈자리는 같은 트랜잭션 안에서 대기 1순위가 바로 차지한다. 신규 신청자는 대기자를 새치기할 수 없다. FR-05가 전제한 불변식("모집 중 회차에서 대기자가 있으면 확정 수 = 정원")을 지킨다.
- **정원 증가와 신규 신청이 겹칠 때:** 늘어난 자리는 같은 트랜잭션에서 대기자로 채운다. FR-05 위험 항목(정원 증가 후 새치기)이 이것으로 해소된다.
- **같은 신청을 두 번 동시에 취소할 때:** 두 번째 요청은 락을 얻은 뒤 신청을 처음 읽어 CANCELLED를 보고 409를 받는다. 승급도 한 번만 일어난다.
  - 1단계에서 엔티티가 아니라 회차 ID만 읽는 이유가 이것이다.
- **유일 인덱스:**
  - 승급은 같은 행의 WAITING → CONFIRMED라 인덱스 대상 집합이 그대로다.
  - 취소는 행이 인덱스에서 빠지므로 재신청(D-03)이 가능하다.
- **교착:** 취소·승급·정원 변경 모두 회차 행 락 하나만 잡는다. 과정 종료(과정 행 → 회차 행)와 순서가 엇갈리는 경로가 없다.
- **마감·종료 회차:** 빈자리와 대기자가 함께 있을 수 있다(D-08이 허용). 새 신청이 없으므로 새치기는 생기지 않는다.

## 테스트 시나리오
- **`EnrollmentServiceTest`** (취소, 기존 클래스에 추가, 고정 Clock 2026-11-12)
  - 확정 취소, 대기자 없음 → CANCELLED
  - 확정 취소, 대기 2명 → 이른 대기자만 CONFIRMED, 다른 대기자는 WAITING
  - 대기 `applied_at` 동률 → id가 작은 쪽 승급 (D-34, D-40)
  - 대기 취소 → 승급 없음, 확정 수 그대로
  - 마감 회차 확정 취소 → 취소는 됨, 승급 없음 (D-08)
  - 종료 회차 확정 취소 → 취소는 됨, 승급 없음 (D-08)
  - 시작일이 오늘 → 409 `CANCEL_PERIOD_OVER`. 내일 → 성공
  - 남의 신청 → 404, 상태 그대로 (D-41)
  - 없는 신청 → 404
  - 이미 취소됨, 수료 → 409 `NOT_CANCELLABLE`
  - 취소 후 같은 사원 재신청 → 자리가 있으면 CONFIRMED (D-03)
- **`SessionAdminFacadeTest`** (FR-05 클래스에 추가)
  - 정원 +2, 대기 3명 → 앞의 2명 승급, `remainingSeats` 0 (D-11)
  - 마감 회차 정원 증가 → 승급 없음, `remainingSeats` = 늘어난 빈자리
  - 정원 변경 없음(장소만 수정) → 승급 없음, `remainingSeats` = 정원 − 확정
  - FR-05의 D-12 테스트는 그대로 통과해야 한다
- **`EnrollmentControllerTest`** (추가)
  - 취소 200 JSON (status CANCELLED, `waitingNumber` null)
  - 헤더 누락 400
  - 404 ProblemDetail
  - 409 `NOT_CANCELLABLE`·`CANCEL_PERIOD_OVER`의 `code`
- **`SessionAdminControllerTest`:** `remainingSeats`가 응답에 그대로 실리는지 확인한다(서비스 목).
- **`EnrollmentCancelConcurrencyTest`** (`@SpringBootTest`, 실제 커밋, FR-04 동시성 테스트와 같은 정리 방식)
  - **취소와 신규 신청 동시 실행:** 정원 4(상한 2), 확정 4(A 포함)와 대기 W1·W2. A 취소 1건과 다른 사원 20명의 신청을 동시에 실행한다.
    - 확정은 정확히 4건이고, W1이 확정에 포함된다.
    - 신규 신청자는 확정되지 않는다.
    - 대기는 상한 2 이하다.
  - **같은 신청 10번 동시 취소:** 성공 1, `NOT_CANCELLABLE` 9. 승급은 정확히 1건이다.
  - **확정 여러 명 동시 취소:** 정원 4, 확정 4, 대기 2. 확정 4명이 동시에 취소한다.
    - 최종 확정 2(대기 둘 다 승급), 대기 0, 확정 ≤ 정원.
  - **정원 증가와 신규 신청 동시 실행:** 정원 2→4 증가 1건과 신청 10건.
    - 확정 ≤ 4, 대기 ≤ 2.
    - 기존 대기자가 새 신청자보다 먼저 확정된다.
- **회귀:**
  - `./gradlew spotlessApply check`
  - `frontend`에서 `npm run generate:api`. 새로 생기는 것은 `EnrollmentApi.cancelEnrollment`뿐이어야 한다.
  - `npm test`, `tsc -b`
- **수동 확인:** Swagger UI에서 취소 API와 409 code 설명을 확인한다.

## 위험·미결 사항
- **FR-05 선행:** FR-05가 이 브랜치에 들어오기 전에는 시작하지 않는다. 시작할 때 FR-05 실제 구현과 다음을 대조한다.
  - 메서드 이름: `countActive`, `WaitingPolicy`, `EnrollmentNotFoundException` 메시지
  - `SessionAdminFacade`의 `// FR-06: D-11` 자리
- **관리자 과정 상세의 `remainingSeats`:** `CourseAdminService.detail`이 쓰는 관리자 과정 상세는 이번에도 정원 값이다. 회차 수정 응답만 고친다. 후속 과제다.
- **이미 시작한 회차:** 시작일이 지났는데 모집 중인 회차의 정원을 늘리면 D-11에 따라 승급한다. D-11이 상태만 기준으로 하기 때문이다.
- **CLAUDE.md 절차 5:** 변경이 3개 이상 파일·여러 계층에 걸친다. 구현계획에서 작업을 나눠 승인을 받는다.

### 개발자 확인 필요 (구현 후 최종 검토에서 나온 항목, 코드는 바꾸지 않음)
- **이미 시작한 회차의 승급:** 위 항목대로 구현했다(D-11 그대로). 시작한 회차는 승급하지 않으려면 결정이 필요하다.
- **관리자 과정 상세의 `remainingSeats`:** 정원 값 그대로다. 언제 고칠지 결정이 필요하다.
- **남의 신청 취소 시 락:** 본인 확인을 회차 락 뒤에 한다. 남의 신청 ID로 요청하면 락을 기다린 뒤 404가 나고, 없는 ID는 바로 404가 난다. 응답 시간 차이로 신청 존재를 짐작할 여지가 있다. 본인 확인을 락 앞(`id`와 `employeeId`로 sessionId 조회)으로 옮길 수 있다. D-16 인증 구현 때 함께 처리할지 결정이 필요하다.
- **FR-05 시기 데이터:** FR-05에서는 정원을 늘려도 승급하지 않았다. 그래서 dev DB에 "모집 중, 대기 있음, 확정 < 정원"인 회차가 있을 수 있다. 그런 회차에서는 신규 신청자가 대기자보다 먼저 확정된다. 다음 확정 취소나 정원 수정 때 바로잡힌다. 1회성 점검 SQL을 돌릴지, 신청 전에 `promoteWaiting`으로 방어할지 결정이 필요하다.
- **`CourseAdminService.validateNotPast`의 시간대:** Clock 대신 `LocalDate.now()`를 쓴다. 신청·취소 기한(Clock)과 기준이 다르다. 기존 코드라 후속 과제다.
- **동시성 테스트의 시간대:** 테스트 시각은 JVM 기본 시간대 `LocalDateTime.now()`, 서비스는 Clock을 쓴다. JVM 시간대가 KST보다 2시간 이상 앞서면 순서 가정이 깨질 수 있다. CI(UTC)에서는 문제가 없다.
