package com.example.eduhub.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.api.PageResponse;
import com.example.eduhub.common.config.ClockConfig;
import com.example.eduhub.common.error.BadRequestException;
import com.example.eduhub.common.error.ConflictException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

/**
 * 관리자 과정·회차 등록, 수정, 종료(FR-03)를 개발 SQL Server(D-24)에서 확인한다. 테스트 데이터는 롤백된다.
 *
 * <p>공유 DB에 다른 데이터가 있을 수 있으므로 테스트마다 고유한 분류 값({@link #category})을 쓴다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CourseAdminService.class, CourseQueryService.class, ClockConfig.class})
@ActiveProfiles("test")
class CourseAdminServiceTest {

  private static final LocalDate TOMORROW = LocalDate.now().plusDays(1);
  private static final LocalDate YESTERDAY = LocalDate.now().minusDays(1);

  @Autowired private CourseAdminService courseAdminService;
  @Autowired private CourseQueryService courseQueryService;
  @Autowired private TestEntityManager entityManager;

  private String category;

  @BeforeEach
  void setUp() {
    category = "t-" + UUID.randomUUID().toString().substring(0, 8);
  }

  @Test
  void createCourse_savesOpenCourseWithTrimmedValues() {
    CourseDetailResponse created =
        courseAdminService.createCourse(new CourseRequest("  자바 기초 ", " " + category, "  "));
    flushAndClear();

    Course saved = entityManager.find(Course.class, created.id());
    assertThat(saved.getTitle()).isEqualTo("자바 기초");
    assertThat(saved.getCategory()).isEqualTo(category);
    assertThat(saved.getDescription()).isNull();
    assertThat(saved.getStatus()).isEqualTo(CourseStatus.OPEN);
    assertThat(created.sessions()).isEmpty();
  }

  @Test
  void updateCourse_changesInfo() {
    Course course = saveCourse();

    CourseDetailResponse updated =
        courseAdminService.updateCourse(
            course.getId(), new CourseRequest("새 제목", category, "새 설명"));

    assertThat(updated.title()).isEqualTo("새 제목");
    assertThat(updated.description()).isEqualTo("새 설명");
  }

  @Test
  void updateCourse_closedCourse_throwsConflict() {
    Course course = saveCourse();
    course.close();
    flushAndClear();

    assertThatThrownBy(
            () ->
                courseAdminService.updateCourse(
                    course.getId(), new CourseRequest("새 제목", category, null)))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void updateCourse_notFound_throwsCourseNotFound() {
    assertThatThrownBy(
            () ->
                courseAdminService.updateCourse(
                    Long.MAX_VALUE, new CourseRequest("제목", category, null)))
        .isInstanceOf(CourseNotFoundException.class);
  }

  @Test
  void closeCourse_endsAllNotEndedSessions() {
    Course course = saveCourse();
    CourseSession recruiting = saveSession(course);
    CourseSession closed = saveSession(course);
    closed.closeRegistration();
    CourseSession ended = saveSession(course);
    ended.end(LocalDateTime.now());
    flushAndClear();

    CourseDetailResponse result = courseAdminService.closeCourse(course.getId());
    flushAndClear();

    assertThat(result.status()).isEqualTo(CourseStatus.CLOSED);
    assertThat(result.sessions())
        .extracting(SessionResponse::status)
        .containsOnly(SessionStatus.ENDED)
        .hasSize(3);
    assertThat(entityManager.find(CourseSession.class, recruiting.getId()).getStatus())
        .isEqualTo(SessionStatus.ENDED);
    assertThat(entityManager.find(CourseSession.class, closed.getId()).getStatus())
        .isEqualTo(SessionStatus.ENDED);
  }

  @Test
  void closeCourse_alreadyClosed_throwsConflict() {
    Course course = saveCourse();
    courseAdminService.closeCourse(course.getId());

    assertThatThrownBy(() -> courseAdminService.closeCourse(course.getId()))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void addSession_createsRecruitingSession() {
    Course course = saveCourse();

    SessionResponse added =
        courseAdminService.addSession(course.getId(), new SessionRequest(TOMORROW, " 본사 3층 ", 20));

    assertThat(added.id()).isNotNull();
    assertThat(added.place()).isEqualTo("본사 3층");
    assertThat(added.capacity()).isEqualTo(20);
    assertThat(added.status()).isEqualTo(SessionStatus.RECRUITING);
  }

  @Test
  void addSession_today_isAllowed() {
    Course course = saveCourse();

    SessionResponse added =
        courseAdminService.addSession(
            course.getId(), new SessionRequest(LocalDate.now(), "장소", 10));

    assertThat(added.startDate()).isEqualTo(LocalDate.now());
  }

  @Test
  void addSession_pastDate_throwsBadRequest() {
    Course course = saveCourse();

    assertThatThrownBy(
            () ->
                courseAdminService.addSession(
                    course.getId(), new SessionRequest(YESTERDAY, "장소", 10)))
        .isInstanceOf(BadRequestException.class);
  }

  @Test
  void addSession_closedCourse_throwsConflict() {
    Course course = saveCourse();
    course.close();
    flushAndClear();

    assertThatThrownBy(
            () ->
                courseAdminService.addSession(
                    course.getId(), new SessionRequest(TOMORROW, "장소", 10)))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void updateSession_changesStartDatePlaceAndCapacity() {
    CourseSession session = saveSession(saveCourse());

    SessionResponse updated =
        courseAdminService.updateSession(
            session.getId(), new SessionRequest(TOMORROW.plusDays(5), "새 장소", 30));

    assertThat(updated.startDate()).isEqualTo(TOMORROW.plusDays(5));
    assertThat(updated.place()).isEqualTo("새 장소");
    assertThat(updated.capacity()).isEqualTo(30);
  }

  @Test
  void updateSession_pastStartDateUnchanged_isAllowed() {
    Course course = saveCourse();
    CourseSession session = CourseSession.create(course, YESTERDAY, "장소", 10);
    entityManager.persist(session);
    flushAndClear();

    SessionResponse updated =
        courseAdminService.updateSession(session.getId(), new SessionRequest(YESTERDAY, "장소", 5));

    assertThat(updated.capacity()).isEqualTo(5);
  }

  @Test
  void updateSession_changeToPastDate_throwsBadRequest() {
    CourseSession session = saveSession(saveCourse());

    assertThatThrownBy(
            () ->
                courseAdminService.updateSession(
                    session.getId(), new SessionRequest(YESTERDAY, "장소", 10)))
        .isInstanceOf(BadRequestException.class);
  }

  @Test
  void updateSession_endedSession_throwsConflict() {
    CourseSession session = saveSession(saveCourse());
    session.end(LocalDateTime.now());
    flushAndClear();

    assertThatThrownBy(
            () ->
                courseAdminService.updateSession(
                    session.getId(), new SessionRequest(TOMORROW, "장소", 10)))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void updateSession_notFound_throwsSessionNotFound() {
    assertThatThrownBy(
            () ->
                courseAdminService.updateSession(
                    Long.MAX_VALUE, new SessionRequest(TOMORROW, "장소", 10)))
        .isInstanceOf(SessionNotFoundException.class);
  }

  @Test
  void closeRegistration_recruitingToClosed_thenSecondCallConflicts() {
    CourseSession session = saveSession(saveCourse());

    SessionResponse result = courseAdminService.closeRegistration(session.getId());

    assertThat(result.status()).isEqualTo(SessionStatus.REGISTRATION_CLOSED);
    assertThatThrownBy(() -> courseAdminService.closeRegistration(session.getId()))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void endSession_fromRegistrationClosed_thenSecondCallConflicts() {
    CourseSession session = saveSession(saveCourse());
    courseAdminService.closeRegistration(session.getId());

    SessionResponse result = courseAdminService.endSession(session.getId());

    assertThat(result.status()).isEqualTo(SessionStatus.ENDED);
    assertThatThrownBy(() -> courseAdminService.endSession(session.getId()))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void findCoursesForAdmin_includesClosedCoursesAndFiltersByStatus() {
    Course open = saveCourse();
    Course closed = saveCourse();
    closed.close();
    flushAndClear();
    PageRequest pageable = PageRequest.of(0, 20, Sort.by("id"));

    PageResponse<CourseSummaryResponse> all =
        courseQueryService.findCoursesForAdmin(category, null, pageable);
    PageResponse<CourseSummaryResponse> onlyClosed =
        courseQueryService.findCoursesForAdmin(category, CourseStatus.CLOSED, pageable);

    assertThat(all.content())
        .extracting(CourseSummaryResponse::id)
        .containsExactly(open.getId(), closed.getId());
    assertThat(onlyClosed.content())
        .extracting(CourseSummaryResponse::id)
        .containsExactly(closed.getId());
  }

  /** 제목에 고유 분류 값을 넣어 관리자 목록 검색(제목 부분 일치)으로 이 테스트의 데이터만 찾을 수 있게 한다. */
  private Course saveCourse() {
    Course course = Course.create("과정 " + category, category, null);
    entityManager.persist(course);
    entityManager.flush();
    return course;
  }

  private CourseSession saveSession(Course course) {
    CourseSession session = CourseSession.create(course, TOMORROW, "장소", 10);
    entityManager.persist(session);
    entityManager.flush();
    return session;
  }

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }
}
