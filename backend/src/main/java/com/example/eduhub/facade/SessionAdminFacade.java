package com.example.eduhub.facade;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.CourseAdminService;
import com.example.eduhub.course.CourseSession;
import com.example.eduhub.course.CourseSessionRepository;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionRequest;
import com.example.eduhub.course.SessionResponse;
import com.example.eduhub.enrollment.EnrollmentService;
import com.example.eduhub.enrollment.EnrollmentStatus;
import com.example.eduhub.enrollment.WaitingPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회차 수정 상위 서비스 (D-12, D-21, D-37). 회차 행 락을 먼저 잡고, 정원을 줄일 때 확정·대기 수를 확인한 뒤 course의 회차 수정을 같은 트랜잭션에서
 * 호출한다. course는 enrollment를 참조하지 않는다.
 */
@Service
@Transactional
public class SessionAdminFacade {

  private final CourseSessionRepository courseSessionRepository;
  private final CourseAdminService courseAdminService;
  private final EnrollmentService enrollmentService;

  public SessionAdminFacade(
      CourseSessionRepository courseSessionRepository,
      CourseAdminService courseAdminService,
      EnrollmentService enrollmentService) {
    this.courseSessionRepository = courseSessionRepository;
    this.courseAdminService = courseAdminService;
    this.enrollmentService = enrollmentService;
  }

  /**
   * 회차를 수정한다. 종료되지 않은 회차의 정원을 줄일 때는 확정 수가 새 정원 이하이고 대기 수가 새 대기 상한({@link WaitingPolicy#limitOf})
   * 이하여야 한다 (D-12).
   *
   * @throws SessionNotFoundException 회차가 없을 때 (404)
   * @throws ConflictException 종료된 회차일 때 (409), 정원 축소 불가일 때 (409, code CAPACITY_TOO_SMALL)
   * @throws com.example.eduhub.common.error.BadRequestException 바꾸려는 시작일이 오늘 이전일 때 (400)
   */
  public SessionResponse updateSession(Long sessionId, SessionRequest request) {
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(() -> new SessionNotFoundException(sessionId));

    // 종료 회차는 검사하지 않고 course의 종료 409가 먼저 나오게 한다
    if (!session.isEnded() && request.capacity() < session.getCapacity()) {
      int newCapacity = request.capacity();
      int newWaitingLimit = WaitingPolicy.limitOf(newCapacity);
      long confirmed = enrollmentService.countActive(sessionId, EnrollmentStatus.CONFIRMED);
      long waiting = enrollmentService.countActive(sessionId, EnrollmentStatus.WAITING);
      if (confirmed > newCapacity || waiting > newWaitingLimit) {
        throw FacadeErrorCode.capacityTooSmall(sessionId, confirmed, waiting, newCapacity);
      }
    }

    SessionResponse response = courseAdminService.updateSession(sessionId, request);
    // FR-06: 정원 증가 시 D-11 승급을 여기서 호출한다
    // FR-06 전에는 정원을 늘려도 대기자가 승급되지 않아 새 신청자가 먼저 확정될 수 있다(설계명세 위험 항목)
    return response;
  }
}
