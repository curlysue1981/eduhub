# FR-08 회차 명단과 수료 처리 — 구현계획

**상태:** 개발자 부재 중 "계속 진행" 지시(2026-11-26)에 따라 메인 세션이 작성하고 진행. 개발자 복귀 후 검토 필요. 커밋 push·PR은 복귀 후 확인을 받는다.

- 설계명세: [docs/design/FR-08-roster-completion.md](../design/FR-08-roster-completion.md)
- 관련 결정: D-02, D-08, D-13~D-15, D-21, D-27, D-33, D-34, D-48, D-56~D-59, NFR-01~NFR-03
- 브랜치: `feature/fr-08-roster-completion` (origin/main `ca0e91e`)
- 진행 방식: 작업마다 implementer 구현 → reviewer 검토(심각·경고는 최대 2회 수정). 마지막에 critical-reviewer.

## 공통 규칙 (모든 작업)
- **명령 실행 위치:** `backend/`. Git Bash에서 `JAVA_HOME="$USERPROFILE/.jdks/azul-21.0.13.0.3"`를 붙인다. `.env`에 DB 접속 정보와 `EDUHUB_JWT_SECRET`이 있어야 한다.
- **완료 명령:** `./gradlew spotlessApply check`. 작업마다 기존 테스트가 모두 통과한 상태로 끝낸다.
- **Gradle 잠금:** "daemon stopped"나 `build/test-results` 삭제 실패는 테스트 실패가 아니다. `./gradlew --stop` 후 다시 실행한다.
- **코드 규칙:** `.claude/skills/eduhub-api/SKILL.md`. 생성자 주입, DTO 응답, Javadoc에 FR·D-xx, 테스트 이름 `{메서드}_{조건}_{기대}`.
- **공유 DB 테스트:** 고유 사원 ID(큰 랜덤)·고유 과정 제목, `@Transactional` 롤백. 수료 행 직접 생성이 필요하면 엔티티 전이(`complete()`)를 쓴다.
- **의존 방향:** `enrollment`·`course`는 `auth`를 import하지 않는다. `auth`는 도메인을 import하지 않는다. `facade`만 셋을 함께 쓴다.
- **범위:** 작업에 적힌 파일만 바꾼다. 그 밖이 필요하면 멈추고 보고한다. 커밋하지 않는다.

---

## 작업 1. 엔티티 전이와 수료·수료 취소 서비스
**변경 파일**
- `enrollment/Enrollment.java`: `public void complete()`(CONFIRMED → COMPLETED, D-13), `public void revertCompletion()`(COMPLETED → CONFIRMED, D-14). 그 밖 상태는 `IllegalStateException`. 클래스 Javadoc의 전이 설명 갱신.
- `enrollment/EnrollmentRepository.java`: `List<Enrollment> findBySessionIdAndEmployeeIdIn(Long sessionId, Collection<Long> employeeIds)` (회차 락 안에서만 호출한다는 Javadoc)
- `enrollment/EnrollmentErrorCode.java`: `SESSION_NOT_ENDED`("종료된 회차에서만 수료 처리할 수 있습니다", D-13), `SESSION_NOT_STARTED`("회차 시작일 전에는 수료 처리할 수 없습니다", D-57)와 팩터리 메서드(기존 방식)
- 신규 `enrollment/CompletionFailureReason.java`: enum `ALREADY_COMPLETED, NOT_COMPLETED, WAITING, CANCELLED, NOT_ENROLLED`
- 신규 `enrollment/CompletionResult.java`: record `(List<Long> processed, List<Failure> failed)`, 중첩 record `Failure(Long employeeId, CompletionFailureReason reason)`
- 신규 `enrollment/CompletionService.java`
  - 생성자: `EnrollmentRepository`, `CourseSessionRepository`, `Clock`
  - `@Transactional public CompletionResult complete(Long sessionId, List<Long> employeeIds)`
  - `@Transactional public CompletionResult revertCompletion(Long sessionId, List<Long> employeeIds)`
  - 설계명세 "처리 순서" 1~6. 회차 없음은 기존 `SessionNotFoundException`. 공통 부분은 private 메서드로.
  - 판정 우선순위는 설계명세 5번 그대로.

**테스트**
- `enrollment/EnrollmentTest.java`에 추가: `complete_confirmed_becomesCompleted`, `complete_waiting_throws`, `revertCompletion_completed_becomesConfirmed`, `revertCompletion_confirmed_throws`
- 신규 `enrollment/CompletionServiceTest.java` (`@SpringBootTest(webEnvironment = NONE)`, test 프로필, `@Transactional`, `MyEnrollmentQueryServiceTest`와 같은 `@Primary` 고정 시계 방식): 설계명세 시나리오 3~12를 각 메서드로. 종료 회차는 `CourseSession.create` 후 `end()`, 시작일은 고정 시계 기준(어제·오늘·내일). 상태 확인은 `em.flush(); em.clear();` 후 다시 읽는다.

