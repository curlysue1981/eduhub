-- FR-07 내 신청 내역: 사원별 최근 신청순 조회 (D-54)
CREATE INDEX ix_enrollment_employee_applied
    ON enrollment (employee_id, applied_at DESC, id DESC)
    INCLUDE (session_id, status);
