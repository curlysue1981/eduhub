package com.example.eduhub.course;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.common.api.PageResponse;
import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.support.TestAuth;
import com.example.eduhub.support.WebMvcSecurityTestConfig;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 관리자 API의 요청 바인딩·검증, 응답 상태 코드, 오류 응답(ProblemDetail)을 확인한다. 서비스는 목으로 대신한다. */
@Import(WebMvcSecurityTestConfig.class)
@WebMvcTest(CourseAdminController.class)
@ActiveProfiles("test")
class CourseAdminControllerTest {

  private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

  @Autowired private MockMvc mockMvc;
  @MockitoBean private CourseAdminService courseAdminService;
  @MockitoBean private CourseQueryService courseQueryService;

  @Test
  void getAdminCourses_passesStatusFilter() throws Exception {
    given(courseQueryService.findCoursesForAdmin(any(), any(), any()))
        .willReturn(
            new PageResponse<>(
                List.of(new CourseSummaryResponse(1L, "자바", "개발", CourseStatus.CLOSED)), 0, 20, 1));

    mockMvc
        .perform(get("/api/v1/admin/courses").with(TestAuth.admin(1L)).param("status", "CLOSED"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].status").value("CLOSED"));

    verify(courseQueryService).findCoursesForAdmin(isNull(), eq(CourseStatus.CLOSED), any());
  }

  @Test
  void createCourse_returns201() throws Exception {
    given(courseAdminService.createCourse(any()))
        .willReturn(
            new CourseDetailResponse(1L, "자바 기초", "개발", null, CourseStatus.OPEN, List.of()));

    mockMvc
        .perform(
            post("/api/v1/admin/courses")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"자바 기초\",\"category\":\"개발\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.status").value("OPEN"));

    verify(courseAdminService).createCourse(new CourseRequest("자바 기초", "개발", null));
  }

  @Test
  void createCourse_blankTitle_returns400ProblemDetail() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/courses")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\" \",\"category\":\"개발\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400));

    verifyNoInteractions(courseAdminService);
  }

  @Test
  void updateCourse_closed_returns409ProblemDetail() throws Exception {
    given(courseAdminService.updateCourse(eq(1L), any()))
        .willThrow(new ConflictException("종료된 과정은 수정할 수 없습니다. id=1"));

    mockMvc
        .perform(
            put("/api/v1/admin/courses/1")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"자바\",\"category\":\"개발\"}"))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(409))
        .andExpect(jsonPath("$.detail").value(containsString("종료된 과정")));
  }

  @Test
  void closeCourse_notFound_returns404() throws Exception {
    given(courseAdminService.closeCourse(9L)).willThrow(new CourseNotFoundException(9L));

    mockMvc
        .perform(post("/api/v1/admin/courses/9/close").with(TestAuth.admin(1L)))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }

  @Test
  void addSession_returns201() throws Exception {
    given(courseAdminService.addSession(eq(1L), any()))
        .willReturn(
            new SessionResponse(
                10L, LocalDate.of(2026, 12, 1), "본사", 20, 20, SessionStatus.RECRUITING));

    mockMvc
        .perform(
            post("/api/v1/admin/courses/1/sessions")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":20}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(10))
        .andExpect(jsonPath("$.startDate").value("2026-12-01"));

    verify(courseAdminService)
        .addSession(1L, new SessionRequest(LocalDate.of(2026, 12, 1), "본사", 20));
  }

  @Test
  void addSession_zeroCapacity_returns400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/courses/1/sessions")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":0}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(courseAdminService);
  }

  @Test
  void addSession_capacity501_returns400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/courses/1/sessions")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":501}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(courseAdminService);
  }

  @Test
  void addSession_capacity500_returns201() throws Exception {
    given(courseAdminService.addSession(eq(1L), any()))
        .willReturn(
            new SessionResponse(
                10L, LocalDate.of(2026, 12, 1), "본사", 500, 500, SessionStatus.RECRUITING));

    mockMvc
        .perform(
            post("/api/v1/admin/courses/1/sessions")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":500}"))
        .andExpect(status().isCreated());
  }

  @Test
  void closeRegistrationAndEnd_returnSessionStatus() throws Exception {
    given(courseAdminService.closeRegistration(10L))
        .willReturn(
            new SessionResponse(
                10L, LocalDate.of(2026, 12, 1), "본사", 20, 20, SessionStatus.REGISTRATION_CLOSED));
    given(courseAdminService.endSession(10L))
        .willReturn(
            new SessionResponse(10L, LocalDate.of(2026, 12, 1), "본사", 20, 20, SessionStatus.ENDED));

    mockMvc
        .perform(post("/api/v1/admin/sessions/10/close-registration").with(TestAuth.admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REGISTRATION_CLOSED"));
    mockMvc
        .perform(post("/api/v1/admin/sessions/10/end").with(TestAuth.admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ENDED"));
  }
}