**완료 확인:** `./gradlew spotlessApply test --tests "*CompletionServiceTest" --tests "*EnrollmentTest"` 후 `./gradlew check`

---

## 작업 2. 사원 요약 조회와 명단 facade
**변경 파일**
- 신규 `auth/EmployeeSummary.java`: record `(Long employeeId, String employeeNo, String name)`
- 신규 `auth/EmployeeQueryService.java`: `@Transactional(readOnly = true) Map<Long, EmployeeSummary> findSummaries(Collection<Long> employeeIds)` — 빈 입력이면 빈 맵(쿼리 없음). 한 번의 조회(`findAllById` 또는 프로젝션 쿼리). Javadoc: "도메인 밖(facade)에 공개하는 읽기 전용 API, D-58".
- `auth/EmployeeRepository.java`: 필요하면 프로젝션 조회 추가(비밀번호 해시를 읽지 않도록 `select new …EmployeeSummary(...) where id in :ids` 권장)
- 신규 `enrollment/RosterRow.java`: record `(Long enrollmentId, Long employeeId, EnrollmentStatus status, LocalDateTime appliedAt)`
- `enrollment/EnrollmentRepository.java`: `List<RosterRow> findRosterRows(Long sessionId)` — 상태 CONFIRMED·COMPLETED·WAITING, `order by appliedAt, id` (JPQL 생성자 표현식)
- `enrollment/EnrollmentService.java` 또는 신규 `enrollment/RosterQueryService.java`: `@Transactional(readOnly = true) List<RosterRow> findRosterRows(Long sessionId)` (facade가 Repository를 직접 부르지 않도록)
- `course` 쪽: 회차+과정을 한 번에 읽는 조회가 이미 있으면 쓰고, 없으면 `CourseSessionRepository`에 `@Query("select s from CourseSession s join fetch s.course where s.id = :id")` 추가 + `course`의 기존 조회 서비스에 공개 메서드 추가(facade가 Repository 직접 호출 금지)
- 신규 `facade/RosterResponse.java`: 설계명세 1번 응답 record(중첩 `RosterEntry`: enrollmentId, employeeId, employeeNo, name, status, appliedAt, waitingNumber)
- 신규 `facade/RosterFacade.java`: `@Transactional(readOnly = true) RosterResponse roster(Long sessionId)`
  - 회차(+과정) 1회 → 신청 행 1회 → 사원 요약 1회 → 합치기. `completionAvailable` = ENDED && `!startDate.isAfter(today)`(Clock)
  - 대기 순번은 waiting 목록 위치 + 1
- `facade/package-info.java`: facade → auth 사용 목적에 "명단의 사원 정보(D-58)" 추가

**테스트**
- 신규 `auth/EmployeeQueryServiceTest.java`: 여러 ID 한 번에, 없는 ID는 맵에 없음, 빈 입력 빈 맵
- 신규 `facade/RosterFacadeTest.java` (`@SpringBootTest(webEnvironment = NONE, properties = generate_statistics=true)`, 고정 시계): 설계명세 시나리오 13~17. 사원은 테스트에서 `Employee.create`로 고유 사번(`T`+랜덤)을 만들어 저장.

**완료 확인:** `./gradlew spotlessApply check`

---

## 작업 3. API(Controller·OpenAPI)
**변경 파일**
- 신규 `enrollment/CompletionRequest.java`: record `(@NotEmpty @Size(max = 500) List<@NotNull @Positive Long> employeeIds)`
- 신규 `enrollment/CompletionController.java`: `@RequestMapping("/api/v1/admin/sessions/{sessionId}/completions")`, tag `CourseAdmin`
  - `POST` → `complete`, `POST /cancel` → `revertCompletion`
  - OpenAPI: 200, 400(ProblemDetail), 401·403(CodedProblemDetail, 기존 관리자 컨트롤러와 같은 클래스 수준 문서), 404, 409(CodedProblemDetail, code 설명)
- 신규 `facade/RosterController.java`: `GET /api/v1/admin/sessions/{sessionId}/roster`, tag `CourseAdmin`, 200·401·403·404 문서
- 컨트롤러는 서비스·facade만 호출한다.

**테스트**
- 신규 `enrollment/CompletionControllerTest.java`, `facade/RosterControllerTest.java` (`@WebMvcTest` + `@Import(WebMvcSecurityTestConfig.class)`, 서비스 `@MockitoBean`): 설계명세 18~20
- `common/error/OpenApiCodedProblemTest.java`에 추가: 시나리오 21

