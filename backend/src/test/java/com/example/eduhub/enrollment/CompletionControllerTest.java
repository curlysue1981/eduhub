package com.example.eduhub.enrollment;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.support.TestAuth;
import com.example.eduhub.support.WebMvcSecurityTestConfig;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 수료·수료 취소 API(FR-08)의 권한, 요청 검증, 응답, 오류 코드를 확인한다. 서비스는 목으로 대신한다. */
@Import(WebMvcSecurityTestConfig.class)
@WebMvcTest(CompletionController.class)
@ActiveProfiles("test")
class CompletionControllerTest {

  private static final String COMPLETE = "/api/v1/admin/sessions/10/completions";
  private static final String CANCEL = "/api/v1/admin/sessions/10/completions/cancel";
  private static final String BODY = "{\"employeeIds\":[122,123,999]}";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private CompletionService completionService;

  private static CompletionResult result() {
    return new CompletionResult(
        List.of(122L),
        List.of(
            new CompletionResult.Failure(123L, CompletionFailureReason.WAITING),
            new CompletionResult.Failure(999L, CompletionFailureReason.NOT_ENROLLED)));
  }

  private static String idsJson(int count) {
    String ids =
        LongStream.rangeClosed(1, count).mapToObj(Long::toString).collect(Collectors.joining(","));
    return "{\"employeeIds\":[" + ids + "]}";
  }

  @Test
  void complete_noToken_returns401() throws Exception {
    mockMvc
        .perform(post(COMPLETE).contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(completionService);
  }

  @Test
  void complete_employee_returns403() throws Exception {
    mockMvc
        .perform(
            post(COMPLETE)
                .with(TestAuth.employee(5L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isForbidden());
    verifyNoInteractions(completionService);
  }

  @Test
  void revertCompletion_noTokenOrEmployee_returns401And403() throws Exception {
    mockMvc
        .perform(post(CANCEL).contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post(CANCEL)
                .with(TestAuth.employee(5L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isForbidden());
    verifyNoInteractions(completionService);
  }

  @Test
  void complete_admin_returns200WithResult() throws Exception {
    given(completionService.complete(eq(10L), any(), any())).willReturn(result());

    mockMvc
        .perform(
            post(COMPLETE)
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.processed[0]").value(122))
        .andExpect(jsonPath("$.failed[0].employeeId").value(123))
        .andExpect(jsonPath("$.failed[0].reason").value("WAITING"))
        .andExpect(jsonPath("$.failed[1].reason").value("NOT_ENROLLED"));

    verify(completionService).complete(10L, List.of(122L, 123L, 999L), 1L);
  }

  @Test
  void revertCompletion_admin_returns200WithResult() throws Exception {
    given(completionService.revertCompletion(eq(10L), any(), any())).willReturn(result());

    mockMvc
        .perform(
            post(CANCEL)
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.processed[0]").value(122));

    verify(completionService).revertCompletion(10L, List.of(122L, 123L, 999L), 1L);
  }

  @Test
  void complete_emptyList_returns400() throws Exception {
    assertBadRequest(COMPLETE, "{\"employeeIds\":[]}");
    assertBadRequest(CANCEL, "{\"employeeIds\":[]}");
  }

  @Test
  void complete_over500_returns400() throws Exception {
    assertBadRequest(COMPLETE, idsJson(501));
    assertBadRequest(CANCEL, idsJson(501));
  }

  @Test
  void complete_exactly500_returns200() throws Exception {
    given(completionService.complete(eq(10L), any(), any())).willReturn(result());

    mockMvc
        .perform(
            post(COMPLETE)
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(idsJson(500)))
        .andExpect(status().isOk());
  }

  @Test
  void complete_invalidIds_returns400() throws Exception {
    assertBadRequest(COMPLETE, "{\"employeeIds\":[-1]}");
    assertBadRequest(COMPLETE, "{\"employeeIds\":[0]}");
    assertBadRequest(COMPLETE, "{\"employeeIds\":[1,null]}");
    assertBadRequest(COMPLETE, "{}");
    assertBadRequest(COMPLETE, "{\"employeeIds\":null}");
  }

  @Test
  void complete_sessionNotFound_returns404() throws Exception {
    given(completionService.complete(eq(10L), any(), any()))
        .willThrow(new SessionNotFoundException(10L));

    mockMvc
        .perform(
            post(COMPLETE)
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value(containsString("id=10")));
  }

  @Test
  void complete_sessionNotEnded_returns409WithCode() throws Exception {
    given(completionService.complete(eq(10L), any(), any()))
        .willThrow(EnrollmentErrorCode.sessionNotEnded(10L));

    mockMvc
        .perform(
            post(COMPLETE)
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("SESSION_NOT_ENDED"));
  }

  @Test
  void revertCompletion_sessionNotStarted_returns409WithCode() throws Exception {
    given(completionService.revertCompletion(eq(10L), any(), any()))
        .willThrow(EnrollmentErrorCode.sessionNotStarted(10L));

    mockMvc
        .perform(
            post(CANCEL)
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SESSION_NOT_STARTED"));
  }

  private void assertBadRequest(String url, String body) throws Exception {
    mockMvc
        .perform(
            post(url)
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    verifyNoInteractions(completionService);
  }
}
