-- Baseline schema for the bike-leasing application.
-- Matches the JPA entities in adapter/outbound/db so Hibernate `ddl-auto: validate` passes.
-- Flyway owns these read-model tables; the process engine runs externally and keeps no tables here.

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
-- worker invocation, kept until its job is completed, so a job delivered again after a lost completion is completed
-- with the stored result instead of running the worker a second time. The library ships no SQL: TaskLogEntrySchemaTest
-- fails when its entity no longer matches this table.
CREATE TABLE task_log_entry_ (
    task_id_             VARCHAR(100)                NOT NULL,
    process_instance_id_ VARCHAR(100)                NOT NULL,
    created_at_          TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    result_              BYTEA,
    CONSTRAINT pk_task_log_entry_ PRIMARY KEY (task_id_)
);

CREATE INDEX idx_task_log_entry_process_instance_id_ ON task_log_entry_ (process_instance_id_);

-- The transactional outbox of the engine commands (namastack-outbox 2.0.0, its schema/postgres/outbox-tables.sql
-- verbatim). NamastackOutboxSchemaTest fails when the library changes it.
CREATE TABLE IF NOT EXISTS outbox_record
(
    id             VARCHAR(255)             NOT NULL,
    status         VARCHAR(20)              NOT NULL,
    record_key     VARCHAR(255)             NOT NULL,
    record_type    VARCHAR(255)             NOT NULL,
    payload        TEXT                     NOT NULL,
    context        TEXT,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at   TIMESTAMP WITH TIME ZONE,
    failure_count  INT                      NOT NULL,
    failure_reason VARCHAR(1000),
    next_retry_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    partition_no   INTEGER                  NOT NULL,
    handler_id     VARCHAR(1000)            NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS outbox_instance
(
    instance_id    VARCHAR(255) PRIMARY KEY,
    hostname       VARCHAR(255)             NOT NULL,
    port           INTEGER                  NOT NULL,
    status         VARCHAR(50)              NOT NULL,
    started_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    last_heartbeat TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at     TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS outbox_partition
(
    partition_number INTEGER PRIMARY KEY,
    instance_id      VARCHAR(255),
    version          BIGINT                   NOT NULL DEFAULT 0,
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_outbox_record_status_created_id
    ON outbox_record (status, created_at, id) INCLUDE (partition_no, next_retry_at, record_key);

CREATE INDEX IF NOT EXISTS idx_outbox_record_key_completed_created_id
    ON outbox_record (record_key, completed_at, created_at, id);

CREATE INDEX IF NOT EXISTS idx_outbox_record_status_retry_partition
    ON outbox_record (status, next_retry_at) INCLUDE (partition_no);

CREATE INDEX IF NOT EXISTS idx_outbox_record_status_partition
    ON outbox_record (status, partition_no);

CREATE INDEX IF NOT EXISTS idx_outbox_instance_status_heartbeat
    ON outbox_instance (status, last_heartbeat);

CREATE INDEX IF NOT EXISTS idx_outbox_instance_last_heartbeat
    ON outbox_instance (last_heartbeat);

CREATE INDEX IF NOT EXISTS idx_outbox_instance_status
    ON outbox_instance (status);

CREATE INDEX IF NOT EXISTS idx_outbox_partition_instance_id
    ON outbox_partition (instance_id);
