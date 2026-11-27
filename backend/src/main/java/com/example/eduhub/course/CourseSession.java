package com.example.eduhub.course;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.Nationalized;

/** 과정의 회차 (D-19). 상태는 setter 없이 {@link #closeRegistration()}, {@link #end(LocalDateTime)}로만 바꾼다. */
@Entity
@Table(name = "course_session")
public class CourseSession {

  /** 회차 정원 상한 (D-61). */
  public static final int MAX_CAPACITY = 500;

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "course_id", nullable = false)
  private Course course;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Nationalized
  @Column(nullable = false, length = 200)
  private String place;

  @Column(nullable = false)
  private int capacity;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private SessionStatus status;

  /** 종료 시각 (D-60). 종료된 회차만 값이 있다. */
  @Column(name = "ended_at")
  private LocalDateTime endedAt;

  protected CourseSession() {}

  private CourseSession(Course course, LocalDate startDate, String place, int capacity) {
    validateCapacity(capacity);
    this.course = course;
    this.startDate = startDate;
    this.place = place;
    this.capacity = capacity;
    this.status = SessionStatus.RECRUITING;
  }

  /** 모집 중 상태의 회차를 만든다 (D-07). */
  public static CourseSession create(
      Course course, LocalDate startDate, String place, int capacity) {
    return new CourseSession(course, startDate, place, capacity);
  }

  /**
   * 시작일, 장소, 정원을 바꾼다 (FR-03). 모집 중이나 신청 마감 상태에서 바꿀 수 있다.
   *
   * <p>정원 변경에 따른 대기자 승급(D-11)과 축소 검사(D-12)는 신청 도메인을 아는 상위 서비스가 처리한다 (D-21, D-28).
   *
   * @throws IllegalStateException 종료된 회차일 때 (D-29)
   * @throws IllegalArgumentException 정원이 1명 미만이거나 500명 초과일 때 (D-61)
   */
  public void update(LocalDate startDate, String place, int capacity) {
    if (status == SessionStatus.ENDED) {
      throw new IllegalStateException("종료된 회차는 수정할 수 없습니다. id=" + id);
    }
    validateCapacity(capacity);
    this.startDate = startDate;
    this.place = place;
    this.capacity = capacity;
  }

  public boolean isEnded() {
    return status == SessionStatus.ENDED;
  }

  private static void validateCapacity(int capacity) {
    if (capacity <= 0 || capacity > MAX_CAPACITY) {
      throw new IllegalArgumentException(
          "정원은 1명 이상 " + MAX_CAPACITY + "명 이하여야 합니다. capacity=" + capacity);
    }
  }

  /**
   * 신청을 마감한다 (D-07: 모집 중 → 신청 마감).
   *
   * @throws IllegalStateException 모집 중이 아닐 때
   */
  public void closeRegistration() {
    if (status != SessionStatus.RECRUITING) {
      throw new IllegalStateException("모집 중인 회차만 마감할 수 있습니다. id=" + id + ", status=" + status);
    }
    this.status = SessionStatus.REGISTRATION_CLOSED;
  }

  /**
   * 회차를 종료한다 (D-07). 모집 중이나 신청 마감 상태에서 종료할 수 있다(D-10: 과정 종료 시 미종료 회차 모두 종료).
   *
   * @param endedAt 종료 시각 (D-60). 호출하는 쪽이 Clock으로 넘긴다
   * @throws IllegalArgumentException 종료 시각이 null일 때
   * @throws IllegalStateException 이미 종료된 회차일 때
   */
  public void end(LocalDateTime endedAt) {
    if (endedAt == null) {
      throw new IllegalArgumentException("종료 시각은 필수입니다.");
    }
    if (status == SessionStatus.ENDED) {
      throw new IllegalStateException("이미 종료된 회차입니다. id=" + id);
    }
    this.status = SessionStatus.ENDED;
    this.endedAt = endedAt;
  }

  /**
   * 수료 처리가 가능한 회차인지 (D-13, D-57, D-60). 종료됐고, 종료일이 시작일 이후(당일 포함)여야 한다. 시작일 전에 종료(폐강)된 회차는 false다.
   */
  public boolean isCompletable() {
    return status == SessionStatus.ENDED
        && endedAt != null
        && !endedAt.toLocalDate().isBefore(startDate);
  }

  public LocalDateTime getEndedAt() {
    return endedAt;
  }

  public Long getId() {
    return id;
  }

  public Course getCourse() {
    return course;
  }

  public LocalDate getStartDate() {
    return startDate;
  }

  public String getPlace() {
    return place;
  }

  public int getCapacity() {
    return capacity;
  }

  public SessionStatus getStatus() {
    return status;
  }
}
