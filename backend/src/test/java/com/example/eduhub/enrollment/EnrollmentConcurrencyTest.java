package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseRepository;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 수강 신청 동시성 테스트 (NFR-01, FR-04). 실제로 커밋하므로 클래스에 {@code @Transactional}을 붙이지 않는다. 공유 DB(D-24)이므로 만든
 * 과정·회차·신청은 {@code @AfterEach}에서 지운다. 시작일은 오늘 + 7일이라 실제 시계(D-30)로도 신청 가능하다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class EnrollmentConcurrencyTest {

  private static final int THREADS = 32;

  @Autowired private EnrollmentService enrollmentService;
  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> sessionIds = new ArrayList<>();
  private final List<Long> courseIds = new ArrayList<>();

  /**
   * 실패해도 실행된다. 신청 → 회차 → 과정 순으로, 각 삭제를 독립적으로 시도한다. 하나가 실패해도 나머지를 계속 지우고, 마지막에 실패가 있었으면 던진다. 이 테스트가
   * 기록한 ID만 지운다(제목 패턴 일괄 삭제는 다른 세션의 데이터를 지울 수 있어 쓰지 않는다). 워커는 {@code runConcurrently}가 끝나기 전에 모두
   * 종료시킨다.
   */
  @AfterEach
  void cleanUp() {
    List<Exception> errors = new ArrayList<>();
    for (Long sessionId : sessionIds) {
      tryDelete(errors, "delete from enrollment where session_id = ?", sessionId);
    }
    for (Long sessionId : sessionIds) {
      tryDelete(errors, "delete from course_session where id = ?", sessionId);
    }
    for (Long courseId : courseIds) {
      tryDelete(errors, "delete from course_session where course_id = ?", courseId);
      tryDelete(errors, "delete from course where id = ?", courseId);
    }
    if (!errors.isEmpty()) {
      IllegalStateException failure =
          new IllegalStateException("테스트 데이터 정리 실패 " + errors.size() + "건");
      errors.forEach(failure::addSuppressed);
      throw failure;
    }
  }

  private void tryDelete(List<Exception> errors, String sql, Long id) {
    try {
      jdbcTemplate.update(sql, id);
    } catch (Exception e) {
      errors.add(e);
    }
  }

  private int countByStatus(Long sessionId, EnrollmentStatus status) {
    Integer count =
        jdbcTemplate.queryForObject(
            "select count(*) from enrollment where session_id = ? and status = ?",
            Integer.class,
            sessionId,
            status.name());
    return count == null ? 0 : count;
  }

  private int totalEnrollmentRows(Long sessionId) {
    Integer count =
        jdbcTemplate.queryForObject(
            "select count(*) from enrollment where session_id = ?", Integer.class, sessionId);
    return count == null ? 0 : count;
  }

  private Long createSession(int capacity) {
    TransactionTemplate tx = new TransactionTemplate(transactionManager);
    Course course =
        tx.execute(
            status ->
                courseRepository.save(
                    Course.create(
                        "conc-" + UUID.randomUUID().toString().substring(0, 8), "개발", "d")));
    courseIds.add(course.getId());
    CourseSession session =
        tx.execute(
            status ->
                courseSessionRepository.save(
                    CourseSession.create(course, LocalDate.now().plusDays(7), "A", capacity)));
    sessionIds.add(session.getId());
    return session.getId();
  }

  /** 모든 스레드가 준비된 뒤 동시에 출발시킨다. 성공 수와 결과 키(code 또는 예외 클래스명)별 실패 수를 돌려준다. */
  private Outcome runConcurrently(Long sessionId, List<Long> employeeIds) throws Exception {
    Outcome outcome = new Outcome();
    CountDownLatch ready = new CountDownLatch(Math.min(THREADS, employeeIds.size()));
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(THREADS);
    try {
      for (Long employeeId : employeeIds) {
        executor.submit(
            () -> {
              ready.countDown();
              try {
                start.await();
                EnrollmentResponse response = enrollmentService.apply(sessionId, employeeId);
                outcome.success.incrementAndGet();
                outcome.responses.add(response);
              } catch (ConflictException e) {
                outcome
                    .failures
                    .computeIfAbsent(e.getCode(), k -> new AtomicInteger())
                    .incrementAndGet();
              } catch (Throwable e) {
                outcome
                    .failures
                    .computeIfAbsent(e.getClass().getName(), k -> new AtomicInteger())
                    .incrementAndGet();
              }
            });
      }
      // 작업 수가 풀 크기보다 많으면 나머지는 큐에서 기다리므로, 풀 크기만큼 준비된 것만 확인하고 출발시킨다.
      boolean allReady = ready.await(30, TimeUnit.SECONDS);
      start.countDown();
      assertThat(allReady).as("스레드 준비").isTrue();
      executor.shutdown();
      if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
        fail("동시 신청이 60초 안에 끝나지 않았다 (데드락 또는 커넥션 풀 고갈 의심)");
      }
    } finally {
      // 실패 경로에서도 대기 중인 워커를 풀어 주고 중단시킨 뒤, 정리(@AfterEach) 전에 종료를 기다린다.
      start.countDown();
      executor.shutdownNow();
      if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
        fail("워커가 30초 안에 종료되지 않았다");
      }
    }
    return outcome;
  }

  private static List<Long> distinctEmployees(int count) {
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      ids.add(1_000_000L + i);
    }
    return ids;
  }

  private static final class Outcome {
    final AtomicInteger success = new AtomicInteger();
    final List<EnrollmentResponse> responses = Collections.synchronizedList(new ArrayList<>());
    final Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();

    int failureCount(String key) {
      AtomicInteger n = failures.get(key);
      return n == null ? 0 : n.get();
    }
  }

  @Test
  void apply_100EmployeesForLastSeat_onlyOneConfirmed() throws Exception {
    Long sessionId = createSession(1);

    Outcome outcome = runConcurrently(sessionId, distinctEmployees(100));

    assertThat(outcome.success.get()).isEqualTo(1);
    assertThat(outcome.failureCount(EnrollmentErrorCode.WAITLIST_FULL)).isEqualTo(99);
    assertThat(outcome.failures.keySet()).containsOnly(EnrollmentErrorCode.WAITLIST_FULL);
    assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED)).isEqualTo(1);
    assertThat(countByStatus(sessionId, EnrollmentStatus.WAITING)).isZero();
    assertThat(totalEnrollmentRows(sessionId)).as("전체 신청 행 수").isEqualTo(outcome.success.get());
  }

  @Test
  void apply_50EmployeesForFiveSeats_fiveConfirmedTwoWaiting() throws Exception {
    Long sessionId = createSession(5);

    Outcome outcome = runConcurrently(sessionId, distinctEmployees(50));

    assertThat(outcome.success.get()).isEqualTo(7);
    assertThat(outcome.failureCount(EnrollmentErrorCode.WAITLIST_FULL)).isEqualTo(43);
    assertThat(outcome.failures.keySet()).containsOnly(EnrollmentErrorCode.WAITLIST_FULL);
    assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED)).isEqualTo(5);
    assertThat(countByStatus(sessionId, EnrollmentStatus.WAITING)).isEqualTo(2);
    assertThat(totalEnrollmentRows(sessionId)).as("전체 신청 행 수").isEqualTo(outcome.success.get());
  }

  @Test
  void apply_100EmployeesForTenSeats_tenConfirmedFiveWaiting() throws Exception {
    Long sessionId = createSession(10);

    Outcome outcome = runConcurrently(sessionId, distinctEmployees(100));

    assertThat(outcome.success.get()).isEqualTo(15);
    assertThat(outcome.failureCount(EnrollmentErrorCode.WAITLIST_FULL)).isEqualTo(85);
    assertThat(outcome.failures.keySet()).containsOnly(EnrollmentErrorCode.WAITLIST_FULL);
    assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED)).isEqualTo(10);
    assertThat(countByStatus(sessionId, EnrollmentStatus.WAITING)).isEqualTo(5);
    assertThat(totalEnrollmentRows(sessionId)).as("전체 신청 행 수").isEqualTo(outcome.success.get());
    List<Integer> waitingNumbers =
        outcome.responses.stream()
            .filter(r -> r.status() == EnrollmentStatus.WAITING)
            .map(EnrollmentResponse::waitingNumber)
            .toList();
    assertThat(waitingNumbers).containsExactlyInAnyOrder(1, 2, 3, 4, 5);
    assertWaitingNumbersMatchRecomputed(outcome);
  }

  /** 각 WAITING 응답의 순번이 id·사원 ID로 다시 조회한 순번과 같은지 확인한다. */
  private void assertWaitingNumbersMatchRecomputed(Outcome outcome) {
    List<EnrollmentResponse> waiting =
        outcome.responses.stream().filter(r -> r.status() == EnrollmentStatus.WAITING).toList();
    for (EnrollmentResponse r : waiting) {
      assertThat(enrollmentService.get(r.id(), r.employeeId()).waitingNumber())
          .as("재계산한 대기 순번 id=%d", r.id())
          .isEqualTo(r.waitingNumber());
    }
  }

  @Test
  void apply_sameEmployeeConcurrently_onlyOneSucceeds() throws Exception {
    Long sessionId = createSession(10);
    List<Long> sameEmployee = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      sameEmployee.add(2_000_000L);
    }

    Outcome outcome = runConcurrently(sessionId, sameEmployee);

    assertThat(outcome.success.get()).isEqualTo(1);
    assertThat(outcome.failureCount(EnrollmentErrorCode.ALREADY_ENROLLED)).isEqualTo(9);
    assertThat(outcome.failures.keySet()).containsOnly(EnrollmentErrorCode.ALREADY_ENROLLED);
    assertThat(
            enrollmentRepository.countBySessionIdAndStatus(sessionId, EnrollmentStatus.CONFIRMED))
        .isEqualTo(1);
    assertThat(totalEnrollmentRows(sessionId)).as("전체 신청 행 수").isEqualTo(outcome.success.get());
  }
}
