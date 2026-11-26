package com.example.eduhub.facade;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionStatus;
import com.example.eduhub.enrollment.EnrollmentStatus;
import com.example.eduhub.facade.RosterResponse.RosterEntry;
import com.example.eduhub.support.TestAuth;
import com.example.eduhub.support.WebMvcSecurityTestConfig;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 회차 명단 API(FR-08)의 권한, 응답, 404를 확인한다. facade는 목으로 대신한다. */
@Import(WebMvcSecurityTestConfig.class)
@WebMvcTest(RosterController.class)
@ActiveProfiles("test")
class RosterControllerTest {

  private static final String URL = "/api/v1/admin/sessions/41/roster";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private RosterFacade rosterFacade;

  @Test
  void getRoster_noToken_returns401() throws Exception {
    mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
    verifyNoInteractions(rosterFacade);
  }

  @Test
  void getRoster_employee_returns403() throws Exception {
    mockMvc.perform(get(URL).with(TestAuth.employee(5L))).andExpect(status().isForbidden());
    verifyNoInteractions(rosterFacade);
  }

  @Test
  void getRoster_admin_returns200() throws Exception {
    LocalDateTime at = LocalDateTime.of(2026, 9, 29, 9, 0);
    given(rosterFacade.roster(41L))
        .willReturn(
            new RosterResponse(
                41L,
                86L,
                "자바 기초",
                LocalDate.of(2026, 10, 6),
                "본사",
                20,
                SessionStatus.ENDED,
                true,
                List.of(
                    new RosterEntry(
                        1L, 122L, "E1001", "김사원", EnrollmentStatus.CONFIRMED, at, null)),
                List.of(new RosterEntry(2L, 123L, null, null, EnrollmentStatus.WAITING, at, 1))));

    mockMvc
        .perform(get(URL).with(TestAuth.admin(1L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sessionId").value(41))
        .andExpect(jsonPath("$.completionAvailable").value(true))
        .andExpect(jsonPath("$.enrolled[0].employeeNo").value("E1001"))
        .andExpect(jsonPath("$.waiting[0].waitingNumber").value(1))
        .andExpect(jsonPath("$.waiting[0].name").isEmpty());
  }

  @Test
  void getRoster_sessionNotFound_returns404() throws Exception {
    given(rosterFacade.roster(41L)).willThrow(new SessionNotFoundException(41L));

    mockMvc.perform(get(URL).with(TestAuth.admin(1L))).andExpect(status().isNotFound());
  }
}
