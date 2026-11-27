-- FR-08 추가 변경 (D-60, D-61): 회차 종료 시각과 정원 상한

ALTER TABLE course_session ADD ended_at DATETIME2 NULL;

-- 같은 배치에서는 방금 추가한 컬럼을 UPDATE가 인식하지 못하므로 EXEC로 실행한다. 새 컬럼을 쓰는 CHECK도 같다.
-- 이미 종료된 회차는 마이그레이션 시각으로 채운다 (D-60).
EXEC('UPDATE course_session SET ended_at = SYSDATETIME() WHERE status = ''ENDED''');

EXEC('ALTER TABLE course_session ADD CONSTRAINT ck_course_session_ended_at
    CHECK ((status = ''ENDED'' AND ended_at IS NOT NULL) OR (status <> ''ENDED'' AND ended_at IS NULL))');

ALTER TABLE course_session DROP CONSTRAINT ck_course_session_capacity;

ALTER TABLE course_session ADD CONSTRAINT ck_course_session_capacity
    CHECK (capacity BETWEEN 1 AND 500);
