package com.example.eduhub.course;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 회차 저장소. */
public interface CourseSessionRepository extends JpaRepository<CourseSession, Long> {

  /** 과정의 회차를 시작일 순으로 조회한다 (FR-02). */
  List<CourseSession> findByCourse_IdOrderByStartDateAscIdAsc(Long courseId);

  /** 과정 제목과 회차 상태로 회차를 시작일 순으로 조회한다. dev 데이터 초기화용이다 (D-50). */
  List<CourseSession> findByCourse_TitleAndStatusOrderByStartDateAscIdAsc(
      String title, SessionStatus status);

  /** 회차와 과정을 SQL 한 번으로 읽는다 (FR-08). 락은 걸지 않는다. */
  @Query("select s from CourseSession s join fetch s.course where s.id = :id")
  Optional<CourseSession> findWithCourseById(@Param("id") Long id);

  /** 회차 행에 쓰기 락을 걸고 조회한다. 정원·상태 변경은 이 락 안에서 한다 (NFR-01). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from CourseSession s where s.id = :id")
  Optional<CourseSession> findByIdForUpdate(@Param("id") Long id);

  /** 과정의 회차 중 주어진 상태가 아닌 회차에 쓰기 락을 걸고 조회한다. 과정 종료 시 미종료 회차를 종료하는 데 쓴다 (D-10). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from CourseSession s where s.course.id = :courseId and s.status <> :status")
  List<CourseSession> findByCourseIdAndStatusNotForUpdate(
      @Param("courseId") Long courseId, @Param("status") SessionStatus status);
}
