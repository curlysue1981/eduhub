package com.example.eduhub.enrollment;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 수강 신청 저장소 (FR-04). 수량 판단은 회차 행 락을 잡은 뒤에만 호출한다(NFR-01). */
public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

  boolean existsBySessionIdAndEmployeeIdAndStatusIn(
      Long sessionId, Long employeeId, Collection<EnrollmentStatus> statuses);

  long countBySessionIdAndStatus(Long sessionId, EnrollmentStatus status);

  /** 회차별 해당 상태의 신청 수를 한 번에 센다(NFR-02). 신청이 없는 회차는 결과에 없다. */
  @Query(
      "select e.sessionId as sessionId, count(e) as count from Enrollment e"
          + " where e.sessionId in :sessionIds and e.status = :status group by e.sessionId")
  List<SessionCount> countBySessionIds(
      @Param("sessionIds") Collection<Long> sessionIds, @Param("status") EnrollmentStatus status);

  /** 회차별 신청 수 집계 행. */
  interface SessionCount {
    Long getSessionId();

    long getCount();
  }
}
