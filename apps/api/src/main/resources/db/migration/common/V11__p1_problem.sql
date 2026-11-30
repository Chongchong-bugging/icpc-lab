-- V11（P1-1 / FR-42 / FR-44）：题目审核状态与版本、个人检索视图。
-- 历史数据默认 APPROVED，保证既有题单与统计不受影响；新题由应用侧置为 DRAFT。
alter table problem add column review_status varchar(16) not null default 'APPROVED';
alter table problem add column reviewed_by uuid;
alter table problem add column reviewed_at timestamp with time zone;
alter table problem add column review_comment varchar(500);
alter table problem add column version_no integer not null default 1;
alter table problem add column solution_url varchar(500);

alter table problem add constraint ck_problem_review_status
    check (review_status in ('DRAFT', 'PENDING_REVIEW', 'APPROVED', 'RETURNED'));
alter table problem add constraint fk_problem_reviewer
    foreign key (reviewed_by) references person (id) on delete restrict;

create index idx_problem_review on problem (review_status, active);

-- 题目版本：每次内容修订保留前后快照与原因（DOM-14 同口径，历史不可改写）。
create table problem_version (
    id           uuid                     not null primary key,
    problem_id   uuid                     not null,
    version_no   integer                  not null,
    snapshot     text                     not null,
    reason       varchar(500),
    created_by   uuid,
    created_at   timestamp with time zone not null default current_timestamp,
    constraint uq_problem_version unique (problem_id, version_no),
    constraint fk_problem_version_problem foreign key (problem_id) references problem (id) on delete restrict,
    constraint fk_problem_version_author foreign key (created_by) references person (id) on delete restrict
);

create index idx_problem_version on problem_version (problem_id, version_no desc);

-- 个人检索视图（FR-44：常用筛选条件可保存）。
create table problem_view (
    id           uuid                     not null primary key,
    person_id    uuid                     not null,
    name         varchar(64)              not null,
    filters_json text                     not null,
    created_at   timestamp with time zone not null default current_timestamp,
    constraint uq_problem_view unique (person_id, name),
    constraint fk_problem_view_person foreign key (person_id) references person (id) on delete restrict
);

create index idx_problem_view_person on problem_view (person_id, created_at desc);

-- 题目批量导入（FR-41）：开放 PROBLEM 导入类型。
alter table import_batch drop constraint ck_import_kind;
alter table import_batch add constraint ck_import_kind
    check (kind in ('MEMBER', 'ATTENDANCE', 'RESULT', 'PROBLEM'));