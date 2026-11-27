# FR-08 회차 명단과 수료 처리 — 설계명세

## Context
FR-08은 "관리자는 회차별 신청자·대기자 명단을 보고 수료 처리한다"이다. 관련 결정은 다음과 같다.
- D-13: 수료 처리는 종료된 회차에서만, 확정자만 대상. 여러 명을 한 번에(전체 포함) 처리할 수 있다
- D-14: 수료를 취소할 수 있고, 여러 명을 한 번에 처리할 수 있다. 취소하면 확정으로 돌아간다
- D-15: 불참·미수료 상태는 없다
- D-27·D-48: 관리자 API는 `/api/v1/admin/**`, ADMIN만
- D-34: 대기 순번은 `(applied_at, id)` 오름차순 위치
- D-21·D-33: `course`는 `enrollment`를 모른다. 두 도메인을 함께 쓰는 조회는 `facade`
- NFR-01: 상태 변경은 회차 행 락 안에서, NFR-02: N+1 없음

**출발점:** FR-07(PR #16)이 머지된 main(`ca0e91e`). 브랜치 `feature/fr-08-roster-completion`. 이미 있는 것:
- `Enrollment`의 상태 `COMPLETED`(V2 CHECK 제약에 포함), `cancel()`·`promote()` 전이
- `CourseSessionRepository.findByIdForUpdate`(회차 행 비관적 락)
- `auth.EmployeeRepository`(사번·이름), `facade → auth` 참조는 dev 데이터 초기화에만 있음
- dev 데이터: "자바 기초"의 종료된 회차(시작일 지남)에 E1001·E1002 확정 신청(D-50)

**범위**
- 회차 명단 조회 API(확정·수료자, 대기자, 사번·이름)
- 수료 처리 API, 수료 취소 API(여러 명)
- 프론트 API 클라이언트 재생성

**범위 밖**
- 화면(5회차 Step 16), 알림(FR-09), 남은 자리 계산 변경(아래 "열린 질문")

**상태:** 개발자 부재 중 "계속 진행" 지시(2026-11-26 17시 전)에 따라 메인 세션이 판단해 진행. D-56·D-57은 개발자가 답한 결정이다. D-58·D-59와 열린 질문은 2026-11-27 개발자가 답했다(D-57 판정 기준 변경, D-60~D-62 추가). 아래 "추가 변경(2026-11-27)" 참고.

## 결정 사항 (docs/requirements.md D-56~D-62)
| ID | 결정 | 근거 |
|---|---|---|
| D-56 | 여러 명을 수료·수료 취소할 때 대상이 아닌 사람이 섞여 있으면, 되는 사람만 처리하고 안 된 사람은 사유 코드와 함께 돌려준다(부분 성공, 200) | 개발자 결정(2026-11-26) |
| D-57 | 수료·수료 취소는 회차가 **종료**되었고 **종료한 날이 시작일이거나 그 뒤**일 때만 할 수 있다. 시작일 전에 종료(폐강)된 회차는 409 `SESSION_NOT_STARTED` | 개발자 결정(2026-11-26), 판정 기준을 종료 시각으로 변경(2026-11-27) |
| D-58 | 명단의 사번·이름은 `auth`에 있으므로 명단 조회는 `facade`가 `course`·`enrollment`·`auth`를 차례로 불러 합친다. `enrollment`는 `auth`를 참조하지 않는다. 수료·수료 취소는 이름이 필요 없으므로 `enrollment`가 처리한다 | D-21·D-33과 같은 방식, NFR-03 설계의 의존 규칙 유지(개발자 확정 2026-11-27) |
| D-59 | "전체 처리"는 화면이 명단의 확정자 ID를 모두 골라 보내는 것으로 한다. API는 사원 ID 목록만 받고, 한 번에 최대 500명이다 | SQL Server 파라미터 한도(2100) 안쪽, API 단순화. 정원 상한 500(D-61)이라 전체 처리가 한 번에 끝난다(개발자 확정 2026-11-27) |
| D-60 | 회차 종료 시각 `ended_at`을 기록한다. V5 전에 종료된 회차는 마이그레이션 시각으로 채운다 | 폐강과 정상 종료 구분(개발자 결정 2026-11-27) |
| D-61 | 회차 정원은 1~500명. API 400, DB CHECK | 전체 수료 한 번에(개발자 결정 2026-11-27) |
| D-62 | 화면은 종료 회차의 남은 자리를 "종료"로 표시. 계산은 그대로 | 개발자 결정(2026-11-27) |

## 패키지와 의존 방향
| 패키지 | 추가 | 참조 |
|---|---|---|
| `enrollment` | `Enrollment.complete()`·`revertCompletion()`, `CompletionService`, `CompletionController`(`/api/v1/admin/sessions/{id}/completions`), DTO, `RosterRow` 조회 | `course`, `common` |
| `auth` | `EmployeeQueryService.findSummaries(Collection<Long>)` → `Map<Long, EmployeeSummary>` (읽기 전용 공개 API) | `common` |
| `facade` | `RosterFacade`, `RosterController`(`/api/v1/admin/sessions/{id}/roster`) | `course`, `enrollment`, `auth` |
- `facade/package-info.java`의 "auth는 dev 데이터 초기화에만" 문장을 "명단의 사원 정보 조회(D-58)와 dev 데이터 초기화"로 고친다.

## 스키마
V5(추가 변경, 아래 참고)에서 `course_session.ended_at`과 정원 CHECK를 바꾼다. 신청 테이블은 변경 없음. `COMPLETED`는 V2에 이미 있다. 명단 조회는 기존 `ix_enrollment_session_status(session_id, status, applied_at, id)`를 쓴다.

## API

### 1. 회차 명단 (신규)
`GET /api/v1/admin/sessions/{sessionId}/roster` (ADMIN, tag `CourseAdmin`)
- **200:** `RosterResponse`
  ```json
  { "sessionId": 41, "courseId": 86, "courseTitle": "자바 기초", "startDate": "2026-10-06",
    "place": "본사 3층 교육장", "capacity": 20, "sessionStatus": "ENDED", "completionAvailable": true,
    "enrolled": [ { "enrollmentId": 8866, "employeeId": 122, "employeeNo": "E1001", "name": "김사원",
                    "status": "CONFIRMED", "appliedAt": "2026-09-29T09:00:00" } ],
    "waiting":  [ { "enrollmentId": 9001, "employeeId": 123, "employeeNo": "E1002", "name": "이사원",
                    "status": "WAITING", "appliedAt": "...", "waitingNumber": 1 } ] }
  ```
  - `enrolled`: 확정·수료 신청, 신청순(`applied_at`, `id` 오름차순)
  - `waiting`: 대기 신청, 대기 순번 순. `waitingNumber`는 목록 위치(1부터, D-34)
  - 취소 신청은 넣지 않는다
  - `completionAvailable`: D-57 조건(종료 + 시작일 ≤ 오늘). 화면이 수료 버튼을 이 값으로 켠다
  - 사원 테이블에 없는 사원 ID(계정 이전에 쌓인 dev 신청)는 `employeeNo`·`name`이 null
- **401·403:** 기존 관리자 규칙
- **404:** 회차 없음(기존 `SessionNotFoundException`)
- **쿼리 수:** 회차+과정 1, 신청 행 1, 사원 1 — 신청자 1000명 이하면 3회(NFR-02). 사원 조회는 SQL Server 파라미터 한도(2100) 때문에 1000명 단위로 나눈다(작업 2 검토 반영)

### 2. 수료 처리 (신규)
`POST /api/v1/admin/sessions/{sessionId}/completions` (ADMIN, tag `CourseAdmin`)
- **요청:** `{ "employeeIds": [122, 123, 999] }` — `@NotEmpty`, `@Size(max = 500)`, 원소 `@NotNull @Positive`. 중복은 처음 것만 쓴다
- **200:** `CompletionResult`
  ```json
  { "processed": [122],
    "failed": [ { "employeeId": 123, "reason": "WAITING" }, { "employeeId": 999, "reason": "NOT_ENROLLED" } ] }
  ```
  | reason | 뜻 (수료 처리) |
  |---|---|
  | `ALREADY_COMPLETED` | 이미 수료 |
  | `WAITING` | 대기 신청(교육 대상 아님) |
  | `CANCELLED` | 취소된 신청만 있음 |
  | `NOT_ENROLLED` | 이 회차 신청 없음 |
- **400:** 빈 목록, 500명 초과, null·0 이하 ID
- **404:** 회차 없음
- **409 `SESSION_NOT_ENDED`:** 회차가 종료되지 않음(D-13)
- **409 `SESSION_NOT_STARTED`:** 종료됐지만 시작일이 오늘 이후(D-57)

### 3. 수료 취소 (신규)
`POST /api/v1/admin/sessions/{sessionId}/completions/cancel` (ADMIN, tag `CourseAdmin`)
- 요청·응답·오류는 2와 같다. COMPLETED → CONFIRMED(D-14)
  | reason | 뜻 (수료 취소) |
  |---|---|
  | `NOT_COMPLETED` | 확정 상태(수료 아님) |
  | `WAITING`, `CANCELLED`, `NOT_ENROLLED` | 2와 같음 |
- 회차 조건(D-57)도 같다. 종료된 회차에서만 수료가 생기므로 수료 취소도 같은 조건으로 둔다.

### 처리 순서 (수료·수료 취소 공통, `CompletionService`)
1. `@Transactional`. `findByIdForUpdate(sessionId)`로 회차 행 락(NFR-01: 같은 회차의 취소·승급과 직렬화). 없으면 404
2. 회차 상태가 ENDED가 아니면 409 `SESSION_NOT_ENDED`, 종료일(`ended_at`의 날짜)이 시작일보다 앞이면(폐강) 409 `SESSION_NOT_STARTED`
3. 요청 ID를 순서 유지하며 중복 제거
4. `findBySessionIdAndEmployeeIdIn(sessionId, ids)`로 대상 신청을 **한 번에** 읽는다
5. 사원별로 판정한다. 한 사원이 같은 회차에 여러 행(취소 후 재신청 등)을 가질 수 있으므로 우선순위로 고른다
   - 수료: CONFIRMED 있으면 `complete()` → processed / 없으면 COMPLETED → `ALREADY_COMPLETED`, WAITING → `WAITING`, CANCELLED만 → `CANCELLED`, 없음 → `NOT_ENROLLED`
   - 수료 취소: COMPLETED 있으면 `revertCompletion()` → processed / 없으면 CONFIRMED → `NOT_COMPLETED`, WAITING, CANCELLED, NOT_ENROLLED
6. 변경은 dirty checking으로 커밋. 결과의 processed·failed는 요청 순서를 따른다
- 엔티티 전이: `complete()`는 CONFIRMED에서만, `revertCompletion()`은 COMPLETED에서만. 그 밖은 `IllegalStateException`(서비스가 미리 걸러서 정상 흐름에서는 나지 않음)
- 수료 취소로 CONFIRMED가 되돌아와도 유일 인덱스(확정·대기 1건)와 충돌하지 않는다. 종료된 회차에는 새 신청이 없기 때문이다. 만약 충돌하면 DB 제약이 막고 트랜잭션 전체가 롤백된다.

## 트랜잭션·동시성
- 수료·수료 취소는 회차 행 락 안에서 한 트랜잭션. 같은 회차의 신청 취소(D-08: 종료 회차도 기한 안이면 취소 가능)와 동시에 와도 순서대로 처리된다.
- D-57 때문에 수료 가능한 회차는 시작일이 지났으므로 신청 취소(시작일 전까지, D-02)와 실제로 겹치지 않는다. 락은 규칙(NFR-01) 일관성을 위해 건다.
- 명단 조회는 `readOnly`, 락 없음.

## 테스트 시나리오
**엔티티 (단위)**
1. `complete`: CONFIRMED → COMPLETED, 그 밖 상태는 `IllegalStateException`
2. `revertCompletion`: COMPLETED → CONFIRMED, 그 밖은 예외

**CompletionService (`@SpringBootTest`, test 프로필, 롤백, 고정 시계)**
3. 종료 회차(시작일 어제): 확정 A·대기 B·신청 없음 C → processed [A], failed [B WAITING, C NOT_ENROLLED], A는 COMPLETED
4. 같은 A 다시 → `ALREADY_COMPLETED`
5. 취소만 있는 D → `CANCELLED`, 취소 후 재신청해 확정이 있는 E → processed
6. 중복 ID [A, A] → processed [A] 한 번
7. 모집 중 회차 → 409 `SESSION_NOT_ENDED`, 상태 불변
8. 종료됐지만 시작일 내일 → 409 `SESSION_NOT_STARTED`
9. 시작일 오늘 + 종료 → 처리됨(경계)
10. 수료 취소: 수료 A → CONFIRMED, 확정 F → `NOT_COMPLETED`
11. 없는 회차 → 404
12. 결과 순서가 요청 순서와 같다

**RosterFacade (`@SpringBootTest`, 통계)**
13. enrolled(확정·수료, 신청순), waiting(순번 1,2), 취소 제외, 사번·이름
14. 계정 없는 사원 ID → `employeeNo`·`name` null
15. `completionAvailable` true/false (종료·시작일 조합)
16. 쿼리 수: 신청 5행 이상에서 준비된 SQL이 3 이하(행 수와 무관)
17. 대기 순번이 FR-07 목록·단건(D-34)과 같다

**컨트롤러 (`@WebMvcTest` + `WebMvcSecurityTestConfig`)**
18. 명단·수료·수료 취소: 토큰 없음 401, 사원 403, 관리자 200
19. 빈 목록 400, 501명 400, 음수 ID 400
20. 409 본문에 `code`(`SESSION_NOT_ENDED`·`SESSION_NOT_STARTED`)

**OpenAPI**
21. 세 경로가 있고 bearerAuth를 요구한다(전역 기본, 덮어쓰지 않음)

## 위험과 확인할 점
- **권한:** 세 API 모두 `/api/v1/admin/**` 아래여야 한다(관리자 밖 경로로 만들면 로그인만으로 열린다).
- **부분 성공의 원자성:** processed에 든 사람은 모두 커밋되고 failed는 하나도 바뀌지 않아야 한다. 중간에 예외가 나면 전체 롤백.
- **N+1:** 사원별로 신청을 따로 읽거나, 명단에서 사원별로 이름을 따로 읽으면 안 된다(테스트 16).
- **파라미터 한도:** IN 절 사원 ID는 최대 500(D-59).
- **의존 방향:** `enrollment`·`course`에 `auth` import 없음, `auth`는 도메인 import 없음.

## 추가 변경 (2026-11-27, 열린 질문에 대한 개발자 답)
| 질문 | 답 | 반영 |
|---|---|---|
| D-57 폐강 해석(W-1) | 종료 시각 컬럼 추가 | D-57 변경, D-60 |
| "전체 처리"와 500명(W-2) | 정원 상한 500 | D-59 보완, D-61 |
| 남은 자리 표시 | 화면에서 종료 회차는 "종료"로 표시 | D-62 (화면 작업에서 구현) |
| D-58·D-59 | 그대로 확정 | requirements.md 표시 갱신 |

**스키마 (V5__session_ended_at_and_capacity_limit.sql)**
- `ALTER TABLE course_session ADD ended_at DATETIME2 NULL`
- 이미 `ENDED`인 행은 `ended_at = SYSDATETIME()`으로 채운다(D-60). 시작일이 지난 종료 회차는 수료 가능으로, 시작일이 아직 안 온 종료 회차(= 폐강)는 수료 불가로 판정된다.
- `CHECK ((status = 'ENDED' AND ended_at IS NOT NULL) OR (status <> 'ENDED' AND ended_at IS NULL))`
- 기존 `ck_course_session_capacity`를 지우고 `CHECK (capacity BETWEEN 1 AND 500)`로 다시 만든다. dev DB 최대 정원은 200이라 기존 데이터는 통과한다(2026-11-27 확인).
- **적용 결과(2026-11-27):** 공유 dev·test DB에 V5가 적용됐다. 종료 회차 5개에 종료 시각이 채워졌고, 시작일이 지난 3개(자바 기초 등)는 수료 가능, 시작일이 미래인 2개(FR-03 확인용 과정)는 폐강으로 판정된다. V5는 이미 적용됐으므로 고치지 않는다(체크섬). `ended_at`은 `DATETIME2`(정밀도 7)로 다른 테이블의 `DATETIME2(6)`과 다르지만 `LocalDateTime` 매핑과 검증에는 문제가 없어 그대로 둔다.

**코드**
- `CourseSession.end(LocalDateTime endedAt)`: 종료 시각을 받는다. 호출하는 쪽(`CourseAdminService`, `CourseDevDataInitializer`)이 `Clock`으로 넘긴다.
- `CourseSession.isCompletable()`: `ENDED && !endedAt.toLocalDate().isBefore(startDate)`. `CompletionService`와 `RosterFacade.completionAvailable`이 같은 판정을 쓴다(오늘 날짜 비교는 없어진다: 종료 시각은 과거이므로 시작일 ≤ 종료일이면 시작일 ≤ 오늘이다).
- 정원 상한: `CourseSession.validateCapacity`에 500 상한, `SessionRequest.capacity`에 `@Max(500)`, OpenAPI 설명 "1~500명".
- 명단 응답과 다른 API의 형식은 바꾸지 않는다(`ended_at`은 응답에 내보내지 않는다).

**테스트 (추가·변경)**
- 엔티티: `end`가 종료 시각을 남긴다, `isCompletable` — 시작일 당일 종료 true, 시작일 다음날 종료 true, 시작일 전날 종료(폐강) false, 종료 안 됨 false. 정원 501 → `IllegalArgumentException`.
- CompletionService: 시나리오 8을 "시작일 전에 종료(폐강)된 회차 → 409 `SESSION_NOT_STARTED`"로, 시나리오 9를 "시작일 당일 종료 → 처리됨"으로 바꾼다. 22. 폐강 회차는 시작일이 지난 시계에서도 409.
- RosterFacade 시나리오 15: 폐강 회차 `completionAvailable=false`.
- 컨트롤러: 23. 회차 등록·수정에 정원 501 → 400, 500 → 통과.

## 열린 질문 (개발자 복귀 후) — 2026-11-27 답변 완료, 위 "추가 변경" 참고
- **남은 자리 표시:** 남은 자리 = 정원 − 확정 수(D-33·D-43)라서, 종료 회차에서 수료 처리를 하면 과정 상세의 "남은 자리"가 늘어 보인다. 종료 회차라 신청은 막혀 있어 동작 문제는 없고 표시만 어색하다. 수료도 자리로 셀지(D-33 변경) 정해야 한다. 이번 범위에서는 바꾸지 않는다.
- D-58(명단을 facade에서 합침)과 D-59(최대 500명, 전체 = 화면이 모두 선택) 확인.
- **D-57 폐강 해석 (최종 검토 W-1):** 구현은 "요청한 날 기준 시작일 ≤ 오늘"만 본다. 회차 종료 시각을 저장하지 않아 폐강(시작일 전 종료)과 정상 종료를 구분하지 못한다. 그래서 시작일 전에 폐강한 회차도 시작일이 지나면 수료할 수 있다. 선택지: (a) `ended_at` 컬럼(마이그레이션)을 추가해 "종료일 ≥ 시작일"로 판정, (b) D-57 문장을 "요청 시점에 시작일 ≤ 오늘"로 고치고 폐강 회차의 수료는 관리자 책임으로 둠.
- **"전체 처리"와 500명 (최종 검토 W-2):** 정원이 500을 넘는 회차에서 화면이 확정자 전체를 한 번에 보내면 400이다. 정원 상한을 두거나, D-59에 "화면이 500명 단위로 나눠 보낸다"(부분 성공이라 다시 보내도 안전)를 적어야 Step 16 화면을 만들 수 있다.
- **락 증명:** 수료의 회차 행 락은 동시성 테스트로 증명되지 않는다. 신청 취소와는 날짜 조건(D-02·D-57)이 겹치지 않아 경쟁이 없고, 실제 경쟁은 같은 회차의 수료·수료 취소 동시 요청뿐이다. 필요하면 두 스레드 테스트를 추가한다.
- **회차 정원 상한:** 지금 정원은 1 이상이라는 하한만 있다. 상한이 없어 사원 조회를 1000명 단위로 나눠 대응했다. 정원 상한(예: 500)을 업무 규칙으로 둘지 정하면 분할이 필요 없어진다.
