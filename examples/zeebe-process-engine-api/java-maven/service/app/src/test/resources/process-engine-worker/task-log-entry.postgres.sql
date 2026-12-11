
    create table task_log_entry_ (
        task_id_ varchar(100) not null,
        created_at_ timestamp(6) with time zone not null,
        process_instance_id_ varchar(100) not null,
        result_ bytea,
        primary key (task_id_)
    );
