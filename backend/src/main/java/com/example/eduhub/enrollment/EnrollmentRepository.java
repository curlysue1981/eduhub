package com.example.eduhub.enrollment;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 수강 신청 저장소 (FR-04). 수량 판단은 회차 행 락을 잡은 뒤에만 호출한다(NFR-01). */
public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

  boolean existsBySessionIdAndEmployeeIdAndStatusIn(
      Long sessionId, Long employeeId, Collection<EnrollmentStatus> statuses);

  /** 주어진 사원들의 신청이 하나라도 있는지 본다(상태 무관). dev 데이터 초기화용이다 (D-50). */
  boolean existsByEmployeeIdIn(Collection<Long> employeeIds);

  long countBySessionIdAndStatus(Long sessionId, EnrollmentStatus status);

  /** 회차별 해당 상태의 신청 수를 한 번에 센다(NFR-02). 신청이 없는 회차는 결과에 없다. */
  @Query(
      "select e.sessionId as sessionId, count(e) as count from Enrollment e"
          + " where e.sessionId in :sessionIds and e.status = :status group by e.sessionId")
  List<SessionCount> countBySessionIds(
      @Param("sessionIds") Collection<Long> sessionIds, @Param("status") EnrollmentStatus status);

  /**
   * 같은 회차에서 주어진 신청보다 앞선 대기 신청 수를 센다 (FR-05, D-34). 순서는 {@code (applied_at, id)} 오름차순이다. 대기 순번 = 결과
   * + 1.
   */
  @Query(
      "select count(e) from Enrollment e where e.sessionId = :sessionId"
          + " and e.status = com.example.eduhub.enrollment.EnrollmentStatus.WAITING"
          + " and (e.appliedAt < :appliedAt or (e.appliedAt = :appliedAt and e.id < :id))")
  long countWaitingAhead(
      @Param("sessionId") Long sessionId,
      @Param("appliedAt") LocalDateTime appliedAt,
      @Param("id") Long id);

  /** 락 전에 엔티티를 영속성 컨텍스트에 올리지 않으려고 회차 ID만 읽는다 (NFR-01). */
  @Query("select e.sessionId from Enrollment e where e.id = :id")
  Optional<Long> findSessionIdById(@Param("id") Long id);

  /** 대기 순서 D-34·D-40. 회차 락 안에서만 호출한다. */
  List<Enrollment> findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(
      Long sessionId, EnrollmentStatus status, Pageable pageable);

  /** 회차별 신청 수 집계 행. */
  interface SessionCount {
    Long getSessionId();

    long getCount();
  }
}
