package com.example.eduhub.facade;

import com.example.eduhub.course.CourseDetailResponse;
import com.example.eduhub.course.CourseNotFoundException;
import com.example.eduhub.course.CourseQueryService;
import com.example.eduhub.course.SessionResponse;
import com.example.eduhub.enrollment.EnrollmentRepository;
import com.example.eduhub.enrollment.EnrollmentRepository.SessionCount;
import com.example.eduhub.enrollment.EnrollmentStatus;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 과정 상세 조회에 회차별 남은 자리를 반영하는 상위 조회 서비스 (FR-02, FR-04, D-33). */
@Service
@Transactional(readOnly = true)
public class CourseDetailFacade {

  private final CourseQueryService courseQueryService;
  private final EnrollmentRepository enrollmentRepository;

  public CourseDetailFacade(
      CourseQueryService courseQueryService, EnrollmentRepository enrollmentRepository) {
    this.courseQueryService = courseQueryService;
    this.enrollmentRepository = enrollmentRepository;
  }

  /**
   * 과정 상세를 조회하고 회차별 확정 신청 수를 한 번의 집계로 세어 남은 자리를 계산한다 (NFR-02, D-33).
   *
   * @throws CourseNotFoundException 과정이 없을 때
   */
  public CourseDetailResponse getCourse(Long id) {
    CourseDetailResponse detail = courseQueryService.getCourse(id);
    List<Long> sessionIds = detail.sessions().stream().map(SessionResponse::id).toList();
    if (sessionIds.isEmpty()) {
      return detail;
    }
    Map<Long, Long> confirmed = new HashMap<>();
    for (SessionCount row :
        enrollmentRepository.countBySessionIds(sessionIds, EnrollmentStatus.CONFIRMED)) {
      confirmed.put(row.getSessionId(), row.getCount());
    }
    return detail.withConfirmedCounts(confirmed);
  }
}
