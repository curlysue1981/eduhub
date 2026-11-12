package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseRepository;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionRequest;
import com.example.eduhub.facade.SessionAdminFacade;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import java.util.concurrent.atomic.AtomicBoolean;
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
 * 취소·승급 동시성 테스트 (NFR-01, FR-06). 실제로 커밋하므로 클래스에 {@code @Transactional}을 붙이지 않는다. 공유 DB(D-24)이므로 이
 * 테스트가 만든 과정·회차·신청만 {@code @AfterEach}에서 지우고, 지운 뒤 남은 것이 없음을 단언한다. 시작일은 오늘 + 7일이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class EnrollmentCancelConcurrencyTest {

  private static final int THREADS = 32;
  private static final long WAITING_BASE = 3_000_000L;
  private static final long CONFIRMED_BASE = 4_000_000L;
  private static final long NEWCOMER_BASE = 5_000_000L;

  /** 실행마다 다른 제목 접두사. 정리 확인에 쓴다. */
  private final String titlePrefix = "cconc-" + UUID.randomUUID().toString().substring(0, 8) + "-";

  @Autowired private EnrollmentService enrollmentService;
  @Autowired private SessionAdminFacade sessionAdminFacade;
  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> sessionIds = new ArrayList<>();
  private final List<Long> courseIds = new ArrayList<>();

  /** 실패해도 실행된다. 이 테스트가 기록한 ID만 지우고, 끝에 남은 행이 0건인지 확인한다. */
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
    Integer leftCourses =
        jdbcTemplate.queryForObject(
            "select count(*) from course where title like ?", Integer.class, titlePrefix + "%");
    assertThat(leftCourses).as("정리 후 남은 과정").isZero();
    for (Long sessionId : sessionIds) {
      Integer leftRows =
          jdbcTemplate.queryForObject(
              "select count(*) from enrollment where session_id = ?", Integer.class, sessionId);
      assertThat(leftRows).as("정리 후 남은 신청 sessionId=%d", sessionId).isZero();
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

  private EnrollmentStatus statusOf(Long enrollmentId) {
    String status =
        jdbcTemplate.queryForObject(
            "select status from enrollment where id = ?", String.class, enrollmentId);
    return EnrollmentStatus.valueOf(status);
  }

  private Long createSession(int capacity) {
    TransactionTemplate tx = new TransactionTemplate(transactionManager);
    Course course =
        tx.execute(
            status ->
                courseRepository.save(
                    Course.create(
                        titlePrefix + UUID.randomUUID().toString().substring(0, 4), "개발", "d")));
    courseIds.add(course.getId());
    CourseSession session =
        tx.execute(
            status ->
                courseSessionRepository.save(
                    CourseSession.create(course, LocalDate.now().plusDays(7), "A", capacity)));
    sessionIds.add(session.getId());
    return session.getId();
  }

  /** 신청 시각은 초 단위로 명시한다(마이크로초 이하 없음). index가 작을수록 이르다. */
  private static LocalDateTime appliedAt(int index) {
    return LocalDateTime.now().withNano(0).minusHours(2).plusSeconds(index);
  }

  /** 확정 count명을 만들고 신청 ID를 사원 순서대로 돌려준다. 사원 ID는 CONFIRMED_BASE + i. */
  private List<Long> createConfirmed(Long sessionId, int count) {
    return createRows(sessionId, count, CONFIRMED_BASE, 0, true);
  }

  /** 대기 count명을 만든다. 확정보다 늦은 시각이고, 앞 사람이 더 이르다. 사원 ID는 WAITING_BASE + i. */
  private List<Long> createWaiting(Long sessionId, int count) {
    return createRows(sessionId, count, WAITING_BASE, 100, false);
  }

  private List<Long> createRows(
      Long sessionId, int count, long employeeBase, int timeOffset, boolean confirmed) {
    TransactionTemplate tx = new TransactionTemplate(transactionManager);
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      long employeeId = employeeBase + i;
      LocalDateTime at = appliedAt(timeOffset + i);
      Enrollment saved =
          tx.execute(
              status ->
                  enrollmentRepository.save(
                      confirmed
                          ? Enrollment.confirm(sessionId, employeeId, at)
                          : Enrollment.waitlist(sessionId, employeeId, at)));
      ids.add(saved.getId());
    }
    return ids;
  }

  private static List<Long> newcomers(int count) {
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      ids.add(NEWCOMER_BASE + i);
    }
    return ids;
  }

  /** 모든 작업이 준비된 뒤 동시에 출발시킨다. 성공 수와 결과 키(code 또는 예외 클래스명)별 실패 수를 센다. */
  private Outcome runConcurrently(List<Runnable> tasks) throws Exception {
    Outcome outcome = new Outcome();
    CountDownLatch ready = new CountDownLatch(Math.min(THREADS, tasks.size()));
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(THREADS);
    try {
      for (Runnable task : tasks) {
        executor.submit(
            () -> {
              ready.countDown();
              try {
                start.await();
                task.run();
                outcome.success.incrementAndGet();
              } catch (ConflictException e) {
                outcome.fail(e.getCode());
              } catch (Throwable e) {
                outcome.fail(e.getClass().getName());
              }
            });
      }
      // 작업 수가 풀 크기보다 많으면 나머지는 큐에서 기다리므로, 풀 크기만큼 준비된 것만 확인하고 출발시킨다.
      boolean allReady = ready.await(30, TimeUnit.SECONDS);
      start.countDown();
      assertThat(allReady).as("스레드 준비").isTrue();
      executor.shutdown();
      if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
        fail("동시 실행이 60초 안에 끝나지 않았다 (데드락 또는 커넥션 풀 고갈 의심)");
      }
    } finally {
      // 실패 경로에서도 워커를 풀어 주고 중단시킨 뒤, 정리(@AfterEach) 전에 종료를 기다린다.
      start.countDown();
      executor.shutdownNow();
      if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
        fail("워커가 30초 안에 종료되지 않았다");
      }
    }
    return outcome;
  }

  private static final class Outcome {
    final AtomicInteger success = new AtomicInteger();
    final Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();

    void fail(String key) {
      failures.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
    }

    int failureCount(String key) {
      AtomicInteger n = failures.get(key);
      return n == null ? 0 : n.get();
    }

    int totalFailures() {
      return failures.values().stream().mapToInt(AtomicInteger::get).sum();
    }
  }

  private void assertLimits(Long sessionId, int capacity) {
    assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED))
        .as("확정 <= 정원")
        .isLessThanOrEqualTo(capacity);
    assertThat(countByStatus(sessionId, EnrollmentStatus.WAITING))
        .as("대기 <= 상한")
        .isLessThanOrEqualTo(WaitingPolicy.limitOf(capacity));
  }

  @Test
  void cancelAndApply_concurrently_waitingPromotedBeforeNewcomers() throws Exception {
    int capacity = 4;
    Long sessionId = createSession(capacity);
    List<Long> confirmedIds = createConfirmed(sessionId, 4);
    List<Long> waitingIds = createWaiting(sessionId, 2);

    List<Runnable> tasks = new ArrayList<>();
    AtomicBoolean cancelSucceeded = new AtomicBoolean();
    tasks.add(
        () -> {
          enrollmentService.cancel(confirmedIds.get(0), CONFIRMED_BASE);
          cancelSucceeded.set(true);
        });
    for (Long employeeId : newcomers(20)) {
      tasks.add(() -> enrollmentService.apply(sessionId, employeeId));
    }

    Outcome outcome = runConcurrently(tasks);

    assertThat(cancelSucceeded).as("취소 1건 성공").isTrue();
    assertThat(outcome.failures.keySet()).containsOnly(EnrollmentErrorCode.WAITLIST_FULL);
    assertThat(outcome.success.get() + outcome.totalFailures()).isEqualTo(tasks.size());
    assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED)).isEqualTo(4);
    assertThat(statusOf(waitingIds.get(0))).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(confirmedIds.get(0))).isEqualTo(EnrollmentStatus.CANCELLED);
    Integer newcomerConfirmed =
        jdbcTemplate.queryForObject(
            "select count(*) from enrollment where session_id = ? and status = 'CONFIRMED'"
                + " and employee_id >= ?",
            Integer.class,
            sessionId,
            NEWCOMER_BASE);
    assertThat(newcomerConfirmed).as("신규 신청자 중 확정").isZero();
    assertLimits(sessionId, capacity);
  }

  @Test
  void cancel_sameEnrollmentTenTimes_onlyOneSucceeds() throws Exception {
    int capacity = 4;
    Long sessionId = createSession(capacity);
    List<Long> confirmedIds = createConfirmed(sessionId, 4);
    List<Long> waitingIds = createWaiting(sessionId, 2);

    List<Runnable> tasks = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      tasks.add(() -> enrollmentService.cancel(confirmedIds.get(0), CONFIRMED_BASE));
    }

    Outcome outcome = runConcurrently(tasks);

    assertThat(outcome.success.get()).isEqualTo(1);
    assertThat(outcome.failureCount(EnrollmentErrorCode.NOT_CANCELLABLE)).isEqualTo(9);
    assertThat(outcome.failures.keySet()).containsOnly(EnrollmentErrorCode.NOT_CANCELLABLE);
    assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED)).isEqualTo(capacity);
    assertThat(countByStatus(sessionId, EnrollmentStatus.CANCELLED)).isEqualTo(1);
    assertThat(statusOf(waitingIds.get(0))).as("승급 1건").isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(waitingIds.get(1))).isEqualTo(EnrollmentStatus.WAITING);
    assertLimits(sessionId, capacity);
  }

  @Test
  void cancel_allConfirmedConcurrently_promotesAllWaiting() throws Exception {
    int capacity = 4;
    Long sessionId = createSession(capacity);
    List<Long> confirmedIds = createConfirmed(sessionId, 4);
    List<Long> waitingIds = createWaiting(sessionId, 2);

    List<Runnable> tasks = new ArrayList<>();
    for (int i = 0; i < confirmedIds.size(); i++) {
      Long enrollmentId = confirmedIds.get(i);
      Long employeeId = CONFIRMED_BASE + i;
      tasks.add(() -> enrollmentService.cancel(enrollmentId, employeeId));
    }

    Outcome outcome = runConcurrently(tasks);

    assertThat(outcome.success.get()).isEqualTo(4);
    assertThat(outcome.failures).isEmpty();
    assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED)).isEqualTo(2);
    assertThat(countByStatus(sessionId, EnrollmentStatus.WAITING)).isZero();
    assertThat(countByStatus(sessionId, EnrollmentStatus.CANCELLED)).isEqualTo(4);
    assertThat(statusOf(waitingIds.get(0))).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(waitingIds.get(1))).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertLimits(sessionId, capacity);
  }

  @Test
  void increaseCapacityAndApply_concurrently_waitingFirst() throws Exception {
    int rounds = 5;
    Map<Integer, Integer> distribution = new java.util.TreeMap<>();
    for (int round = 1; round <= rounds; round++) {
      int confirmed = runIncreaseCapacityRound();
      distribution.merge(confirmed, 1, Integer::sum);
      System.out.println("[increaseCapacityAndApply] round=" + round + " 최종 확정=" + confirmed);
    }
    System.out.println("[increaseCapacityAndApply] 확정 수 분포(확정=횟수) " + distribution);
  }

  /** 정원 2 -> 4 수정 1건과 신규 신청 10건을 동시에 실행하고 최종 확정 수를 돌려준다. 매번 새 회차를 쓴다. */
  private int runIncreaseCapacityRound() throws Exception {
    Long sessionId = createSession(2);
    createConfirmed(sessionId, 2);
    List<Long> waitingIds = createWaiting(sessionId, 1);
    SessionRequest request = new SessionRequest(LocalDate.now().plusDays(7), "A", 4);

    List<Runnable> tasks = new ArrayList<>();
    AtomicBoolean updateSucceeded = new AtomicBoolean();
    List<EnrollmentResponse> applied = Collections.synchronizedList(new ArrayList<>());
    tasks.add(
        () -> {
          sessionAdminFacade.updateSession(sessionId, request);
          updateSucceeded.set(true);
        });
    for (Long employeeId : newcomers(10)) {
      tasks.add(() -> applied.add(enrollmentService.apply(sessionId, employeeId)));
    }

    Outcome outcome = runConcurrently(tasks);

    assertThat(updateSucceeded).as("정원 수정 1건 성공").isTrue();
    assertThat(outcome.failures.keySet())
        .allMatch(k -> k.equals(EnrollmentErrorCode.WAITLIST_FULL));
    assertThat(outcome.success.get() + outcome.totalFailures()).isEqualTo(tasks.size());
    assertThat(applied.size() + outcome.totalFailures()).as("신규 신청 결과 수").isEqualTo(10);
    Integer capacityInDb =
        jdbcTemplate.queryForObject(
            "select capacity from course_session where id = ?", Integer.class, sessionId);
    assertThat(capacityInDb).isEqualTo(4);
    assertThat(statusOf(waitingIds.get(0))).as("기존 대기자 W1").isEqualTo(EnrollmentStatus.CONFIRMED);

    int newcomerConfirmed =
        (int) applied.stream().filter(r -> r.status() == EnrollmentStatus.CONFIRMED).count();
    int newcomerWaiting =
        (int) applied.stream().filter(r -> r.status() == EnrollmentStatus.WAITING).count();
    int confirmed = countByStatus(sessionId, EnrollmentStatus.CONFIRMED);
    assertThat(confirmed).as("확정 = 기존 2 + 승급 1 + 신규 확정").isEqualTo(3 + newcomerConfirmed);
    assertThat(countByStatus(sessionId, EnrollmentStatus.WAITING))
        .as("대기 = 신규 대기")
        .isEqualTo(newcomerWaiting);
    Integer rows =
        jdbcTemplate.queryForObject(
            "select count(*) from enrollment where session_id = ?", Integer.class, sessionId);
    assertThat(rows).as("신청 행 수 = 준비 3 + 성공 응답").isEqualTo(3 + applied.size());
    assertThat(confirmed).isBetween(3, 4);
    assertLimits(sessionId, 4);
    return confirmed;
  }
}
