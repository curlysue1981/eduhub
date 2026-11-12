CREATE TABLE enrollment (
    id          BIGINT IDENTITY(1,1) NOT NULL,
    session_id  BIGINT       NOT NULL,
    employee_id BIGINT       NOT NULL,          -- D-32: 사용자 테이블 전이라 FK 없음
    -- CONFIRMED / WAITING / CANCELLED / COMPLETED (FR-04~08 상태를 미리 둔다)
    status      VARCHAR(20)  NOT NULL,
    applied_at  DATETIME2(6) NOT NULL,          -- 대기 순번 계산 기준 (D-04)
    CONSTRAINT pk_enrollment PRIMARY KEY (id),
    CONSTRAINT fk_enrollment_course_session FOREIGN KEY (session_id) REFERENCES course_session (id),
    CONSTRAINT ck_enrollment_status CHECK (status IN ('CONFIRMED','WAITING','CANCELLED','COMPLETED'))
);
-- 중복 신청 금지. 취소·수료 후 재신청은 허용 (D-03)
CREATE UNIQUE INDEX ux_enrollment_session_employee_active
    ON enrollment (session_id, employee_id) WHERE status IN ('CONFIRMED','WAITING');
-- 확정 수 집계, 대기 순번 계산용
CREATE INDEX ix_enrollment_session_status ON enrollment (session_id, status, applied_at, id);
