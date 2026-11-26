package com.example.eduhub.enrollment;

import com.example.eduhub.course.SessionStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 내 신청 내역 저장소 프로젝션 (FR-07). 신청·회차·과정을 SQL 한 번으로 읽은 한 행이다(NFR-02).
 *
 * @param waitingAhead 같은 회차에서 나보다 앞선 대기 신청 수(D-34). 대기가 아니면 null
 */
public record MyEnrollmentRow(
    Long enrollmentId,
    Long sessionId,
    Long courseId,
    String courseTitle,
    LocalDate startDate,
    String place,
    SessionStatus sessionStatus,
    EnrollmentStatus status,
    LocalDateTime appliedAt,
    Long waitingAhead) {}
