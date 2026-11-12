# FR-04 수강 신청 — 설계명세

## Context
FR-04(회차에 수강 신청, 같은 회차 중복 신청 금지)와 NFR-01(동시에 100명이 마지막 1자리에 신청해도 정원 초과 금지)을 설계한다. 지금은 `enrollment` 패키지가 `package-info.java`만 있는 빈 상태다. 회차 행 비관적 락(`CourseSessionRepository.findByIdForUpdate`)은 FR-03에서 이미 만들어 두었다.

**범위:** 신청 API, 동시성 처리, 상세 화면의 남은 자리 반영.
**범위 밖:** 대기 순번(FR-05), 취소·승급(FR-06), 인증(D-16), 프론트 화면.
**상태:** 개발자 승인 2026-11-12. 구현계획은 [docs/plans/FR-04-enrollment.md](../plans/FR-04-enrollment.md).


## 결정 사항 (docs/requirements.md D-30~D-33)
| ID | 결정 |
|---|---|
| D-30 | 신청은 회차 시작일 전날까지 받는다. 시작일 당일과 그 이후 신청은 거절한다(D-02 취소 기한과 같은 기준). |
| D-31 | FR-04 단계에서는 정원이 찬 회차의 신청을 409로 거절한다. 상태와 인덱스에는 WAITING을 미리 넣어 두고, FR-05에서 대기 등록(D-05 상한)으로 바꾼다 |
| D-32 | 인증(D-16) 전에는 신청자를 `X-Employee-Id` 헤더로 받는다. 서비스는 `employeeId`를 인자로 받는다. Controller에 `TODO(NFR-03)`를 남겨 D-16 구현 때 로그인 사용자로 바꾼다. `employee_id`는 BIGINT이고 FK는 두지 않는다 |
| D-33 | 남은 자리는 course와 enrollment를 함께 아는 상위 조회 서비스(`facade` 패키지)가 확정 신청 수를 세어 계산한다. course는 enrollment를 참조하지 않는다(D-21) |

## API
`POST /api/v1/sessions/{sessionId}/enrollments`
- **헤더:** `X-Employee-Id: <long>` (임시, D-32)
- **본문:** 없음
- **201:** `EnrollmentResponse { id, sessionId, employeeId, status: "CONFIRMED", appliedAt }`

**오류** (모두 `application/problem+json`, 409에는 `code` 속성을 둔다)

| 상태 | code | 조건 |
|---|---|---|
| 400 | — | 헤더가 없거나 숫자가 아님 (`ResponseEntityExceptionHandler` 기본 처리) |
| 404 | — | 회차 없음 (`SessionNotFoundException` 재사용) |
| 409 | `SESSION_NOT_RECRUITING` | 회차가 모집 중이 아님 (마감·종료. D-07, 과정 종료 시 D-10으로 함께 걸림) |
| 409 | `ENROLLMENT_PERIOD_OVER` | 시작일 ≤ 오늘 (D-30) |
| 409 | `ALREADY_ENROLLED` | 같은 회차에 CONFIRMED·WAITING 신청이 있음 (D-03) |
| 409 | `SESSION_FULL` | 확정 수 ≥ 정원 (D-31) |

**과정 상세:** `GET /api/v1/courses/{id}`는 경로, JSON 형태, OpenAPI operationId·tag를 그대로 둔다. 바뀌는 것은 `remainingSeats = capacity - 확정 수` 하나이므로 프론트 코드는 바꾸지 않는다.

**공통 변경:** `ConflictException`에 선택적 `code`를 추가하고, `GlobalExceptionHandler`가 `code`가 있을 때만 ProblemDetail 속성으로 넣는다. 기존 FR-03 호출은 그대로 둔다.

