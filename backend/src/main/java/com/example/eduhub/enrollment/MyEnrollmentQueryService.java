package com.example.eduhub.enrollment;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 신청 내역 조회 (FR-07). 락 없이 읽으므로 대기 순번은 조회 시점의 값이다(D-04). */
@Service
@Transactional(readOnly = true)
public class MyEnrollmentQueryService {

  private final EnrollmentRepository enrollmentRepository;
  private final Clock clock;

  public MyEnrollmentQueryService(EnrollmentRepository enrollmentRepository, Clock clock) {
    this.enrollmentRepository = enrollmentRepository;
    this.clock = clock;
  }

  /**
   * 사원의 신청 내역을 최근 신청순으로 전부 준다 (FR-07, D-54). 쿼리는 한 번이다(NFR-02).
   *
   * @param status 선택. null이면 전체
   */
  @Transactional(readOnly = true)
  public List<MyEnrollmentResponse> find(Long employeeId, EnrollmentStatus status) {
    LocalDate today = LocalDate.now(clock);
    return enrollmentRepository.findMyEnrollments(employeeId, status).stream()
        .map(row -> MyEnrollmentResponse.of(row, today))
        .toList();
  }
}
