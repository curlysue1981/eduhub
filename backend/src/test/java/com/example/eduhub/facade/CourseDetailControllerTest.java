package com.example.eduhub.facade;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.course.CourseDetailResponse;
import com.example.eduhub.course.CourseNotFoundException;
import com.example.eduhub.course.CourseStatus;
import com.example.eduhub.course.SessionResponse;
import com.example.eduhub.course.SessionStatus;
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

/** 과정 상세 API의 응답 JSON과 오류 응답(ProblemDetail)을 확인한다. facade는 목으로 대신한다. */
@Import(WebMvcSecurityTestConfig.class)
@WebMvcTest(CourseDetailController.class)
@ActiveProfiles("test")
class CourseDetailControllerTest {

  private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

  @Autowired private MockMvc mockMvc;
  @MockitoBean private CourseDetailFacade courseDetailFacade;

  @Test
  void getCourse_returnsDetailWithSessions() throws Exception {
    given(courseDetailFacade.getCourse(1L))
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
    given(courseDetailFacade.getCourse(999L)).willThrow(new CourseNotFoundException(999L));

    mockMvc
        .perform(get("/api/v1/courses/999"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value(containsString("id=999")));
  }
}