## 스키마 (`V2__create_enrollment.sql`)
```sql
CREATE TABLE enrollment (
    id          BIGINT IDENTITY(1,1) NOT NULL,
    session_id  BIGINT       NOT NULL,
    employee_id BIGINT       NOT NULL,          -- D-32: 사용자 테이블 전이라 FK 없음
    -- CONFIRMED / WAITING / CANCELLED / COMPLETED (FR-04~08 상태를 미리 둔다)
    status      VARCHAR(20)  NOT NULL,
    applied_at  DATETIME2(6) NOT NULL,          -- 대기 순번 계산 기준 (D-04)
    CONSTRAINT pk_enrollment PRIMARY KEY (id),
    CONSTRAINT fk_enrollment_course_session FOREIGN KEY (session_id) REFERENCES course_session (id),
    CONSTRAINT ck_enrollment_status CHECK (status IN ('CONFIRMED','WAITING','CANCELLED','COMPLETED'))
);
-- 중복 신청 금지. 취소·수료 후 재신청은 허용 (D-03)
CREATE UNIQUE INDEX ux_enrollment_session_employee_active
    ON enrollment (session_id, employee_id) WHERE status IN ('CONFIRMED','WAITING');
-- 확정 수 집계, 대기 순번 계산용
CREATE INDEX ix_enrollment_session_status ON enrollment (session_id, status, applied_at, id);
```

## 패키지와 클래스
- **`enrollment`**
  - `Enrollment` 엔티티: `sessionId`는 Long 컬럼으로 두고 연관 매핑은 하지 않는다. 생성은 `Enrollment.confirm(sessionId, employeeId, appliedAt)`.
  - `EnrollmentStatus`, `EnrollmentRepository`, `EnrollmentService`, `EnrollmentController`, `EnrollmentResponse`
- **`course`**
  - `SessionResponse.withRemainingSeats(int)`와 `CourseDetailResponse.withConfirmedCounts(Map<Long, Long>)`를 추가한다(course 타입만 사용).
  - `CourseController`의 상세 메서드는 facade로 옮긴다.
  - 목록 API와 `CourseQueryService`는 그대로 둔다.
- **`facade` (신규, 상위 서비스)**
  - `CourseDetailFacade`는 과정 상세에 회차별 확정 수를 합친다. 확정 수는 `group by` 쿼리 한 번으로 세어 N+1을 피한다(NFR-02).
  - `CourseDetailController`는 같은 경로와 operationId를 쓴다.
  - D-10·D-11·D-12 상위 서비스도 나중에 이 패키지에 둔다.
  - `package-info.java`와 CLAUDE.md 아키텍처 절에 의존 방향 `facade → course, enrollment`를 추가한다.

## 트랜잭션·동시성 (`EnrollmentService.apply(sessionId, employeeId)`, `@Transactional`)
1. `courseSessionRepository.findByIdForUpdate(sessionId)`로 회차 행에 비관적 락을 건다(UPDLOCK/HOLDLOCK). 회차가 없으면 404.
2. 상태가 RECRUITING이 아니면 409 `SESSION_NOT_RECRUITING`.
3. `startDate`가 오늘 이후가 아니면 409 `ENROLLMENT_PERIOD_OVER`. 오늘 날짜는 `Clock` 빈으로 얻어 테스트할 수 있게 한다. 지금 `LocalDate.now()`를 쓰는 D-29 코드는 고치지 않는다.
4. `existsBySessionIdAndEmployeeIdAndStatusIn(CONFIRMED, WAITING)`이면 409 `ALREADY_ENROLLED`.
5. `countBySessionIdAndStatus(CONFIRMED) >= capacity`이면 409 `SESSION_FULL`. 이 판단은 `decideStatus(...)` 한 곳에 모은다. FR-05는 이 지점에서 D-05 상한 검사와 WAITING 저장으로 바꾼다.
6. `saveAndFlush`. `DataIntegrityViolationException`(유일 인덱스 위반)이 나면 409 `ALREADY_ENROLLED`로 바꾼다. 락이 있으니 보통은 생기지 않고, 마지막 방어선이다.

**정합성 근거**
- 같은 회차의 신청은 모두 회차 행 락으로 직렬화되므로, 4·5단계의 집계는 락 안에서 정확하다.
- 정원 변경(FR-03)도 같은 행 락을 쓴다.
- 과정 종료는 과정 행 → 회차 행 순서로 락을 걸고, 신청은 회차 행만 건다. 락 순서가 엇갈리지 않으므로 교착이 없다.
- 락을 기다리는 시간은 SQL Server 기본값(무제한)을 쓴다. 100건 정도는 커넥션 풀(10)에서 차례로 처리된다.

