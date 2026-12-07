CREATE TABLE student_profiles (
    id              UUID         PRIMARY KEY,
    subscription_id UUID         NOT NULL,
    school_id       UUID         NOT NULL,
    user_id         UUID,
    email           VARCHAR(200) NOT NULL,
    first_name      VARCHAR(100) NOT NULL,
    last_name       VARCHAR(100) NOT NULL,
    date_of_birth   DATE         NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    created_by      UUID,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_student_subscription_email UNIQUE (subscription_id, email),
    CONSTRAINT uq_student_subscription_user  UNIQUE (subscription_id, user_id)
);

CREATE INDEX ix_student_school ON student_profiles (subscription_id, school_id);
