package com.example.eduhub.course;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 과정 저장소. */
public interface CourseRepository extends JpaRepository<Course, Long> {

  /**
   * 과정을 검색한다 (FR-01). 조건이 null이면 그 조건은 적용하지 않는다.
   *
   * @param status 과정 상태. null이면 모든 상태 (관리자 목록, D-27)
   * @param titlePattern 제목 LIKE 패턴. 와일드카드 문자는 {@code \}로 이스케이프되어 있어야 한다 (D-20)
   * @param category 분류. 완전 일치 (D-26)
   */
  @Query(
      """
      select c from Course c
      where (:status is null or c.status = :status)
        and (:titlePattern is null or c.title like :titlePattern escape '\\')
        and (:category is null or c.category = :category)
      """)
  Page<Course> search(
      @Param("status") CourseStatus status,
      @Param("titlePattern") String titlePattern,
      @Param("category") String category,
      Pageable pageable);

  /** 과정 행에 쓰기 락을 걸고 조회한다. 과정 종료와 회차 추가가 서로 엇갈리지 않게 한다. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Course c where c.id = :id")
  Optional<Course> findByIdForUpdate(@Param("id") Long id);
}
