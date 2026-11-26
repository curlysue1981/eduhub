package com.example.eduhub.facade;

import com.example.eduhub.auth.Employee;
import com.example.eduhub.auth.EmployeeRepository;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionStatus;
import com.example.eduhub.enrollment.Enrollment;
import com.example.eduhub.enrollment.EnrollmentRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개발용 수강 신청 데이터를 넣는다 (D-50). dev 프로필에서만 동작하고, test 프로필에서는 빈으로 등록되지 않는다.
 *
 * <p>D-30을 거치지 않는 dev 전용 경로. 운영 코드에서 쓰지 않는다. 시작일이 지난 종료 회차에 E1001·E1002의 확정 신청을 직접 저장한다(FR-08 수료
 * 확인용).
 */
@Component
@Profile("dev")
@Order(3)
public class DevEnrollmentDataInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DevEnrollmentDataInitializer.class);

  private static final String COURSE_TITLE = "자바 기초";
  private static final List<String> EMPLOYEE_NOS = List.of("E1001", "E1002");

  private final EmployeeRepository employeeRepository;
  private final CourseSessionRepository courseSessionRepository;
  private final EnrollmentRepository enrollmentRepository;

  public DevEnrollmentDataInitializer(
      EmployeeRepository employeeRepository,
      CourseSessionRepository courseSessionRepository,
      EnrollmentRepository enrollmentRepository) {
    this.employeeRepository = employeeRepository;
    this.courseSessionRepository = courseSessionRepository;
    this.enrollmentRepository = enrollmentRepository;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    int created = seed(COURSE_TITLE);
    if (created > 0) {
      log.info("개발용 확정 신청 {}개를 넣었습니다.", created);
    }
  }

  /**
   * 종료된 회차에 두 사원의 확정 신청을 넣는다. 건너뛰는 경우 0을 돌려준다.
   *
   * @param courseTitle 종료 회차를 찾을 과정 제목
   * @return 넣은 신청 수
   */
  int seed(String courseTitle) {
    List<Optional<Long>> employeeIds = EMPLOYEE_NOS.stream().map(this::findEmployeeId).toList();
    if (employeeIds.stream().anyMatch(Optional::isEmpty)) {
      log.info("개발용 사원 계정이 없어 개발용 신청 데이터를 넣지 않습니다.");
      return 0;
    }
    List<Long> ids = employeeIds.stream().map(Optional::get).toList();
    if (enrollmentRepository.existsByEmployeeIdIn(ids)) {
      log.info("개발용 사원의 신청이 이미 있어 개발용 신청 데이터를 넣지 않습니다.");
      return 0;
    }
    List<CourseSession> ended =
        courseSessionRepository.findByCourse_TitleAndStatusOrderByStartDateAscIdAsc(
            courseTitle, SessionStatus.ENDED);
    if (ended.isEmpty()) {
      log.warn("'{}' 과정의 종료된 회차가 없어 개발용 신청 데이터를 넣지 않습니다.", courseTitle);
      return 0;
    }
    CourseSession session = ended.get(0);
    LocalDateTime appliedAt = session.getStartDate().minusDays(7).atTime(9, 0);
    for (Long employeeId : ids) {
      enrollmentRepository.save(Enrollment.confirm(session.getId(), employeeId, appliedAt));
    }
    enrollmentRepository.flush();
    return ids.size();
  }

  private Optional<Long> findEmployeeId(String employeeNo) {
    return employeeRepository.findByEmployeeNo(employeeNo).map(Employee::getId);
  }
}
