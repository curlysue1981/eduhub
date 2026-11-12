package com.example.eduhub.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseRepository;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionRequest;
import com.example.eduhub.enrollment.EnrollmentService;
import com.example.eduhub.enrollment.EnrollmentStatus;
import com.example.eduhub.enrollment.WaitingPolicy;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
 * 정원 축소와 신청의 동시성 테스트 (D-12, NFR-01). 회차 행 락({@code findByIdForUpdate})이 없으면 축소 검사와 신청이 엇갈려 확정 수가 새
 * 정원을 넘거나 대기 수가 새 대기 상한을 넘는다. 실제로 커밋하므로 클래스에 {@code @Transactional}을 붙이지 않는다. 공유 DB(D-24)이므로 만든
 * 데이터는 {@code @AfterEach}에서 기록한 ID만 지운다. 시작일은 오늘 + 30일이라 updateSession의 과거 날짜 검사에 걸리지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class SessionAdminConcurrencyTest {

  private static final int ROUNDS = 8;
  private static final int APPLICANTS = 20;
  private static final int INITIAL_CAPACITY = 6;
  private static final int INITIAL_CONFIRMED = 2;
  private static final int REDUCED_CAPACITY = 4;

  @Autowired private SessionAdminFacade sessionAdminFacade;
  @Autowired private EnrollmentService enrollmentService;
  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> sessionIds = new ArrayList<>();
  private final List<Long> courseIds = new ArrayList<>();

  /** 실패해도 실행된다. 신청 → 회차 → 과정 순으로 각 삭제를 독립적으로 시도하고, 실패가 있었으면 마지막에 던진다. */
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

  private int capacityOf(Long sessionId) {
    Integer capacity =
        jdbcTemplate.queryForObject(
            "select capacity from course_session where id = ?", Integer.class, sessionId);
    return capacity == null ? 0 : capacity;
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
                    CourseSession.create(course, LocalDate.now().plusDays(30), "A", capacity)));
    sessionIds.add(session.getId());
    return session.getId();
  }

  @Test
  void updateCapacityDown_whileApplying_invariantsHold() throws Exception {
    int reduced = 0;
    int rejected = 0;
    for (int round = 0; round < ROUNDS; round++) {
      Long sessionId = createSession(INITIAL_CAPACITY);
      for (int i = 0; i < INITIAL_CONFIRMED; i++) {
        enrollmentService.apply(sessionId, 3_000_000L + i);
      }

      AtomicInteger reduceSucceeded = new AtomicInteger();
      AtomicInteger reduceRejected = new AtomicInteger();
      List<Throwable> unexpected = java.util.Collections.synchronizedList(new ArrayList<>());
      int threads = APPLICANTS + 1;
      CountDownLatch ready = new CountDownLatch(threads);
      CountDownLatch start = new CountDownLatch(1);
      ExecutorService executor = Executors.newFixedThreadPool(threads);
      try {
        executor.submit(
            () -> {
              ready.countDown();
              try {
                start.await();
                sessionAdminFacade.updateSession(
                    sessionId,
                    new SessionRequest(LocalDate.now().plusDays(30), "A", REDUCED_CAPACITY));
                reduceSucceeded.incrementAndGet();
              } catch (ConflictException e) {
                if (FacadeErrorCode.CAPACITY_TOO_SMALL.equals(e.getCode())) {
                  reduceRejected.incrementAndGet();
                } else {
                  unexpected.add(e);
                }
              } catch (Throwable e) {
                unexpected.add(e);
              }
            });
        for (int i = 0; i < APPLICANTS; i++) {
          long employeeId = 4_000_000L + i;
          executor.submit(
              () -> {
                ready.countDown();
                try {
                  start.await();
                  enrollmentService.apply(sessionId, employeeId);
                } catch (ConflictException e) {
                  // 정원·대기 상한 초과 등 업무 거절은 정상이다
                } catch (Throwable e) {
                  unexpected.add(e);
                }
              });
        }
        boolean allReady = ready.await(30, TimeUnit.SECONDS);
        start.countDown();
        assertThat(allReady).as("스레드 준비").isTrue();
        executor.shutdown();
        if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
          fail("동시 작업이 60초 안에 끝나지 않았다 (데드락 또는 커넥션 풀 고갈 의심)");
        }
      } finally {
        start.countDown();
        executor.shutdownNow();
        if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
          fail("워커가 30초 안에 종료되지 않았다");
        }
      }

      assertThat(unexpected).as("예상 밖 예외").isEmpty();
      assertThat(reduceSucceeded.get() + reduceRejected.get()).as("축소 시도 결과").isEqualTo(1);
      int finalCapacity = capacityOf(sessionId);
      assertThat(finalCapacity)
          .isEqualTo(reduceSucceeded.get() == 1 ? REDUCED_CAPACITY : INITIAL_CAPACITY);
      assertThat(countByStatus(sessionId, EnrollmentStatus.CONFIRMED))
          .as("라운드 %d 확정 수 <= 최종 정원", round)
          .isLessThanOrEqualTo(finalCapacity);
      assertThat(countByStatus(sessionId, EnrollmentStatus.WAITING))
          .as("라운드 %d 대기 수 <= 대기 상한", round)
          .isLessThanOrEqualTo(WaitingPolicy.limitOf(finalCapacity));
      reduced += reduceSucceeded.get();
      rejected += reduceRejected.get();
    }
    System.out.println("정원 축소 성공 " + reduced + "회, CAPACITY_TOO_SMALL " + rejected + "회");
  }
}
