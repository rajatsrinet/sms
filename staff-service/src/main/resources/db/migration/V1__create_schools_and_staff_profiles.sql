-- Phase 1 reference data: the operator inserts schools (sms-ops new-school). Moves to
-- organization-service in phase 2.
CREATE TABLE schools (
    id              UUID         PRIMARY KEY,
    subscription_id UUID         NOT NULL,
    code            VARCHAR(40)  NOT NULL,
    name            VARCHAR(200) NOT NULL,
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_school_subscription_code UNIQUE (subscription_id, code)
);

CREATE TABLE staff_profiles (
    id              UUID         PRIMARY KEY,
    subscription_id UUID         NOT NULL,
    school_id       UUID         NOT NULL,
    user_id         UUID,
    email           VARCHAR(200) NOT NULL,
    first_name      VARCHAR(100) NOT NULL,
    last_name       VARCHAR(100) NOT NULL,
    role            VARCHAR(20)  NOT NULL,
    designation     VARCHAR(100),
    joining_date    DATE,
    status          VARCHAR(20)  NOT NULL,
    created_by      UUID,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_staff_subscription_email UNIQUE (subscription_id, email),
    CONSTRAINT uq_staff_subscription_user  UNIQUE (subscription_id, user_id)
);

CREATE INDEX ix_staff_school ON staff_profiles (subscription_id, school_id);
