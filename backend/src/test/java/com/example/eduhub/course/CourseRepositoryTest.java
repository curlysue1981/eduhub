package com.example.eduhub.course;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

/** 개발 SQL Server(D-24)에서 Flyway 스키마로 저장·조회를 확인한다. 테스트 데이터는 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class CourseRepositoryTest {

  @Autowired private CourseRepository courseRepository;
  @Autowired private TestEntityManager entityManager;

  @Test
  void save_thenFindById_returnsSameCourse() {
    Course saved = courseRepository.save(Course.create("자바 기초", "개발", "한글 설명"));
    entityManager.flush();
    entityManager.clear();

    Course found = courseRepository.findById(saved.getId()).orElseThrow();

    assertThat(found.getTitle()).isEqualTo("자바 기초");
    assertThat(found.getCategory()).isEqualTo("개발");
    assertThat(found.getDescription()).isEqualTo("한글 설명");
    assertThat(found.getStatus()).isEqualTo(CourseStatus.OPEN);
  }
}
