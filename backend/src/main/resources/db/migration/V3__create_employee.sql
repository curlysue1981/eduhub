-- NFR-03, D-45, D-49: 사원(로그인 계정). enrollment.employee_id에는 FK를 걸지 않는다(D-32, D-49).
CREATE TABLE employee (
    id            BIGINT IDENTITY(1,1) NOT NULL,
    employee_no   VARCHAR(20)   NOT NULL,      -- 사번 (로그인 ID)
    name          NVARCHAR(50)  NOT NULL,
    password_hash VARCHAR(100)  NOT NULL,      -- BCrypt
    role          VARCHAR(20)   NOT NULL,      -- EMPLOYEE / ADMIN
    created_at    DATETIME2(6)  NOT NULL,
    CONSTRAINT pk_employee PRIMARY KEY (id),
    CONSTRAINT ck_employee_role CHECK (role IN ('EMPLOYEE','ADMIN'))
);

CREATE UNIQUE INDEX ux_employee_employee_no ON employee (employee_no);
