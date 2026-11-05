package com.example.eduhub.course;

import org.springframework.data.jpa.repository.JpaRepository;

/** 과정 저장소. */
public interface CourseRepository extends JpaRepository<Course, Long> {}
