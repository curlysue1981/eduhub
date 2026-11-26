package com.example.eduhub.common.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.common.api.PageResponse;
import com.example.eduhub.course.CourseAdminController;
import com.example.eduhub.course.CourseAdminService;
import com.example.eduhub.course.CourseController;
import com.example.eduhub.course.CourseDetailResponse;
import com.example.eduhub.course.CourseQueryService;
import com.example.eduhub.course.CourseStatus;
import com.example.eduhub.facade.SessionAdminController;
import com.example.eduhub.facade.SessionAdminFacade;
import com.example.eduhub.support.TestAuth;
import com.example.eduhub.support.WebMvcSecurityTestConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 접근 규칙(D-48)과 401·403 ProblemDetail 형식(code)을 확인한다. 서비스는 목으로 대신한다. */
@WebMvcTest(
    controllers = {
      CourseAdminController.class,
      SessionAdminController.class,
      CourseController.class
    })
@Import(WebMvcSecurityTestConfig.class)
@ActiveProfiles("test")
class SecurityRulesTest {

  private static final String COURSE_BODY = "{\"title\":\"자바 기초\",\"category\":\"개발\"}";
  private static final String SESSION_BODY =
      "{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":20}";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private CourseAdminService courseAdminService;
  @MockitoBean private CourseQueryService courseQueryService;
  @MockitoBean private SessionAdminFacade sessionAdminFacade;

  @Test
  void adminCreateCourse_noToken_401WithProblemCode() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/courses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(COURSE_BODY))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.startsWith("Bearer")))
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.instance").value("/api/v1/admin/courses"))
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(jsonPath("$.detail").value("로그인이 필요합니다."));
  }

  @Test
  void adminCreateCourse_employeeToken_403WithProblemCode() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/courses")
                .with(TestAuth.employee(7L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(COURSE_BODY))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(403))
        .andExpect(jsonPath("$.instance").value("/api/v1/admin/courses"))
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.detail").value("관리자만 사용할 수 있습니다."));
  }

  @Test
  void adminCreateCourse_adminToken_201() throws Exception {
    given(courseAdminService.createCourse(any()))
        .willReturn(
            new CourseDetailResponse(1L, "자바 기초", "개발", null, CourseStatus.OPEN, List.of()));

    mockMvc
        .perform(
            post("/api/v1/admin/courses")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(COURSE_BODY))
        .andExpect(status().isCreated());
  }

  @Test
  void adminUpdateSession_employeeToken_403() throws Exception {
    mockMvc
        .perform(
            put("/api/v1/admin/sessions/10")
                .with(TestAuth.employee(7L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(SESSION_BODY))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void adminListCourses_employeeToken_403WithProblemCode() throws Exception {
    mockMvc
        .perform(get("/api/v1/admin/courses").with(TestAuth.employee(7L)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void adminCloseCourse_employeeToken_403() throws Exception {
    mockMvc
        .perform(post("/api/v1/admin/courses/1/close").with(TestAuth.employee(7L)))
        .andExpect(status().isForbidden());
  }

  @Test
  void courseList_noToken_200() throws Exception {
    given(courseQueryService.findCourses(any(), any(), any()))
        .willReturn(new PageResponse<>(List.of(), 0, 20, 0));

    mockMvc.perform(get("/api/v1/courses")).andExpect(status().isOk());
  }

  @Test
  void anonymousPublicApi_unexpectedException_500InternalErrorNot401() throws Exception {
    given(courseQueryService.findCourses(any(), any(), any()))
        .willThrow(new RuntimeException("내부 상세 정보"));

    mockMvc
        .perform(get("/api/v1/courses"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(jsonPath("$.detail").value("서버 오류가 발생했습니다."));
  }
}
