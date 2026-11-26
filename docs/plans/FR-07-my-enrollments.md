# FR-07 내 신청 내역 — 구현계획

**상태:** 개발자 승인 2026-11-26.

- 설계명세: [docs/design/FR-07-my-enrollments.md](../design/FR-07-my-enrollments.md)
- 관련 결정: D-01, D-02, D-04, D-08, D-15, D-21, D-34, D-36, D-47~D-49, D-52, D-53~D-55, NFR-02, NFR-03
- 브랜치: `feature/fr-07-my-enrollments` (origin/main `7b61d8d`, PR #15 머지 후)
- 진행 방식(CLAUDE.md 개발 진행 절차):
  - 작업 하나마다 implementer가 구현하고 reviewer가 검토한다. 심각·경고 지적은 최대 2회 고친다.
  - 모든 작업이 끝나면 critical-reviewer가 설계명세, 전체 diff, 1차 검토 결과를 본다.

## 공통 규칙 (모든 작업)
- **명령 실행 위치:** `backend/`. 이 PC는 `JAVA_HOME`이 JDK 8이므로 Git Bash 기준 앞에 `JAVA_HOME="$USERPROFILE/.jdks/azul-21.0.13.0.3"`를 붙인다. `.env`에 DB 접속 정보와 `EDUHUB_JWT_SECRET`이 있어야 한다.
- **완료 명령:** `./gradlew spotlessApply check`. 작업마다 기존 테스트가 모두 통과한 상태로 끝낸다.
- **Gradle 잠금:** 종료 훅의 테스트와 겹쳐 `build/test-results` 잠금이나 "daemon stopped"가 나면 테스트 실패가 아니다. `./gradlew --stop` 후 다시 실행한다.
- **코드 규칙:** `.claude/skills/eduhub-api/SKILL.md`를 따른다.
  - 생성자 주입, 엔티티를 응답으로 내보내지 않음(DTO·프로젝션)
  - Javadoc에 FR·D-xx를 적는다
  - 테스트 메서드 이름은 `{메서드}_{조건}_{기대}`
  - 공유 DB이므로 테스트마다 고유 사원 ID(큰 랜덤 값)와 고유 과정 제목을 쓰고 롤백한다
- **테스트 데이터:** 확정·대기 행은 `Enrollment.confirm`·`Enrollment.waitlist(…, appliedAt)`, 취소는 엔티티 `cancel()`, 수료(COMPLETED) 행만 네이티브 INSERT(기존 `EnrollmentServiceTest` 방식).
- **의존 방향:** `enrollment → course`만. `course`·`auth`·`facade`는 바꾸지 않는다.
- **범위:** 작업에 적힌 파일만 바꾼다. 다른 파일을 바꿔야 하면 멈추고 보고한다.

---

## 작업 1. 인덱스와 조회 쿼리·서비스
**변경 파일**
- 신규 `src/main/resources/db/migration/V4__enrollment_employee_index.sql`: 설계명세 "스키마" 그대로.
- 신규 `enrollment/MyEnrollmentRow.java`: 저장소 프로젝션(record). 필드: `enrollmentId`, `sessionId`, `courseId`, `courseTitle`, `startDate`, `place`, `sessionStatus`(`course.SessionStatus`), `status`, `appliedAt`, `waitingAhead`(`Long`, 대기가 아니면 null).
- `enrollment/EnrollmentRepository.java`
  - `List<MyEnrollmentRow> findMyEnrollments(@Param("employeeId") Long employeeId, @Param("status") EnrollmentStatus status)`
  - JPQL 생성자 표현식(`select new …MyEnrollmentRow(…)`)으로 설계명세 "처리 순서 3"의 쿼리. 회차는 `join CourseSession s on s.id = e.sessionId`, 과정은 `join s.course c`.
  - 대기 하위 쿼리의 비교식은 `countWaitingAhead`와 글자 그대로 같은 조건(`w.appliedAt < e.appliedAt or (w.appliedAt = e.appliedAt and w.id < e.id)`)을 쓴다. Javadoc에 "countWaitingAhead와 같은 규칙(D-34). 바꿀 때 둘 다 바꾼다"를 적는다.
  - Javadoc: FR-07, D-54(정렬), NFR-02(쿼리 한 번).
- 신규 `enrollment/MyEnrollmentResponse.java`: 설계명세 응답 표의 record. `waitingNumber`·`cancellable`에 `@Schema` 설명. `static MyEnrollmentResponse of(MyEnrollmentRow row, LocalDate today)`
  - `waitingNumber`: 상태가 WAITING이면 `waitingAhead + 1`, 아니면 null
  - `cancellable`: 상태가 CONFIRMED·WAITING이고 `row.startDate().isAfter(today)` (D-55)
- 신규 `enrollment/MyEnrollmentQueryService.java`
  - 생성자: `EnrollmentRepository`, `Clock`
  - `@Transactional(readOnly = true) public List<MyEnrollmentResponse> find(Long employeeId, EnrollmentStatus status)`: 저장소 결과를 `LocalDate.now(clock)`로 변환.

**테스트**
- 신규 `enrollment/MyEnrollmentQueryServiceTest.java` (`@SpringBootTest(webEnvironment = NONE, properties = "spring.jpa.properties.hibernate.generate_statistics=true")`, test 프로필, `@Transactional`)
  - `Clock`은 `@MockitoBean`이나 테스트 설정으로 고정한다(기존 테스트의 고정 시계 방식이 있으면 그것을 따른다).
  - 설계명세 테스트 시나리오 1~9를 각각 메서드로:
    - `find_returnsOnlyMyEnrollments`
    - `find_ordersByAppliedAtDescThenIdDesc`
    - `find_includesCourseAndSessionInfo`
    - `find_waiting_hasWaitingNumber_othersNull`
    - `find_waitingNumber_matchesSingleGet` (`EnrollmentService.get`과 비교)
    - `find_statusFilter_returnsOnlyThatStatus`, `find_noStatus_returnsAllFourStatuses`
    - `find_cancellable_followsStartDateAndStatus` (내일 true, 오늘 false, 취소·수료 false, 마감 회차 기한 안 true)
    - `find_noEnrollments_returnsEmpty`
    - `find_executesSingleSqlStatement`: `em.flush(); em.clear();` 후 통계 초기화 → `find` → `getPrepareStatementCount() == 1` (기존 `CourseDetailFacadeTest`의 통계 사용법을 따른다). 대기 행을 포함한 3행 이상에서 확인.

**완료 확인:** `./gradlew spotlessApply test --tests "*MyEnrollmentQueryServiceTest"` 후 `./gradlew check` (V4 적용·스키마 validate 포함)

---

## 작업 2. API(Controller·OpenAPI)
**변경 파일**
- `enrollment/EnrollmentController.java`
  - 생성자에 `MyEnrollmentQueryService` 추가.
  - `@GetMapping("/me/enrollments")` (클래스 `@RequestMapping("/api/v1")` 아래) `List<MyEnrollmentResponse> getMyEnrollments(@RequestParam(required = false) EnrollmentStatus status, @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt)` → `CurrentUser.from(jwt).employeeId()`.
  - OpenAPI: `@Operation`(요약 "내 신청 내역", 설명에 D-53~D-55), 응답 200(배열 스키마), 400(ProblemDetail, 잘못된 status), 401(CodedProblemDetail). `status` 파라미터 설명.
  - 기존 3개 메서드는 바꾸지 않는다.

**테스트**
- `enrollment/EnrollmentControllerTest.java`에 추가(`@MockitoBean MyEnrollmentQueryService`)
  - `getMyEnrollments_noToken_401` (+ `verifyNoInteractions`)
  - `getMyEnrollments_passesTokenEmployeeIdAndStatus` (`status=WAITING`, 사원 77L, `ArgumentCaptor`)
  - `getMyEnrollments_noStatus_passesNull`
  - `getMyEnrollments_invalidStatus_400`
  - `getMyEnrollments_returnsJsonFields` (`waitingNumber` null 직렬화, `cancellable`)
- `common/error/OpenApiCodedProblemTest.java`에 추가: `/api/v1/me/enrollments` 경로가 있고 operation의 `security`가 비어 있지 않다(bearerAuth 요구).

**완료 확인:** `./gradlew spotlessApply check`

---

## 작업 3. 문서
**변경 파일**
- `docs/requirements.md`: D-53~D-55 (설계 승인 시 이미 추가되어 있으면 건너뜀)
- `CLAUDE.md`: 현재 단계 문장에 "내 신청 내역 API(FR-07, Flyway V4)" 추가
- `README.md`: API 예시가 있는 절에 `GET /api/v1/me/enrollments` 호출 예시 한 줄(토큰 필요)

**완료 확인:** 링크·D 번호 확인 (코드 변경 없음)

---

## 작업 4. 프론트 API 클라이언트 재생성
**변경 파일:** `frontend/packages/api-client/src/**` (생성 코드만, 직접 고치지 않는다)

**절차**
1. 8080에 서버가 떠 있으면 내리고, `backend`에서 이 브랜치로 `bootRun`(dev)을 다시 띄운다(메인 세션이 해도 된다).
2. `frontend`에서 JDK 21을 지정하고 `npm run generate:api`(README "준비" 4번).

**확인**
- 새로 생기는 것: `EnrollmentApi.getMyEnrollments`(이름은 생성기 결과), `MyEnrollmentResponse` 타입
- `AuthApi`, `CourseApi`, `CourseAdminApi`, 기존 `EnrollmentApi` 3개 메서드 시그니처가 바뀌지 않은 것
- `frontend`에서 `npm test`, `npx tsc -b apps/course-mfe`

**완료 확인:** 프론트 테스트·타입 검사 통과, 생성 코드 diff 요약을 보고에 첨부한다.

---

## 작업 순서
```
1 → 2 → 3 → 4
```
- 한 세션에서 차례로 한다. 1·2는 같은 저장소·서비스를 쓰고, 4는 2가 끝나야 스펙이 나온다. 3은 2와 병렬이 가능하지만 작아서 따로 나누지 않는다.
- 각 작업이 끝나면 reviewer가 검토한다. 작업 4 다음에 critical-reviewer에게 설계명세, 전체 diff, 1차 검토 결과를 넘긴다.
- **CLAUDE.md 절차 5:** 작업 1은 마이그레이션·저장소·서비스 여러 계층에 걸친다. 이 계획 승인이 곧 해당 범위의 승인이다. 생성 코드를 뺀 diff가 1,000줄을 넘으면 그때 다시 보고한다.

## 위험 영역 (critical-reviewer 중점)
1. **N+1·쿼리 수:** 목록 조회가 정말 SQL 하나인지(테스트 9), 응답 변환 중에 지연 로딩이 일어나지 않는지(프로젝션 사용).
2. **순번 일관성:** 목록 하위 쿼리와 `countWaitingAhead`의 비교식이 같은지, 같은 시각 신청의 `id` 동률 처리가 같은지.
3. **사용자 출처:** 사원 ID가 토큰에서만 오는지(쿼리 파라미터·본문 없음), 다른 사원의 신청이 섞일 길이 없는지.
4. **경로 보안:** `/api/v1/me/enrollments`가 공개 경로(D-48·D-52의 `PUBLIC_PATHS`)에 들어가지 않았는지, 토큰 없음 401.
5. **cancellable 기준:** D-02·D-30과 같은 `startDate > today`(Clock)인지, 회차 상태를 보지 않는지(D-08), 서비스의 실제 취소 판단과 어긋나지 않는지.
6. **인덱스:** V4가 SQL Server 문법에 맞고(`DESC`, `INCLUDE`), 기존 V1~V3를 건드리지 않았는지. 실행 계획에서 `ix_enrollment_employee_applied`를 쓰는지(ehubdb MCP `explain_query`로 확인 가능).
7. **API 계약 회귀:** 기존 신청 API·Auth API의 경로·operationId·tag가 그대로인지(작업 4 diff).
8. **의존 방향:** `course`에 `enrollment` import가 없는지, `enrollment`에 `facade`·`auth` import가 없는지.
