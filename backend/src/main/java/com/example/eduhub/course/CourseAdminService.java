package com.example.eduhub.course;

import com.example.eduhub.common.error.BadRequestException;
import com.example.eduhub.common.error.ConflictException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자의 과정·회차 등록, 수정, 종료 (FR-03).
 *
 * <p>락 경계(NFR-01): 과정 수정·종료와 회차 추가는 과정 행에, 회차 수정·마감·종료는 회차 행에 비관적 락을 건다. 과정 종료는 과정 행 락을 잡은 뒤 미종료 회차
 * 행에도 락을 걸고 종료한다(D-10). 상태 충돌은 {@link ConflictException}(409)으로 알린다.
 *
 * <p>정원 변경 시 D-12 검사(FR-05)와 D-11 승급(FR-06)은 enrollment를 아는 상위 서비스(facade)가 같은 트랜잭션에서 이 서비스와 함께
 * 호출한다(D-21, D-37, D-43). 이 서비스는 enrollment를 참조하지 않는다.
 */
@Service
@Transactional
public class CourseAdminService {

  private final CourseRepository courseRepository;
  private final CourseSessionRepository courseSessionRepository;
  private final Clock clock;

  public CourseAdminService(
      CourseRepository courseRepository,
      CourseSessionRepository courseSessionRepository,
      Clock clock) {
    this.courseRepository = courseRepository;
    this.courseSessionRepository = courseSessionRepository;
    this.clock = clock;
  }

  /** 과정을 운영 중 상태로 등록한다 (D-22). */
  public CourseDetailResponse createCourse(CourseRequest request) {
    Course course =
        courseRepository.save(
            Course.create(
                request.title().strip(),
                request.category().strip(),
                blankToNull(request.description())));
    return CourseDetailResponse.of(course, List.of());
  }

  /**
   * 과정 정보를 수정한다.
   *
   * @throws CourseNotFoundException 과정이 없을 때
   * @throws ConflictException 종료된 과정일 때 (D-29)
   */
  public CourseDetailResponse updateCourse(Long courseId, CourseRequest request) {
    Course course = lockCourse(courseId);
    if (course.isClosed()) {
      throw new ConflictException("종료된 과정은 수정할 수 없습니다. id=" + courseId);
    }
    course.update(
        request.title().strip(), request.category().strip(), blankToNull(request.description()));
    return detail(course);
  }

  /**
   * 과정을 종료하고, 아직 종료되지 않은 회차도 모두 종료한다 (D-10, D-22). 신청 상태는 바꾸지 않는다.
   *
   * @throws CourseNotFoundException 과정이 없을 때
   * @throws ConflictException 이미 종료된 과정일 때
   */
  public CourseDetailResponse closeCourse(Long courseId) {
    Course course = lockCourse(courseId);
    if (course.isClosed()) {
      throw new ConflictException("이미 종료된 과정입니다. id=" + courseId);
    }
    course.close();
    LocalDateTime endedAt = LocalDateTime.now(clock);
    courseSessionRepository
        .findByCourseIdAndStatusNotForUpdate(courseId, SessionStatus.ENDED)
        .forEach(s -> s.end(endedAt));
    return detail(course);
  }

  /**
   * 과정에 모집 중 회차를 추가한다 (D-07).
   *
   * @throws CourseNotFoundException 과정이 없을 때
   * @throws ConflictException 종료된 과정일 때 (D-29)
   * @throws BadRequestException 시작일이 오늘 이전일 때 (D-29)
   */
  public SessionResponse addSession(Long courseId, SessionRequest request) {
    Course course = lockCourse(courseId);
    if (course.isClosed()) {
      throw new ConflictException("종료된 과정에는 회차를 추가할 수 없습니다. id=" + courseId);
    }
    validateNotPast(request.startDate());
    CourseSession session =
        courseSessionRepository.save(
            CourseSession.create(
                course, request.startDate(), request.place().strip(), request.capacity()));
    return SessionResponse.from(session);
  }

  /**
   * 회차의 시작일, 장소, 정원을 수정한다. 시작일을 바꿀 때만 과거 날짜를 검사한다 (D-29).
   *
   * <p>정원 변경은 회차 행 락 안에서 한다. D-12 검사는 facade.SessionAdminFacade(D-37), D-11 승급은 SessionAdminFacade가
   * 한다(D-43).
   *
   * @throws SessionNotFoundException 회차가 없을 때
   * @throws ConflictException 종료된 회차일 때 (D-29)
   * @throws BadRequestException 바꾸려는 시작일이 오늘 이전일 때
   */
  public SessionResponse updateSession(Long sessionId, SessionRequest request) {
    CourseSession session = lockSession(sessionId);
    if (session.isEnded()) {
      throw new ConflictException("종료된 회차는 수정할 수 없습니다. id=" + sessionId);
    }
    if (!Objects.equals(session.getStartDate(), request.startDate())) {
      validateNotPast(request.startDate());
    }
    // D-12 검사는 facade.SessionAdminFacade(D-37), SessionAdminFacade가 D-11 승급(D-43)
    session.update(request.startDate(), request.place().strip(), request.capacity());
    return SessionResponse.from(session);
  }

  /**
   * 회차 신청을 마감한다 (D-07: 모집 중 → 신청 마감).
   *
   * @throws SessionNotFoundException 회차가 없을 때
   * @throws ConflictException 모집 중이 아닐 때
   */
  public SessionResponse closeRegistration(Long sessionId) {
    CourseSession session = lockSession(sessionId);
    if (session.getStatus() != SessionStatus.RECRUITING) {
      throw new ConflictException("모집 중인 회차만 마감할 수 있습니다. id=" + sessionId);
    }
    session.closeRegistration();
    return SessionResponse.from(session);
  }

  /**
   * 회차를 종료한다 (D-07). 신청 상태는 바꾸지 않는다 (D-09).
   *
   * @throws SessionNotFoundException 회차가 없을 때
   * @throws ConflictException 이미 종료된 회차일 때
   */
  public SessionResponse endSession(Long sessionId) {
    CourseSession session = lockSession(sessionId);
    if (session.isEnded()) {
      throw new ConflictException("이미 종료된 회차입니다. id=" + sessionId);
    }
    session.end(LocalDateTime.now(clock));
    return SessionResponse.from(session);
  }

  private Course lockCourse(Long courseId) {
    return courseRepository
        .findByIdForUpdate(courseId)
        .orElseThrow(() -> new CourseNotFoundException(courseId));
  }

  private CourseSession lockSession(Long sessionId) {
    return courseSessionRepository
        .findByIdForUpdate(sessionId)
        .orElseThrow(() -> new SessionNotFoundException(sessionId));
  }

  private CourseDetailResponse detail(Course course) {
    return CourseDetailResponse.of(
        course, courseSessionRepository.findByCourse_IdOrderByStartDateAscIdAsc(course.getId()));
  }

  private static void validateNotPast(LocalDate startDate) {
    if (startDate.isBefore(LocalDate.now())) {
      throw new BadRequestException("회차 시작일은 오늘 이전일 수 없습니다: " + startDate);
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }
}
