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

  /**
   * 사원의 신청 내역을 회차·과정 정보와 함께 SQL 한 번으로 읽는다 (FR-07, NFR-02). 정렬은 최근 신청순, 같으면 id 내림차순이다 (D-54).
   *
   * <p>대기 순번용 하위 쿼리는 countWaitingAhead와 같은 규칙(D-34)이다. 바꿀 때 둘 다 바꾼다.
   *
   * @param status null이면 전체
   */
  @Query(
      "select new com.example.eduhub.enrollment.MyEnrollmentRow("
          + "e.id, s.id, c.id, c.title, s.startDate, s.place, s.status, e.status, e.appliedAt,"
          + " (case when e.status = com.example.eduhub.enrollment.EnrollmentStatus.WAITING then"
          + " (select count(w) from Enrollment w where w.sessionId = e.sessionId"
          + " and w.status = com.example.eduhub.enrollment.EnrollmentStatus.WAITING"
          + " and (w.appliedAt < e.appliedAt or (w.appliedAt = e.appliedAt and w.id < e.id)))"
          + " else null end))"
          + " from Enrollment e join CourseSession s on s.id = e.sessionId join s.course c"
          + " where e.employeeId = :employeeId and (:status is null or e.status = :status)"
          + " order by e.appliedAt desc, e.id desc")
  List<MyEnrollmentRow> findMyEnrollments(
      @Param("employeeId") Long employeeId, @Param("status") EnrollmentStatus status);

  /** 락 전에 엔티티를 영속성 컨텍스트에 올리지 않으려고 회차 ID만 읽는다 (NFR-01). */
  @Query("select e.sessionId from Enrollment e where e.id = :id")
  Optional<Long> findSessionIdById(@Param("id") Long id);

  /** 대기 순서 D-34·D-40. 회차 락 안에서만 호출한다. */
  List<Enrollment> findBySessionIdAndStatusOrderByAppliedAtAscIdAsc(
      Long sessionId, EnrollmentStatus status, Pageable pageable);

  /** 수료·수료 취소 대상 신청을 한 번에 읽는다 (FR-08, D-56). 회차 락 안에서만 호출한다 (NFR-01). */
  List<Enrollment> findBySessionIdAndEmployeeIdIn(Long sessionId, Collection<Long> employeeIds);

  /**
   * 회차 명단 행을 SQL 한 번으로 읽는다 (FR-08). 확정·수료·대기만, 신청순 {@code (applied_at, id)} 오름차순이다 (D-34). 대기 순번은
   * 대기 행의 목록 위치로 계산한다.
   */
  @Query(
      "select new com.example.eduhub.enrollment.RosterRow(e.id, e.employeeId, e.status, e.appliedAt)"
          + " from Enrollment e where e.sessionId = :sessionId and e.status in"
          + " (com.example.eduhub.enrollment.EnrollmentStatus.CONFIRMED,"
          + " com.example.eduhub.enrollment.EnrollmentStatus.COMPLETED,"
          + " com.example.eduhub.enrollment.EnrollmentStatus.WAITING)"
          + " order by e.appliedAt, e.id")
  List<RosterRow> findRosterRows(@Param("sessionId") Long sessionId);

  /** 회차별 신청 수 집계 행. */
  interface SessionCount {
    Long getSessionId();

    long getCount();
  }
}
