package com.example.eduhub.course;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 개발용 데이터가 스키마 제약(CHECK, FK)을 통과해 저장되는지 확인한다. 실제 DB(D-24), 롤백.
 *
 * <p>dev 프로필 빈이라 컨텍스트에는 없으므로 직접 만들어 {@code seed()}를 부른다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class CourseDevDataInitializerTest {

  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;

  @Test
  void seed_savesCoursesAndSessions() {
    long coursesBefore = courseRepository.count();
    long sessionsBefore = courseSessionRepository.count();

    int seeded =
        new CourseDevDataInitializer(
                courseRepository, courseSessionRepository, Clock.systemDefaultZone())
            .seed(LocalDate.of(2026, 11, 5));
    courseRepository.flush();

    assertThat(seeded).isEqualTo(12);
    assertThat(courseRepository.count() - coursesBefore).isEqualTo(12);
    assertThat(courseSessionRepository.count() - sessionsBefore).isEqualTo(16);
  }
}
