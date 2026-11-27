package com.example.eduhub.enrollment;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회차 명단용 신청 조회 (FR-08). 락 없이 읽는다. facade가 Repository를 직접 부르지 않도록 둔 공개 API다 (D-33). */
@Service
@Transactional(readOnly = true)
public class RosterQueryService {

  private final EnrollmentRepository enrollmentRepository;

  public RosterQueryService(EnrollmentRepository enrollmentRepository) {
    this.enrollmentRepository = enrollmentRepository;
  }

  /** 회차의 확정·수료·대기 신청을 신청순(applied_at, id)으로 SQL 한 번에 준다 (NFR-02, D-34). 취소는 제외한다. */
  public List<RosterRow> findRosterRows(Long sessionId) {
    return enrollmentRepository.findRosterRows(sessionId);
  }
}
