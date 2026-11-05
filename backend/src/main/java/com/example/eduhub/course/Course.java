package com.example.eduhub.course;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Nationalized;

/** 교육과정. 상태는 setter 없이 {@link #close()}로만 바꾼다. */
@Entity
@Table(name = "course")
public class Course {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Nationalized
  @Column(nullable = false, length = 200)
  private String title;

  /** 자유 문자열 (D-23). */
  @Nationalized
  @Column(nullable = false, length = 50)
  private String category;

  @Nationalized
  @Column(columnDefinition = "nvarchar(max)")
  private String description;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private CourseStatus status;

  protected Course() {}

  private Course(String title, String category, String description) {
    this.title = title;
    this.category = category;
    this.description = description;
    this.status = CourseStatus.OPEN;
  }

  /** 운영 중 상태의 과정을 만든다 (D-22). */
  public static Course create(String title, String category, String description) {
    return new Course(title, category, description);
  }

  /**
   * 과정을 종료한다 (D-22). 아직 종료되지 않은 회차 종료(D-10)는 서비스가 처리한다.
   *
   * @throws IllegalStateException 이미 종료된 과정일 때
   */
  public void close() {
    if (status == CourseStatus.CLOSED) {
      throw new IllegalStateException("이미 종료된 과정입니다. id=" + id);
    }
    this.status = CourseStatus.CLOSED;
  }

  public Long getId() {
    return id;
  }

  public String getTitle() {
    return title;
  }

  public String getCategory() {
    return category;
  }

  public String getDescription() {
    return description;
  }

  public CourseStatus getStatus() {
    return status;
  }
}
