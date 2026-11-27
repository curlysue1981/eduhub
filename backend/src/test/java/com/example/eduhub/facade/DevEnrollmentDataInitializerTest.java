package com.example.eduhub.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.auth.Employee;
import com.example.eduhub.auth.EmployeeRepository;
import com.example.eduhub.auth.EmployeeRole;
import com.example.eduhub.course.Course;
import com.example.eduhub.course.CourseRepository;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionStatus;
import com.example.eduhub.enrollment.Enrollment;
import com.example.eduhub.enrollment.EnrollmentRepository;
import com.example.eduhub.enrollment.EnrollmentStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * dev 신청 데이터가 스키마 제약을 통과해 저장되는지 확인한다. 실제 DB(D-24), 롤백. dev 빈이라 직접 만들어 호출한다. 공유 DB에 이미 있는 데이터와 겹치지
 * 않게 과정 제목은 테스트마다 유일한 값을 쓴다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class DevEnrollmentDataInitializerTest {

  @Autowired private EmployeeRepository employeeRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;

  private DevEnrollmentDataInitializer initializer() {
    return new DevEnrollmentDataInitializer(
        employeeRepository, courseSessionRepository, enrollmentRepository);
  }

  /** E1001·E1002가 없으면 만들고, 이미 있으면 쓴다. 두 사원의 기존 신청은 (롤백되는) 이 트랜잭션 안에서 지운다. */
  private List<Long> ensureEmployees() {
    List<Long> ids =
        List.of("E1001", "E1002").stream()
            .map(
                no ->
                    employeeRepository
                        .findByEmployeeNo(no)
                        .orElseGet(
                            () ->
                                employeeRepository.saveAndFlush(
                                    Employee.create(
                                        no,
                                        "테스트",
                                        "{noop}x",
                                        EmployeeRole.EMPLOYEE,
                                        LocalDateTime.now()))))
            .map(Employee::getId)
            .toList();
    enrollmentRepository.deleteAll(
        enrollmentRepository.findAll().stream()
            .filter(e -> ids.contains(e.getEmployeeId()))
            .toList());
    enrollmentRepository.flush();
    return ids;
  }

  private CourseSession endedSession(String title, LocalDate startDate) {
    Course course = courseRepository.save(Course.create(title, "개발", null));
    CourseSession session = CourseSession.create(course, startDate, "본사", 20);
    session.end(LocalDateTime.now());
    return courseSessionRepository.saveAndFlush(session);
  }

  @Test
  void seed_endedSessionExists_createsTwoConfirmed() {
    List<Long> ids = ensureEmployees();
    String title = "dev-" + UUID.randomUUID();
    LocalDate start = LocalDate.of(2026, 10, 20);
    CourseSession session = endedSession(title, start);

    int created = initializer().seed(title);

    assertThat(created).isEqualTo(2);
    List<Enrollment> saved =
        enrollmentRepository.findAll().stream()
            .filter(e -> e.getSessionId().equals(session.getId()))
            .toList();
    assertThat(saved).hasSize(2);
    assertThat(saved)
        .allSatisfy(
            e -> {
              assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
              assertThat(e.getAppliedAt()).isEqualTo(LocalDateTime.of(2026, 10, 13, 9, 0));
            });
    assertThat(saved)
        .extracting(Enrollment::getEmployeeId)
        .containsExactlyInAnyOrderElementsOf(ids);
    assertThat(session.getStatus()).isEqualTo(SessionStatus.ENDED);

    // 이미 신청이 있으면 다시 넣지 않는다
    assertThat(initializer().seed(title)).isZero();
  }

  @Test
  void seed_noEndedSession_createsNothing() {
    ensureEmployees();
    long before = enrollmentRepository.count();

    int created = initializer().seed("없는-과정-" + UUID.randomUUID());

    assertThat(created).isZero();
    assertThat(enrollmentRepository.count()).isEqualTo(before);
  }
}
