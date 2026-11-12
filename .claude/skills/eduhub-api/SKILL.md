---
name: eduhub-api
description: EduHub 백엔드(backend/)에 REST API를 추가하거나 고칠 때 쓴다. 새 엔드포인트 추가, 기존 API의 요청·응답·오류 변경, 새 기능(FR-xx)의 백엔드 구현, 테이블·엔티티·DTO·Service·Controller 작업, 그에 따른 프론트 API 클라이언트(packages/api-client) 재생성이 대상이다. 프론트 화면만 고치는 작업에는 쓰지 않는다.
---

# EduHub 백엔드 API 추가 절차

기준 코드: `backend/src/main/java/com/example/eduhub/course` (CourseController, CourseQueryService, *Response, CourseNotFoundException)와 같은 이름의 테스트.

## 0. 시작 전
- `docs/requirements.md`에서 해당 FR과 D-xx를 확인한다. 규칙이 모호하면 추측하지 말고 묻고, 답을 D-xx로 추가한다.
- 패키지를 정한다: `course`(과정·회차, 정원), `enrollment`(신청·대기·취소·승급·수료). 의존은 `enrollment → course`만 허용(D-21).

## 1. Flyway (스키마가 바뀔 때만)
- `src/main/resources/db/migration/V{n}__{설명}.sql`을 새로 만든다. 이미 적용된 V 파일은 고치지 않는다.
- SQL Server 문법. 한글 컬럼은 `NVARCHAR`, 상태 enum은 `VARCHAR(20)` + `CHECK (status IN (...))`.
- 제약 이름 규칙: `pk_`, `fk_{테이블}_{대상}`, `ck_{테이블}_{컬럼}`, `ix_{테이블}_{컬럼}`. 상태 흐름·D-xx는 SQL 주석으로 남긴다.

## 2. 엔티티
- `ddl-auto: validate`이므로 컬럼 길이·nullable을 마이그레이션과 맞춘다. 한글 컬럼은 `@Nationalized`.
- `protected` 기본 생성자 + 정적 팩터리(`Course.create(...)`). setter 없이 상태 변경은 의미 있는 메서드(`close()`)로, 잘못된 전이는 `IllegalStateException`.

## 3. DTO (record)
- 응답: `{Name}Response` record + `static from(Entity)` / `of(...)`. 엔티티를 그대로 반환하지 않는다.
- 요청: `{Name}Request` record에 Bean Validation(`@NotBlank`, `@Size(max = 컬럼 길이)`, `@Positive` 등)을 붙인다. 메시지는 한글.
- 목록은 `common.api.PageResponse.from(page, XxxResponse::from)`으로 감싼다.
- 클래스 Javadoc에 대응 FR을 적는다. 예: `/** 과정 목록의 한 항목 (FR-01). */`

## 4. Repository
- `JpaRepository<Entity, Long>`. 조건 검색은 `@Query`(JPQL) + `@Param`, "null이면 조건 없음"은 `(:p is null or ...)`.
- 부분 일치는 서비스에서 `escapeLike` 후 `like :pattern escape '\\'` (D-20).
- 신청·취소·승급·정원 변경은 회차 행 비관적 락(`@Lock(PESSIMISTIC_WRITE)`) 조회 메서드를 쓴다(NFR-01).

## 5. Service (@Transactional 규칙)
- 조회 서비스는 클래스에 `@Transactional(readOnly = true)`. 쓰기 메서드는 메서드에 `@Transactional`을 따로 붙인다.
- 생성자 주입(Lombok 없음). Controller → Service → Repository 순서만 허용.
- 입력 정리(`trimToNull`), 정렬 필드 화이트리스트(`SORTABLE_FIELDS`) 검사는 서비스에서 한다.
- 오류는 도메인 예외로 던진다: 404는 `common.error.NotFoundException` 하위(`CourseNotFoundException`), 400은 `BadRequestException`. 새 상태 코드(예: 409)가 필요하면 `common.error`에 기반 예외와 `GlobalExceptionHandler` 메서드를 추가한다(common은 도메인 예외를 모른다).
- 두 도메인에 걸친 처리(D-10, D-11, D-12)는 상위 서비스가 한 트랜잭션에서 차례로 호출한다. 도메인 이벤트 금지.
- Javadoc에 FR·D-xx와 `@throws`를 적는다.

## 6. Controller
- `@RestController`, `@RequestMapping("/api/v1/{복수형}")`, 클래스에 `@Tag(name, description)`.
- 메서드마다 `@Operation(summary, description)`(한글, 기본값·제약 포함), 성공과 오류 응답을 모두 `@ApiResponse`로 적는다. 오류 응답은 다음 형태:
  ```java
  @ApiResponse(responseCode = "404", description = "과정이 없음",
      content = @Content(mediaType = "application/problem+json",
          schema = @Schema(implementation = ProblemDetail.class)))
  ```
- 파라미터: `@Parameter(description)`, 페이징은 `@ParameterObject @PageableDefault(size = 20, sort = "id", direction = DESC)`.
- 요청 본문은 `@Valid @RequestBody XxxRequest`. 생성은 `@ResponseStatus(HttpStatus.CREATED)`.
- 예외 → HTTP 상태(모두 ProblemDetail): `NotFoundException` 404, `BadRequestException` 400, Bean Validation 실패(`MethodArgumentNotValidException`) 400(`ResponseEntityExceptionHandler`가 처리).
- Controller는 서비스 한 번 호출하고 결과를 그대로 반환한다. 로직을 두지 않는다.

## 7. 테스트 (`src/test/java/.../{패키지}`)
- **Controller:** `@WebMvcTest(XxxController.class)` + `@ActiveProfiles("test")` + `@MockitoBean` 서비스. 요청 바인딩(ArgumentCaptor), 응답 JSON(`jsonPath`), 오류 시 상태 코드와 `application/problem+json`을 확인한다. 검증 실패 400도 넣는다.
- **Service / Repository:** `@DataJpaTest` + `@AutoConfigureTestDatabase(replace = NONE)` + `@ActiveProfiles("test")`, 서비스는 `@Import(XxxService.class)`. 실제 SQL Server(D-24), 롤백된다. H2·Testcontainers 금지.
- 공유 DB라서 테스트마다 고유 값(`"t-" + UUID 8자리`)으로 범위를 좁힌다. 저장 후 `flush()`·`clear()`하고 다시 읽어 확인한다.
- 메서드 이름: `{메서드}_{조건}_{기대}` (예: `findCourses_keyword_matchesTitlePartially`). 클래스 Javadoc에 무엇을 확인하는지 적는다.

## 8. 프론트 API 클라이언트 재생성
API 시그니처나 DTO가 바뀌었으면:
1. `backend/`에서 `./gradlew bootRun`으로 서버를 띄운다(8080).
2. `frontend/`에서 `npm run generate:api` (openapi-generator, typescript-axios → `packages/api-client/src`).
3. 생성 코드는 커밋한다. 직접 고치지 않는다. 바뀐 타입을 쓰는 화면이 있으면 `npm test`로 확인한다.

## 9. 검증 (완료 조건)
`backend/`에서 실행해 둘 다 통과해야 한다:
```bash
./gradlew spotlessApply test
```
- 실패하면 고치고 다시 돌린다. 테스트를 건너뛰거나 지우지 않는다.
- Swagger UI(`/swagger-ui.html`)에 새 API와 오류 응답이 보이는지 확인한다.
- 커밋 메시지: `feat({패키지}): {설명} (FR-xx)`.
