-- B6 / WP-P0-17：新生培养（FR-15；BR-05/06/07）
-- 计划、课程、签到、反馈、总结；约束名统一 ck_newbie_/uq_newbie_/fk_newbie_（schema 级唯一）

create table newbie_plan (
    id uuid not null primary key,
    term_id uuid not null references term (id) on delete restrict,
    name varchar(120) not null,
    start_date date not null,
    status varchar(16) not null default 'DRAFT',
    submitted_at timestamp with time zone,
    approved_by uuid references person (id) on delete restrict,
    approved_at timestamp with time zone,
    filed_at timestamp with time zone,
    note varchar(500),
    created_by uuid not null references person (id) on delete restrict,
    updated_by uuid references person (id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint ck_newbie_plan_status check (status in ('DRAFT', 'SUBMITTED', 'APPROVED', 'ARCHIVED')),
    constraint uq_newbie_plan_term_name unique (term_id, name)
);

create index idx_newbie_plan_term on newbie_plan (term_id, start_date);
create index idx_newbie_plan_status on newbie_plan (status);

create table newbie_session (
    id uuid not null primary key,
    plan_id uuid not null references newbie_plan (id) on delete restrict,
    session_no integer not null,
    title varchar(200) not null,
    lecturer_person_id uuid references person (id) on delete restrict,
    starts_at timestamp with time zone not null,
    ends_at timestamp with time zone not null,
    duration_minutes integer not null,
    material_file_id uuid references file_object (id) on delete restrict,
    live_url varchar(500),
    recording_url varchar(500),
    note varchar(500),
    created_by uuid not null references person (id) on delete restrict,
    updated_by uuid references person (id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint ck_newbie_session_no check (session_no > 0),
    constraint ck_newbie_session_duration check (duration_minutes > 0),
    constraint ck_newbie_session_range check (ends_at > starts_at),
    constraint uq_newbie_session_plan_no unique (plan_id, session_no)
);

create index idx_newbie_session_plan on newbie_session (plan_id, session_no);

create table newbie_attendance (
    id uuid not null primary key,
    session_id uuid not null references newbie_session (id) on delete restrict,
    person_id uuid not null references person (id) on delete restrict,
    status varchar(16) not null,
    source varchar(16) not null,
    checked_by uuid references person (id) on delete restrict,
    checked_at timestamp with time zone not null default current_timestamp,
    constraint ck_newbie_attendance_status check (status in ('PRESENT', 'LATE', 'LEAVE', 'ABSENT')),
    constraint ck_newbie_attendance_source check (source in ('SELF', 'MANUAL')),
    constraint uq_newbie_attendance_session_person unique (session_id, person_id)
);

create index idx_newbie_attendance_session on newbie_attendance (session_id, status);

create table newbie_feedback (
    id uuid not null primary key,
    session_id uuid not null references newbie_session (id) on delete restrict,
    person_id uuid not null references person (id) on delete restrict,
    content varchar(2000) not null,
    submitted_at timestamp with time zone not null default current_timestamp,
    constraint ck_newbie_feedback_content check (length(trim(content)) > 0),
    constraint uq_newbie_feedback_session_person unique (session_id, person_id)
);

create index idx_newbie_feedback_session on newbie_feedback (session_id);

create table newbie_summary (
    id uuid not null primary key,
    session_id uuid not null references newbie_session (id) on delete restrict,
    content varchar(4000) not null,
    submitted_by uuid not null references person (id) on delete restrict,
    submitted_at timestamp with time zone not null default current_timestamp,
    constraint ck_newbie_summary_content check (length(trim(content)) > 0),
    constraint uq_newbie_summary_session unique (session_id)
);