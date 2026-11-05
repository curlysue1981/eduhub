package com.example.eduhub.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.api.PageResponse;
import com.example.eduhub.common.error.BadRequestException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

/**
 * 과정 검색 조건과 상세 조회를 개발 SQL Server(D-24)에서 확인한다. 테스트 데이터는 롤백된다.
 *
 * <p>공유 DB에 다른 데이터가 있을 수 있으므로, 테스트마다 고유한 분류 값({@link #category})으로 범위를 좁힌다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(CourseQueryService.class)
@ActiveProfiles("test")
class CourseQueryServiceTest {

  private static final Pageable FIRST_PAGE = PageRequest.of(0, 20, Sort.by("id"));

  @Autowired private CourseQueryService courseQueryService;
  @Autowired private TestEntityManager entityManager;

  private String category;

  @BeforeEach
  void setUp() {
    category = "t-" + UUID.randomUUID().toString().substring(0, 8);
  }

  @Test
  void findCourses_keyword_matchesTitlePartially() {
    save("자바 기초", category);
    save("고급 자바", category);
    save("파이썬", category);

    PageResponse<CourseSummaryResponse> result =
        courseQueryService.findCourses("자바", category, FIRST_PAGE);

    assertThat(result.content())
        .extracting(CourseSummaryResponse::title)
        .containsExactly("자바 기초", "고급 자바");
  }

  @Test
  void findCourses_category_matchesExactly() {
    save("과정 A", category);
    save("과정 B", category + "-x");

    PageResponse<CourseSummaryResponse> result =
        courseQueryService.findCourses(null, category, FIRST_PAGE);

    assertThat(result.content()).extracting(CourseSummaryResponse::title).containsExactly("과정 A");
  }

  @Test
  void findCourses_excludesClosedCourses() {
    save("운영 중", category);
    Course closed = Course.create("종료됨", category, null);
    closed.close();
    entityManager.persist(closed);
    flushAndClear();

    PageResponse<CourseSummaryResponse> result =
        courseQueryService.findCourses(null, category, FIRST_PAGE);

    assertThat(result.content()).extracting(CourseSummaryResponse::title).containsExactly("운영 중");
  }

  @Test
  void findCourses_keywordWithLikeWildcards_isMatchedLiterally() {
    save("100%할인", category);
    save("100원할인", category);
    save("a_b 과정", category);
    save("axb 과정", category);
    save("[A]과정", category);
    save("A과정", category);

    assertThat(titles("100%")).containsExactly("100%할인");
    assertThat(titles("a_b")).containsExactly("a_b 과정");
    assertThat(titles("[A]")).containsExactly("[A]과정");
  }

  @Test
  void findCourses_blankKeyword_meansNoCondition() {
    save("과정 A", category);
    save("과정 B", category);

    PageResponse<CourseSummaryResponse> result =
        courseQueryService.findCourses("  ", category, FIRST_PAGE);

    assertThat(result.totalElements()).isEqualTo(2);
  }

  @Test
  void findCourses_paging_returnsRequestedPageAndTotal() {
    save("첫째", category);
    save("둘째", category);
    Long lastId = save("셋째", category).getId();

    PageResponse<CourseSummaryResponse> result =
        courseQueryService.findCourses(
            null, category, PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "id")));

    assertThat(result.content()).hasSize(2);
    assertThat(result.content().get(0).id()).isEqualTo(lastId);
    assertThat(result.page()).isZero();
    assertThat(result.size()).isEqualTo(2);
    assertThat(result.totalElements()).isEqualTo(3);
  }

  @Test
  void findCourses_notAllowedSortField_throwsBadRequest() {
    assertThatThrownBy(
            () ->
                courseQueryService.findCourses(
                    null, category, PageRequest.of(0, 20, Sort.by("description"))))
        .isInstanceOf(BadRequestException.class)
        .hasMessageContaining("description");
  }

  @Test
  void getCourse_returnsSessionsOrderedByStartDate() {
    Course course = Course.create("자바 기초", category, "설명");
    entityManager.persist(course);
    entityManager.persist(CourseSession.create(course, LocalDate.of(2026, 12, 20), "2회차 장소", 10));
    entityManager.persist(CourseSession.create(course, LocalDate.of(2026, 12, 1), "1회차 장소", 20));
    flushAndClear();

    CourseDetailResponse result = courseQueryService.getCourse(course.getId());

    assertThat(result.title()).isEqualTo("자바 기초");
    assertThat(result.description()).isEqualTo("설명");
    assertThat(result.sessions())
        .extracting(SessionResponse::startDate)
        .containsExactly(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 20));
    assertThat(result.sessions())
        .allSatisfy(s -> assertThat(s.remainingSeats()).isEqualTo(s.capacity()));
  }

  @Test
  void getCourse_notFound_throwsCourseNotFound() {
    assertThatThrownBy(() -> courseQueryService.getCourse(Long.MAX_VALUE))
        .isInstanceOf(CourseNotFoundException.class)
        .hasMessageContaining("id=" + Long.MAX_VALUE);
  }

  private Course save(String title, String category) {
    Course course = Course.create(title, category, null);
    entityManager.persist(course);
    flushAndClear();
    return course;
  }

  private List<String> titles(String keyword) {
    return courseQueryService.findCourses(keyword, category, FIRST_PAGE).content().stream()
        .map(CourseSummaryResponse::title)
        .toList();
  }

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }
}
