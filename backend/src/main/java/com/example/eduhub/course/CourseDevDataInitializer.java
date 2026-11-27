package com.example.eduhub.course;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개발용 과정·회차 데이터를 넣는다. dev 프로필에서만 동작하고, test 프로필에서는 빈으로 등록되지 않는다.
 *
 * <p>과정 테이블이 비어 있을 때만 넣는다. 이미 데이터가 있으면(다른 팀원이 넣었거나 이전 실행) 건너뛴다. 회차 날짜는 실행일 기준으로 잡아서 모집 중·마감·종료 회차가
 * 항상 섞여 있게 한다.
 */
@Component
@Profile("dev")
@Order(1)
public class CourseDevDataInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(CourseDevDataInitializer.class);

  private final CourseRepository courseRepository;
  private final CourseSessionRepository courseSessionRepository;
  private final Clock clock;

  public CourseDevDataInitializer(
      CourseRepository courseRepository,
      CourseSessionRepository courseSessionRepository,
      Clock clock) {
    this.courseRepository = courseRepository;
    this.courseSessionRepository = courseSessionRepository;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (courseRepository.count() > 0) {
      log.info("과정 데이터가 이미 있어 개발용 데이터를 넣지 않습니다.");
      return;
    }
    int courses = seed(LocalDate.now());
    log.info("개발용 과정 {}개와 회차를 넣었습니다.", courses);
  }

  /**
   * 개발용 데이터를 넣는다. 과정 12개(분류 4종, 종료 과정 2개 포함)와 회차를 만든다.
   *
   * @param today 회차 날짜의 기준일
   * @return 넣은 과정 수
   */
  int seed(LocalDate today) {
    // 개발: 제목 부분 일치 검색(D-20) 확인용으로 "자바"가 들어간 과정을 여러 개 둔다
    Course javaBasic = open("자바 기초", "개발", "자바 문법과 객체지향 기초를 익힌다.");
    session(javaBasic, today.plusDays(14), "본사 3층 교육장", 20, null);
    session(javaBasic, today.plusDays(45), "본사 3층 교육장", 20, null);
    session(javaBasic, today.minusDays(30), "본사 3층 교육장", 20, SessionStatus.ENDED);

    Course springBoot = open("자바 스프링 부트 실전", "개발", "Spring Boot로 REST API를 만든다.");
    session(springBoot, today.plusDays(7), "온라인(Teams)", 30, SessionStatus.REGISTRATION_CLOSED);
    session(springBoot, today.plusDays(40), "온라인(Teams)", 30, null);

    Course react = open("React 입문", "개발", "React 18과 TypeScript로 화면을 만든다.");
    session(react, today.plusDays(21), "본사 5층 세미나실", 15, null);

    Course git = open("Git 협업 워크숍", "개발", null);
    session(git, today.plusDays(3), "본사 3층 교육장", 1, null);

    Course sql = open("SQL 성능 100% 활용", "데이터", "실행 계획과 인덱스로 쿼리를 튜닝한다.");
    session(sql, today.plusDays(10), "본사 5층 세미나실", 12, null);
    session(sql, today.plusDays(60), "본사 5층 세미나실", 12, null);

    open("데이터 분석 기초", "데이터", "회차가 아직 없는 과정.");

    Course coaching = open("신임 팀장 코칭", "리더십", "1:1 코칭 대화법을 연습한다.");
    session(coaching, today.plusDays(30), "연수원 A동", 10, null);

    Course feedback = open("피드백 대화법", "리더십", null);
    session(feedback, today.minusDays(7), "연수원 B동", 25, SessionStatus.ENDED);
    session(feedback, today.plusDays(5), "연수원 B동", 25, SessionStatus.REGISTRATION_CLOSED);

    Course security = open("정보보안 필수 교육", "직무공통", "연 1회 필수 이수 과정.");
    session(security, today.plusDays(2), "온라인(LMS)", 200, null);
    session(security, today.plusDays(90), "온라인(LMS)", 200, null);

    Course writing = open("보고서 작성법", "직무공통", "한 장 보고서 작성 요령.");
    session(writing, today.plusDays(18), "본사 3층 교육장", 20, null);

    // 종료된 과정: 목록에는 안 나오고 상세로만 조회된다 (D-25). 회차도 모두 종료 (D-10)
    Course legacyJava = closed("자바 8 레거시 유지보수", "개발", "종료된 과정.");
    session(legacyJava, today.minusDays(120), "본사 3층 교육장", 20, SessionStatus.ENDED);

    closed("오피스 2016 활용", "직무공통", "종료된 과정.");

    return 12;
  }

  private Course open(String title, String category, String description) {
    return courseRepository.save(Course.create(title, category, description));
  }

  private Course closed(String title, String category, String description) {
    Course course = Course.create(title, category, description);
    course.close();
    return courseRepository.save(course);
  }

  /** 회차를 만든다. {@code status}가 null이면 모집 중으로 둔다. */
  private void session(
      Course course, LocalDate startDate, String place, int capacity, SessionStatus status) {
    CourseSession session = CourseSession.create(course, startDate, place, capacity);
    if (status == SessionStatus.REGISTRATION_CLOSED) {
      session.closeRegistration();
    } else if (status == SessionStatus.ENDED) {
      session.end(LocalDateTime.now(clock));
    }
    courseSessionRepository.save(session);
  }
}
