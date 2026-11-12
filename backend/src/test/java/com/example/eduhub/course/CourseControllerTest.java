package com.example.eduhub.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.common.api.PageResponse;
import com.example.eduhub.common.error.BadRequestException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 과정 조회 API의 요청 파라미터 바인딩, 응답 JSON, 오류 응답(ProblemDetail)을 확인한다. 서비스는 목으로 대신한다. */
@WebMvcTest(CourseController.class)
@ActiveProfiles("test")
class CourseControllerTest {

  private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

  @Autowired private MockMvc mockMvc;
  @MockitoBean private CourseQueryService courseQueryService;

  @Test
  void getCourses_returnsPageResponse() throws Exception {
    given(courseQueryService.findCourses(any(), any(), any()))
        .willReturn(
            new PageResponse<>(
                List.of(new CourseSummaryResponse(1L, "자바 기초", "개발", CourseStatus.OPEN)),
                0,
                20,
                1));

    mockMvc
        .perform(get("/api/v1/courses"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].id").value(1))
        .andExpect(jsonPath("$.content[0].title").value("자바 기초"))
        .andExpect(jsonPath("$.content[0].category").value("개발"))
        .andExpect(jsonPath("$.content[0].status").value("OPEN"))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalElements").value(1));
  }

  @Test
  void getCourses_passesSearchConditionsAndPageable() throws Exception {
    given(courseQueryService.findCourses(any(), any(), any())).willReturn(emptyPage());

    mockMvc
        .perform(
            get("/api/v1/courses")
                .param("keyword", "자바")
                .param("category", "개발")
                .param("page", "1")
                .param("size", "5")
                .param("sort", "title,asc"))
        .andExpect(status().isOk());

    Pageable pageable = capturePageable("자바", "개발");
    assertThat(pageable.getPageNumber()).isEqualTo(1);
    assertThat(pageable.getPageSize()).isEqualTo(5);
    assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "title"));
  }

  @Test
  void getCourses_withoutParams_usesDefaultPageable() throws Exception {
    given(courseQueryService.findCourses(any(), any(), any())).willReturn(emptyPage());

    mockMvc.perform(get("/api/v1/courses")).andExpect(status().isOk());

    Pageable pageable = capturePageable(null, null);
    assertThat(pageable.getPageNumber()).isZero();
    assertThat(pageable.getPageSize()).isEqualTo(20);
    assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "id"));
  }

  @Test
  void getCourses_sizeOverMax_isLimitedTo100() throws Exception {
    given(courseQueryService.findCourses(any(), any(), any())).willReturn(emptyPage());

    mockMvc.perform(get("/api/v1/courses").param("size", "500")).andExpect(status().isOk());

    assertThat(capturePageable(null, null).getPageSize()).isEqualTo(100);
  }

  @Test
  void getCourses_notAllowedSort_returns400ProblemDetail() throws Exception {
    given(courseQueryService.findCourses(any(), any(), any()))
        .willThrow(new BadRequestException("정렬할 수 없는 필드입니다: description (허용: id, title)"));

    mockMvc
        .perform(get("/api/v1/courses").param("sort", "description"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.detail").value(containsString("description")));
  }

  @Test
  void getCourse_returnsDetailWithSessions() throws Exception {
    given(courseQueryService.getCourse(1L))
        .willReturn(
            new CourseDetailResponse(
                1L,
                "자바 기초",
                "개발",
                "설명",
                CourseStatus.OPEN,
                List.of(
                    new SessionResponse(
                        10L,
                        LocalDate.of(2026, 12, 1),
                        "본사 3층",
                        20,
                        20,
                        SessionStatus.RECRUITING))));

    mockMvc
        .perform(get("/api/v1/courses/1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.description").value("설명"))
        .andExpect(jsonPath("$.sessions[0].id").value(10))
        .andExpect(jsonPath("$.sessions[0].startDate").value("2026-12-01"))
        .andExpect(jsonPath("$.sessions[0].place").value("본사 3층"))
        .andExpect(jsonPath("$.sessions[0].capacity").value(20))
        .andExpect(jsonPath("$.sessions[0].remainingSeats").value(20))
        .andExpect(jsonPath("$.sessions[0].status").value("RECRUITING"));
  }

  @Test
  void getCourse_notFound_returns404ProblemDetail() throws Exception {
    given(courseQueryService.getCourse(999L)).willThrow(new CourseNotFoundException(999L));

    mockMvc
        .perform(get("/api/v1/courses/999"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value(containsString("id=999")));
  }

  private Pageable capturePageable(String keyword, String category) {
    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    if (keyword == null) {
      verify(courseQueryService).findCourses(isNull(), isNull(), captor.capture());
    } else {
      verify(courseQueryService).findCourses(eq(keyword), eq(category), captor.capture());
    }
    return captor.getValue();
  }

  private static PageResponse<CourseSummaryResponse> emptyPage() {
    return new PageResponse<>(List.of(), 0, 20, 0);
  }
}
