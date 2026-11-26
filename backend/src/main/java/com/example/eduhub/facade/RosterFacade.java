package com.example.eduhub.facade;

import com.example.eduhub.auth.EmployeeQueryService;
import com.example.eduhub.auth.EmployeeSummary;
import com.example.eduhub.course.CourseQueryService;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionWithCourse;
import com.example.eduhub.enrollment.EnrollmentStatus;
import com.example.eduhub.enrollment.RosterQueryService;
import com.example.eduhub.enrollment.RosterRow;
import com.example.eduhub.facade.RosterResponse.RosterEntry;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회차 명단 조회 (FR-08, D-58). course·enrollment·auth를 차례로 한 번씩 불러 합친다. SQL은 신청자 1000명 이하면 3회다(사원 조회는
 * 1000명 단위, NFR-02). 락 없이 읽으므로 대기 순번은 조회 시점의 값이다(D-04).
 */
@Service
@Transactional(readOnly = true)
public class RosterFacade {

  private final CourseQueryService courseQueryService;
  private final RosterQueryService rosterQueryService;
  private final EmployeeQueryService employeeQueryService;
  private final Clock clock;

  public RosterFacade(
      CourseQueryService courseQueryService,
      RosterQueryService rosterQueryService,
      EmployeeQueryService employeeQueryService,
      Clock clock) {
    this.courseQueryService = courseQueryService;
    this.rosterQueryService = rosterQueryService;
    this.employeeQueryService = employeeQueryService;
    this.clock = clock;
  }

  /**
   * 회차의 확정·수료자와 대기자 명단을 준다. 대기 순번은 대기 목록의 위치 + 1이다(D-34).
   *
   * @throws SessionNotFoundException 회차가 없을 때
   */
  public RosterResponse roster(Long sessionId) {
    SessionWithCourse session = courseQueryService.getSessionWithCourse(sessionId);
    List<RosterRow> rows = rosterQueryService.findRosterRows(sessionId);
    Map<Long, EmployeeSummary> employees =
        employeeQueryService.findSummaries(
            rows.stream().map(RosterRow::employeeId).distinct().toList());

    List<RosterEntry> enrolled = new ArrayList<>();
    List<RosterEntry> waiting = new ArrayList<>();
    for (RosterRow row : rows) {
      EmployeeSummary employee = employees.get(row.employeeId());
      boolean isWaiting = row.status() == EnrollmentStatus.WAITING;
      RosterEntry entry =
          new RosterEntry(
              row.enrollmentId(),
              row.employeeId(),
              employee == null ? null : employee.employeeNo(),
              employee == null ? null : employee.name(),
              row.status(),
              row.appliedAt(),
              isWaiting ? waiting.size() + 1 : null);
      (isWaiting ? waiting : enrolled).add(entry);
    }

    boolean completionAvailable =
        session.isEnded() && !session.startDate().isAfter(LocalDate.now(clock));
    return new RosterResponse(
        session.sessionId(),
        session.courseId(),
        session.courseTitle(),
        session.startDate(),
        session.place(),
        session.capacity(),
        session.status(),
        completionAvailable,
        enrolled,
        waiting);
  }
}
