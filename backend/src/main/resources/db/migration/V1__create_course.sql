-- 과정과 회차 (FR-01~03). 회차는 course 도메인에 둔다 (D-19).

CREATE TABLE course (
    id          BIGINT IDENTITY(1, 1) NOT NULL,
    title       NVARCHAR(200)         NOT NULL,
    -- 분류는 자유 문자열 (D-23)
    category    NVARCHAR(50)          NOT NULL,
    description NVARCHAR(MAX)         NULL,
    -- OPEN(운영 중) → CLOSED(종료) (D-22)
    status      VARCHAR(20)           NOT NULL,
    CONSTRAINT pk_course PRIMARY KEY (id),
    CONSTRAINT ck_course_status CHECK (status IN ('OPEN', 'CLOSED'))
);

CREATE TABLE course_session (
    id         BIGINT IDENTITY(1, 1) NOT NULL,
    course_id  BIGINT                NOT NULL,
    start_date DATE                  NOT NULL,
    place      NVARCHAR(200)         NOT NULL,
    capacity   INT                   NOT NULL,
    -- RECRUITING(모집 중) → REGISTRATION_CLOSED(신청 마감) → ENDED(종료) (D-07)
    status     VARCHAR(20)           NOT NULL,
    CONSTRAINT pk_course_session PRIMARY KEY (id),
    CONSTRAINT fk_course_session_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT ck_course_session_capacity CHECK (capacity > 0),
    CONSTRAINT ck_course_session_status CHECK (status IN ('RECRUITING', 'REGISTRATION_CLOSED', 'ENDED'))
);

CREATE INDEX ix_course_session_course_id ON course_session (course_id);
