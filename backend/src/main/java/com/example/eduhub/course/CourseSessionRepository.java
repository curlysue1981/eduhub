package com.example.eduhub.course;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** 회차 저장소. */
public interface CourseSessionRepository extends JpaRepository<CourseSession, Long> {

  /** 과정의 회차를 시작일 순으로 조회한다 (FR-02). */
  List<CourseSession> findByCourse_IdOrderByStartDateAscIdAsc(Long courseId);
}