## 테스트 시나리오
- **`EnrollmentServiceTest`** (`@DataJpaTest`, 실제 SQL Server, `@Import(EnrollmentService, 고정 Clock)`)
  - 정상 확정
  - 404
  - 마감·종료 회차 409
  - 시작일이 오늘이면 409, 내일이면 성공
  - 같은 사람의 중복 신청 409
  - 취소(CANCELLED) 행이 있으면 재신청 성공 (D-03)
  - 정원이 차면 409 `SESSION_FULL`, 다른 사람의 확정은 정원까지 허용
- **`EnrollmentRepositoryTest`:** 유일 인덱스를 직접 확인한다.
  - 같은 (회차, 사원)의 CONFIRMED 두 건을 저장하면 `DataIntegrityViolationException`.
  - CANCELLED와 CONFIRMED는 함께 저장된다.
- **`EnrollmentControllerTest`** (`@WebMvcTest`)
  - 201 응답 JSON
  - 헤더 누락 400
  - 404, 409 응답의 `code`와 `application/problem+json`
- **`EnrollmentConcurrencyTest`** (`@SpringBootTest`, 트랜잭션 없이 실제 커밋)
  - 정원 1인 회차에 서로 다른 사원 100명이 `CountDownLatch`로 동시에 신청한다. 성공 1건, 409 `SESSION_FULL` 99건, DB 확정 행 1개여야 한다 (NFR-01).
  - 정원 5인 회차에 50명이 신청하면 확정이 정확히 5건이어야 한다.
  - 같은 사원이 10번 동시에 신청하면 성공 1건, 나머지는 `ALREADY_ENROLLED`.
  - 공유 DB이므로 고유 제목으로 데이터를 만들고 `@AfterEach`에서 enrollment → session → course 순으로 지운다.
- **`CourseDetailFacadeTest`**
  - 확정 2건이면 `remainingSeats`가 정원 − 2
  - CANCELLED와 WAITING은 세지 않음
  - 회차가 여러 개여도 쿼리 1번
- **`CourseControllerTest`:** 상세 테스트를 `CourseDetailControllerTest`로 옮긴다.
- **회귀:**
  - `./gradlew spotlessApply check`
  - `frontend`에서 `npm run generate:api`. 상세 API 부분의 생성 코드가 바뀌지 않았는지 diff로 확인한다.
  - `npm test`, `tsc -b`
- **수동 확인:** Swagger UI에서 신청 API와 409 응답 예시가 보이는지 확인한다.

## 위험·미결 사항
- 관리자 상세(`CourseAdminService.detail`)의 `remainingSeats`는 이번에도 정원 값을 그대로 쓴다. D-11·D-12 상위 서비스를 만들 때(FR-05·06) 같은 facade로 옮긴다. 남은 자리는 정원 − 확정 수로 계산한다(D-43).
- D-12 정원 축소 검사 공백: D-12 검사는 FR-05(D-37, 위반 시 409 `CAPACITY_TOO_SMALL`), D-11 승급은 FR-06(D-43)에서 facade로 연결한다. 그때까지는 정원을 줄여 확정 수가 정원보다 많아질 수 있다.
- 409 응답의 `code`가 OpenAPI 스키마와 생성 클라이언트 타입(`ProblemDetail`)에 없다. FR-05 계획에서 처리한다.
- 시간대: `Clock`을 `Asia/Seoul`로 고정했다. 서버가 UTC여도 D-30 기한은 KST 기준이다. 다만 `CourseAdminService`의 `LocalDate.now()`(D-29 과거 날짜 검사)는 아직 시스템 시간대를 쓴다. FR-05에서 회차 수정을 facade로 옮길 때 `Clock` 주입으로 통일한다.
- 변경이 3개 이상 파일과 여러 계층에 걸친다(CLAUDE.md 절차 5). 구현계획에서 작업을 다음 단위로 나눠 승인을 받는다.
  1. 스키마·엔티티·저장소
  2. 서비스·예외 코드
  3. 컨트롤러·OpenAPI
  4. 동시성 테스트
  5. facade로 남은 자리 반영
  6. api-client 재생성
