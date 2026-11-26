# FR-07 내 신청 내역 — 설계명세

## Context
FR-07은 "내 신청 내역(확정, 대기, 취소, 수료)을 조회한다"이다. 관련 결정은 다음과 같다.
- D-15: 불참·미수료 상태는 없다. 수료 처리되지 않은 확정자는 확정으로 남는다
- D-34: 대기 순번은 같은 회차의 대기 신청을 `(applied_at, id)` 오름차순으로 세운 위치이고, 저장하지 않고 계산한다
- D-01·D-02: 확정·대기 신청을 회차 시작 1일 전까지 취소할 수 있다(`startDate > 오늘`)
- D-08: 마감·종료 회차에서도 취소는 기한만 본다
- NFR-03·D-47·D-49: 사용자는 토큰에서만 얻는다(`CurrentUser`)
- NFR-02: N+1 쿼리 없음

**출발점:** NFR-03 인증(PR #15)이 머지된 main(`7b61d8d`). 브랜치 `feature/fr-07-my-enrollments`는 그 main에서 만들었다(개발자 결정 2026-11-26). 이미 있는 것:
- `enrollment` 테이블과 인덱스 `ux_enrollment_session_employee_active`, `ix_enrollment_session_status(session_id, status, applied_at, id)`
- `EnrollmentRepository.countWaitingAhead`(단건 순번 계산), `EnrollmentResponse`(단건 응답)
- `CurrentUser`, `/api/v1/me`, 접근 규칙(D-48: 공개 목록 밖은 로그인 필요)
- `Clock` 빈

**범위**
- 내 신청 내역 조회 API 1개
- 조회용 인덱스(Flyway V4)
- 프론트 API 클라이언트 재생성

**범위 밖**
- 화면(5회차 Step 15), FR-08 명단·수료 처리
- 페이지 나누기(D-54)

**상태:** 개발자 승인 2026-11-26. 구현계획은 [docs/plans/FR-07-my-enrollments.md](../plans/FR-07-my-enrollments.md).

## 결정 사항 (docs/requirements.md D-53~D-55)
| ID | 결정 | 근거 |
|---|---|---|
| D-53 | 내 신청 내역 API 경로는 `GET /api/v1/me/enrollments`다. 상태 필터는 선택 쿼리 파라미터 `status` 하나다(생략하면 전체) | D-47과 같은 규칙, 개발자 결정(2026-11-26) |
| D-54 | 내 신청 내역은 페이지 없이 전체 목록을 최근 신청순(`applied_at` 내림차순, 같으면 `id` 내림차순)으로 준다 | 한 사원의 신청은 많아야 수십 건. 늘어나면 그때 페이지를 붙인다 |
| D-55 | 응답에 `cancellable`을 넣는다. 상태가 확정·대기이고 회차 시작일이 오늘 이후(`startDate > 오늘`)이면 true다. 회차 상태(마감·종료)는 보지 않는다 | D-01·D-02·D-08과 같은 기준. 화면이 취소 버튼 표시를 이 값으로 정한다(개발자 결정 2026-11-26) |

## 패키지와 의존 방향
- 모두 `enrollment` 패키지에 둔다. 과정·회차 정보는 `course`의 엔티티(`CourseSession`, `Course`)를 JPQL에서 읽는다. `enrollment → course` 방향이라 D-21에 맞다.
- `course`는 바뀌지 않는다. `facade`도 쓰지 않는다(과정 쪽이 신청을 알 필요가 없는 조회).

## 스키마 (Flyway V4__enrollment_employee_index.sql)
```sql
-- FR-07 내 신청 내역: 사원별 최근 신청순 조회 (D-54)
CREATE INDEX ix_enrollment_employee_applied
    ON enrollment (employee_id, applied_at DESC, id DESC)
    INCLUDE (session_id, status);
```
- 대기 순번 하위 쿼리는 기존 `ix_enrollment_session_status`를 쓴다.
- 테이블 구조는 바꾸지 않는다.

## API

### 내 신청 내역 (신규)
`GET /api/v1/me/enrollments?status={CONFIRMED|WAITING|CANCELLED|COMPLETED}` (로그인 필요, tag `Enrollment`)
- **쿼리 파라미터:** `status` 선택. 없거나 빈 값(`status=`)이면 전체. 대소문자를 구분한다(`waiting`은 400).
- **200:** `MyEnrollmentResponse[]` (없으면 빈 배열)
  ```json
  [
    { "enrollmentId": 31, "sessionId": 7, "courseId": 3, "courseTitle": "React 입문",
      "startDate": "2026-12-17", "place": "본사 5층 세미나실", "sessionStatus": "RECRUITING",
      "status": "WAITING", "waitingNumber": 2, "appliedAt": "2026-11-26T10:00:00",
      "cancellable": true }
  ]
  ```
  | 필드 | 설명 |
  |---|---|
  | `enrollmentId`, `sessionId`, `courseId` | 식별자 |
  | `courseTitle`, `startDate`, `place`, `sessionStatus` | 과정 제목, 회차 시작일·장소·상태 |
  | `status` | 신청 상태 |
  | `waitingNumber` | 대기일 때만 순번(1부터, D-34). 그 밖에는 null |
  | `appliedAt` | 신청 시각 |
  | `cancellable` | D-55 |
- **400:** `status` 값이 enum이 아님 (기존 타입 불일치 처리, ProblemDetail)
- **401 `UNAUTHORIZED`:** 토큰 없음·위조·만료
- 응답에 `employeeId`는 넣지 않는다(본인 것만이라 필요 없음).

### 처리 순서
1. Controller: `CurrentUser.from(jwt).employeeId()`와 `status`를 서비스에 넘긴다.
2. `MyEnrollmentQueryService.find(employeeId, status)` (`@Transactional(readOnly = true)`)
   - 저장소에서 행 목록(프로젝션)을 **쿼리 한 번**으로 읽는다.
   - `today = LocalDate.now(clock)`로 `cancellable`을 계산해 `MyEnrollmentResponse`를 만든다.
3. 저장소 쿼리(JPQL, 개념):
   ```
   select e.id, s.id, c.id, c.title, s.startDate, s.place, s.status, e.status, e.appliedAt,
          (case when e.status = WAITING then
             (select count(w) from Enrollment w
               where w.sessionId = e.sessionId and w.status = WAITING
                 and (w.appliedAt < e.appliedAt or (w.appliedAt = e.appliedAt and w.id < e.id)))
           end)
   from Enrollment e
     join CourseSession s on s.id = e.sessionId
     join s.course c
   where e.employeeId = :employeeId and (:status is null or e.status = :status)
   order by e.appliedAt desc, e.id desc
   ```
   - `Enrollment`는 회차를 ID(`sessionId`)로만 갖고 있으므로 엔티티 조인(`join ... on`)을 쓴다.
   - 하위 쿼리는 "나보다 앞선 대기자 수"이고 순번은 그 값 + 1이다. 기존 `countWaitingAhead`와 같은 비교식을 써서 단건 조회(D-36)의 순번과 항상 같게 한다.
   - 결과는 인터페이스나 record 프로젝션으로 받는다. 엔티티를 응답으로 내보내지 않는다.

## 트랜잭션·동시성
- 조회 전용(`readOnly`)이고 락을 걸지 않는다. 신청·취소와 동시에 실행되면 그 순간의 커밋된 상태를 본다.
- 대기 순번은 조회 시점 값이다. 다음 조회에서 당겨질 수 있다(D-04).

## 테스트 시나리오
**MyEnrollmentQueryServiceTest / 저장소 (`@SpringBootTest` 또는 `@DataJpaTest`, test 프로필, 롤백)**
데이터: 고유 사원 3명(A, B, C), 과정 2개, 회차 3개(정원 1인 모집 중 회차 R1, 정원 10 회차 R2, 오늘 시작하는 회차 R3), 수료 행은 네이티브 INSERT.
1. 내 신청만 나온다(다른 사원 신청이 섞이지 않음)
2. 최근 신청순이고, `appliedAt`이 같으면 `id` 내림차순
3. 과정 제목·회차 시작일·장소·회차 상태가 맞다
4. 대기 순번: R1에 A 확정, B 대기, C 대기 → C의 `waitingNumber`는 2, B는 1. 확정·취소·수료 행은 null
5. 대기 순번이 단건 조회(`EnrollmentService.get`)의 값과 같다
6. `status=WAITING` 필터는 대기만, `status` 없으면 확정·대기·취소·수료 모두
7. `cancellable`: 시작일이 내일인 확정·대기 true, 시작일이 오늘(R3)이면 false, 취소·수료는 false. 마감 회차여도 기한 안이면 true(D-08)
8. 신청이 없으면 빈 목록
9. **쿼리 한 번:** Hibernate 통계(`generate_statistics`)로 조회 중 준비된 SQL 수가 1인지 확인(행이 여러 개, 대기 행 포함)

**컨트롤러 (`@WebMvcTest` + `WebMvcSecurityTestConfig`)**
10. 토큰 없음 → 401
11. 토큰의 사원 ID가 서비스로 넘어간다(`ArgumentCaptor`)
12. `status=WRONG` → 400
13. `status` 생략 → 서비스에 null

**OpenAPI**
14. `/v3/api-docs`에 `/api/v1/me/enrollments`가 있고 `bearerAuth`가 요구된다

## 위험과 확인할 점
- **N+1:** 행마다 회차·과정·순번을 다시 조회하는 구현이면 테스트 9가 실패해야 한다.
- **순번 규칙 불일치:** 목록과 단건의 순번 계산식이 다르면 같은 신청의 순번이 화면마다 달라진다. 테스트 5로 고정한다.
- **경로 보안:** `/api/v1/me/**`는 공개 목록(D-48·D-52)에 없으므로 로그인 필요다. 공개 목록에 넣지 않는다.
- **시간 경계:** `cancellable`의 오늘은 `Clock` 기준이고 D-02·D-30과 같은 비교(`startDate > today`)를 쓴다.
- **공유 DB:** 테스트는 고유 사원 ID와 롤백으로 다른 데이터와 섞이지 않게 한다. 쿼리는 사원 ID로만 거르므로 다른 테스트 데이터 영향이 없다.