**완료 확인:** `./gradlew spotlessApply check`

---

## 작업 4. 문서와 API 클라이언트 (메인 세션)
- `docs/requirements.md`: D-56~D-59
- `CLAUDE.md`: 현재 단계에 "명단·수료 API(FR-08)" 추가
- `README.md`: 관리자 토큰으로 명단·수료 호출 예시
- dev 서버를 띄워 `npm run generate:api`(JDK 21), `npm test`, `npx tsc -b apps/course-mfe`. 생성 코드 diff가 추가만인지 확인. 서버는 다시 내린다.
- dev 서버에서 A0001 토큰으로 "자바 기초" 종료 회차 명단 → E1001 수료 → 다시 수료(ALREADY_COMPLETED) → 수료 취소 → 확정 복귀 확인. **확인 후 dev DB 상태를 원래대로(확정) 돌려 둔다.**

---

## 작업 5. 회차 종료 시각과 정원 상한 (2026-11-27 추가, D-57·D-60·D-61)
설계명세의 "추가 변경(2026-11-27)"을 구현한다.

**변경 파일**
- 신규 `db/migration/V5__session_ended_at_and_capacity_limit.sql`: `ended_at DATETIME2 NULL` 추가, 기존 ENDED 행 채우기, 상태·종료 시각 CHECK, 정원 CHECK 1~500으로 교체(제약 이름 `ck_course_session_ended_at`, `ck_course_session_capacity` 유지)
- `course/CourseSession.java`: `endedAt` 필드, `end(LocalDateTime endedAt)`(null이면 `IllegalArgumentException`), `isCompletable()`, `getEndedAt()`, `validateCapacity` 상한 500(상수 `MAX_CAPACITY = 500` 공개)
- `course/CourseAdminService.java`: `Clock` 주입(없으면), `session.end(LocalDateTime.now(clock))`
- `course/CourseDevDataInitializer.java`: 같은 방식(`Clock` 사용)
- `course/SessionRequest.java`: `@Max(CourseSession.MAX_CAPACITY)`, 스키마 설명 "정원. 1~500명"
- `enrollment/CompletionService.java`: 날짜 비교를 `session.isCompletable()`로 바꾼다(종료 아님 → `SESSION_NOT_ENDED`를 먼저 판정). Javadoc 갱신. `Clock`이 더 필요 없으면 제거
- `facade/RosterFacade.java`: `completionAvailable`을 회차의 같은 판정으로. 필요하면 `course/SessionWithCourse`에 `completable` 필드 추가(엔티티를 facade에 노출하지 않는 기존 방식 유지)
- 기존 테스트의 `end()` 호출을 `end(시각)`으로 바꾼다(`CourseAdminServiceTest`, `CompletionServiceTest`, `EnrollmentServiceTest`, `DevEnrollmentDataInitializerTest`, `RosterFacadeTest`, `SessionAdminFacadeTest` 등)

**테스트:** 설계명세 "추가 변경"의 테스트 목록. 기존 테스트 전부 통과.

**완료 확인:** `./gradlew spotlessApply check`, 그다음 메인 세션이 API 클라이언트 재생성(설명 문구만 바뀌어야 함)과 `npm test`, `npx tsc -b apps/course-mfe`

## 작업 순서
```
1 → 2 → 3 → 4 → (2026-11-27 추가) 5
```
- 1·2는 `EnrollmentRepository`를 함께 고치므로 순서대로. 3은 1·2의 서비스를 쓴다.
- 작업 4 다음 critical-reviewer.
- 생성 코드를 뺀 diff가 1,000줄을 넘으면 기록해 두고 개발자 복귀 후 보고한다(개발자 부재).

## 위험 영역 (critical-reviewer 중점)
1. **권한:** 세 API가 `/api/v1/admin/**` 아래인지, 사원 403·익명 401
2. **락과 원자성:** 수료·수료 취소가 회차 행 락 안의 한 트랜잭션인지, 부분 성공에서 failed 대상이 바뀌지 않는지
3. **판정 규칙:** 사원별 다중 행 우선순위, 중복 ID, 요청 순서 유지, D-57 경계(오늘 시작)
4. **N+1:** 수료는 신청 조회 1회, 명단은 3회 이하
5. **의존 방향:** `enrollment`·`course`에 `auth` import 없음, facade가 Repository를 직접 부르지 않음
6. **비밀 노출:** 사원 요약 조회가 `password_hash`를 읽지 않는지
7. **대기 순번 일관성:** 명단의 순번이 FR-07·단건과 같은 규칙인지
8. **API 계약:** 기존 관리자 API·신청 API 불변(생성 코드 diff가 추가만인지)
