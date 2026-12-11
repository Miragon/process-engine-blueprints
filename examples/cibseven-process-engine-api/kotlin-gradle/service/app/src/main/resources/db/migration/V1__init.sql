-- Baseline schema for the bike-leasing application.
-- Matches the JPA entities in adapter/outbound/db so Hibernate `ddl-auto: validate` passes.
-- Flyway owns these tables; the CIB seven engine manages its own ACT_* tables separately.

CREATE TABLE bike_portfolio (
    bike_id VARCHAR(255) NOT NULL,
    model   VARCHAR(255) NOT NULL,
    CONSTRAINT pk_bike_portfolio PRIMARY KEY (bike_id)
);

CREATE TABLE leasing_application (
    application_id     UUID         NOT NULL,
    customer_name      VARCHAR(255) NOT NULL,
    email              VARCHAR(255) NOT NULL,
    age                INTEGER      NOT NULL,
    monthly_net_income FLOAT8       NOT NULL,
    bike_id            VARCHAR(255) NOT NULL,
    status             VARCHAR(255) NOT NULL,
    order_id           VARCHAR(255),
    contract_id        VARCHAR(255),
    created_at         TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_leasing_application PRIMARY KEY (application_id)
);

-- The idempotency registry of process-engine-worker (JpaIdempotencyRegistry, entity TaskLogEntry): the result of a
-- worker invocation, kept until its external task is completed, so a task delivered again after a lost completion is
-- completed with the stored result instead of running the worker a second time. The library ships no SQL:
-- TaskLogEntrySchemaTest fails when its entity no longer matches this table.
CREATE TABLE task_log_entry_ (
    task_id_             VARCHAR(100)                NOT NULL,
    process_instance_id_ VARCHAR(100)                NOT NULL,
    created_at_          TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    result_              BYTEA,
    CONSTRAINT pk_task_log_entry_ PRIMARY KEY (task_id_)
);

CREATE INDEX idx_task_log_entry_process_instance_id_ ON task_log_entry_ (process_instance_id_);
