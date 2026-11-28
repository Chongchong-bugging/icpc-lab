-- B3 队伍 / 任务 / 考勤域增量（FR-10/11/12/18/19 / BR-03/06/13 / AT-03/06）。
-- H2 PostgreSQL 模式与 PostgreSQL 16 共同语法：timestamp with time zone、无部分索引、无 jsonb 绑定。
-- 只做加列/加表；不改写既有数据（DATA-03/07）。回滚：开发期重建 H2；生产需反向迁移（drop 新表/新列）。
-- 本文件在 B3 分支内按 WP 顺序增量编写，合并前定稿（未发布迁移，DATA-07 允许）。

-- 1) 队伍（FR-19 / BR-13 / DOM-15）。赛季内队名唯一；正式确认人数由 rule_config.team.xcpc.size 阻断。
create table team (
    id                uuid                     not null primary key,
    code              varchar(64)              not null,
    name              varchar(128)             not null,
    season_term_id    uuid                     not null,
    status            varchar(16)              not null default 'DRAFT',
    captain_person_id uuid                     not null,
    published_at      timestamp with time zone,
    published_by      uuid,
    active            boolean                  not null default true,
    created_by        uuid,
    updated_by        uuid,
    created_at        timestamp with time zone not null default current_timestamp,
    updated_at        timestamp with time zone not null default current_timestamp,
    constraint uq_team_code unique (code),
    constraint uq_team_season_name unique (season_term_id, name),
    constraint ck_team_status check (status in ('DRAFT', 'PENDING', 'CONFIRMED', 'REJECTED', 'ARCHIVED')),
    constraint fk_team_term foreign key (season_term_id) references term (id) on delete restrict,
    constraint fk_team_captain foreign key (captain_person_id) references person (id) on delete restrict,
    constraint fk_team_published_by foreign key (published_by) references person (id) on delete restrict,
    constraint fk_team_created_by foreign key (created_by) references person (id) on delete restrict,
    constraint fk_team_updated_by foreign key (updated_by) references person (id) on delete restrict
);

create index idx_team_term_status on team (season_term_id, status);
create index idx_team_captain on team (captain_person_id);

-- 2) 队伍成员区间（DATA-01 / DOM-15）。调队 = 结束旧行（left_at + 清 active_key）+ 插新行，绝不覆盖历史。
-- active_key = "team_id|person_id" 仅在队时非空：可空唯一列 + CHECK 模拟部分唯一索引（H2 无部分索引）。
create table team_member (
    id          uuid                     not null primary key,
    team_id     uuid                     not null,
    person_id   uuid                     not null,
    role        varchar(16)              not null default 'MEMBER',
    joined_at   timestamp with time zone not null default current_timestamp,
    left_at     timestamp with time zone,
    active_key  varchar(160),
    created_by  uuid,
    created_at  timestamp with time zone not null default current_timestamp,
    updated_at  timestamp with time zone not null default current_timestamp,
    constraint uq_team_member_active unique (active_key),
    constraint ck_team_member_role check (role in ('CAPTAIN', 'MEMBER')),
    constraint ck_team_member_active_key check ((left_at is null) = (active_key is not null)),
    constraint ck_team_member_dates check (left_at is null or left_at >= joined_at),
    constraint fk_tm_team foreign key (team_id) references team (id) on delete restrict,
    constraint fk_tm_person foreign key (person_id) references person (id) on delete restrict,
    constraint fk_tm_created_by foreign key (created_by) references person (id) on delete restrict
);

create index idx_team_member_team on team_member (team_id, left_at);
create index idx_team_member_person on team_member (person_id, left_at);

-- 3) 任务（FR-10 / FR-11 / DOM-16 / DOM-33）。kind 区分周任务/个人/队伍/新生/寒假；target_type 决定下发对象。
create table task (
    id          uuid                     not null primary key,
    plan_id     uuid,
    kind        varchar(16)              not null default 'WEEKLY',
    title       varchar(200)             not null,
    description varchar(2000),
    target_type varchar(16)              not null,
    due_at      timestamp with time zone,
    required    boolean                  not null default true,
    active      boolean                  not null default true,
    created_by  uuid,
    updated_by  uuid,
    created_at  timestamp with time zone not null default current_timestamp,
    updated_at  timestamp with time zone not null default current_timestamp,
    constraint ck_task_kind check (kind in ('WEEKLY', 'PERSONAL', 'TEAM', 'NEWBIE', 'WINTER')),
    constraint ck_task_target check (target_type in ('PERSON', 'TEAM', 'GROUP')),
    constraint fk_task_plan foreign key (plan_id) references training_plan (id) on delete restrict,
    constraint fk_task_created_by foreign key (created_by) references person (id) on delete restrict,
    constraint fk_task_updated_by foreign key (updated_by) references person (id) on delete restrict
);

create index idx_task_plan_kind on task (plan_id, kind, active);

-- 4) 任务-题目（多算法周任务与三级下钻的数据基础，AT-03）。
create table task_problem (
    id         uuid                     not null primary key,
    task_id    uuid                     not null,
    problem_id uuid                     not null,
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_task_problem unique (task_id, problem_id),
    constraint fk_tp_task foreign key (task_id) references task (id) on delete restrict,
    constraint fk_tp_problem foreign key (problem_id) references problem (id) on delete restrict
);

create index idx_task_problem_problem on task_problem (problem_id);

-- 5) 任务下发（FR-11：个人/团队差异化；同对象同任务唯一）。
create table task_assignment (
    id            uuid                     not null primary key,
    task_id       uuid                     not null,
    assignee_type varchar(16)              not null,
    assignee_id   uuid                     not null,
    status        varchar(16)              not null default 'ASSIGNED',
    submitted_at  timestamp with time zone,
    verified_at   timestamp with time zone,
    verified_by   uuid,
    note          varchar(1000),
    created_by    uuid,
    created_at    timestamp with time zone not null default current_timestamp,
    updated_at    timestamp with time zone not null default current_timestamp,
    constraint uq_task_assignee unique (task_id, assignee_type, assignee_id),
    constraint ck_task_assignment_assignee check (assignee_type in ('PERSON', 'TEAM')),
    constraint ck_task_assignment_status check (status in ('ASSIGNED', 'SUBMITTED', 'VERIFIED', 'WAIVED', 'CANCELLED')),
    constraint fk_ta_task foreign key (task_id) references task (id) on delete restrict,
    constraint fk_ta_verified_by foreign key (verified_by) references person (id) on delete restrict,
    constraint fk_ta_created_by foreign key (created_by) references person (id) on delete restrict
);

create index idx_task_assignment_assignee on task_assignment (assignee_type, assignee_id, status);

-- 6) 完成记录（DOM-16 原始/认定分离；DOM-30 按 (assignment, problem) 唯一去重）。
-- raw_status 为原始提交事实；verified_status 为认定结论（null=待核实）；counted 仅在认定通过后置 true。
create table task_completion (
    id              uuid                     not null primary key,
    assignment_id   uuid                     not null,
    problem_id      uuid                     not null,
    source          varchar(16)              not null default 'SELF',
    raw_status      varchar(16)              not null default 'SUBMITTED',
    verified_status varchar(16),
    counted         boolean                  not null default false,
    submitted_at    timestamp with time zone,
    verified_at     timestamp with time zone,
    created_at      timestamp with time zone not null default current_timestamp,
    updated_at      timestamp with time zone not null default current_timestamp,
    constraint uq_task_completion unique (assignment_id, problem_id),
    constraint ck_task_completion_source check (source in ('SELF', 'IMPORT')),
    constraint ck_task_completion_raw check (raw_status in ('SUBMITTED', 'LATE')),
    constraint ck_task_completion_verified check (verified_status is null or verified_status in ('VERIFIED', 'REJECTED')),
    constraint ck_task_completion_counted check (counted = false or verified_status = 'VERIFIED'),
    constraint fk_tc_assignment foreign key (assignment_id) references task_assignment (id) on delete restrict,
    constraint fk_tc_problem foreign key (problem_id) references problem (id) on delete restrict
);

create index idx_task_completion_problem on task_completion (problem_id, counted);

-- 7) 训练场次（FR-12 / DOM-35）。planned_minutes 为计划时长，与签到时段/自报时长分列。
create table attendance_session (
    id              uuid                     not null primary key,
    plan_id         uuid,
    semester_id     uuid,
    title           varchar(200)             not null,
    start_at        timestamp with time zone not null,
    end_at          timestamp with time zone not null,
    planned_minutes integer                  not null,
    location        varchar(200),
    status          varchar(16)              not null default 'SCHEDULED',
    created_by      uuid,
    updated_by      uuid,
    created_at      timestamp with time zone not null default current_timestamp,
    updated_at      timestamp with time zone not null default current_timestamp,
    constraint ck_attendance_session_status check (status in ('SCHEDULED', 'CLOSED')),
    constraint ck_attendance_session_minutes check (planned_minutes > 0),
    constraint ck_attendance_session_times check (end_at > start_at),
    constraint fk_as_plan foreign key (plan_id) references training_plan (id) on delete restrict,
    constraint fk_as_semester foreign key (semester_id) references semester (id) on delete restrict,
    constraint fk_as_created_by foreign key (created_by) references person (id) on delete restrict,
    constraint fk_as_updated_by foreign key (updated_by) references person (id) on delete restrict
);

create index idx_attendance_session_semester on attendance_session (semester_id, status);

-- 8) 考勤记录（FR-12）。同人同场次唯一；签到幂等由唯一约束兜底。
create table attendance_record (
    id                    uuid                     not null primary key,
    session_id            uuid                     not null,
    person_id             uuid                     not null,
    state                 varchar(16)              not null,
    checked_in_at         timestamp with time zone,
    checked_minutes       integer,
    self_reported_minutes integer,
    source                varchar(16)              not null default 'SELF',
    note                  varchar(500),
    created_by            uuid,
    created_at            timestamp with time zone not null default current_timestamp,
    updated_at            timestamp with time zone not null default current_timestamp,
    constraint uq_attendance_record unique (session_id, person_id),
    constraint ck_attendance_record_state check (state in ('PRESENT', 'LATE', 'LEAVE', 'ABSENT')),
    constraint ck_attendance_record_source check (source in ('SELF', 'MANUAL', 'IMPORT')),
    constraint ck_attendance_record_minutes check (
        (checked_minutes is null or checked_minutes >= 0)
        and (self_reported_minutes is null or self_reported_minutes >= 0)),
    constraint fk_ar_session foreign key (session_id) references attendance_session (id) on delete restrict,
    constraint fk_ar_person foreign key (person_id) references person (id) on delete restrict,
    constraint fk_ar_created_by foreign key (created_by) references person (id) on delete restrict
);

create index idx_attendance_record_person on attendance_record (person_id, state);

-- 9) 考勤修订（DOM-14 / DOM-27）。只追加：先写修订（原因 + 前后值）再改记录；无更新/删除入口。
create table attendance_amendment (
    id                      uuid                     not null primary key,
    record_id               uuid                     not null,
    before_state            varchar(16)              not null,
    after_state             varchar(16)              not null,
    before_checked_minutes  integer,
    after_checked_minutes   integer,
    reason                  varchar(500)             not null,
    amended_by              uuid                     not null,
    amended_at              timestamp with time zone not null default current_timestamp,
    created_at              timestamp with time zone not null default current_timestamp,
    constraint ck_attendance_amendment_reason check (length(reason) > 0),
    constraint fk_aa_record foreign key (record_id) references attendance_record (id) on delete restrict,
    constraint fk_aa_person foreign key (amended_by) references person (id) on delete restrict
);

create index idx_attendance_amendment_record on attendance_amendment (record_id, amended_at);

-- 10) 寒假周任务（WP-P0-18 / FR-18 / BR-06）。复用 task.kind=WINTER + week_no；
-- 周数读 rule_config.winter.weeks（默认 4）。(plan_id, week_no) 唯一保证周序号不重复（null 周序号不受限）。
alter table task add column week_no integer;
alter table task add constraint ck_task_week_no check (week_no is null or week_no >= 1);
alter table task add constraint uq_task_plan_week unique (plan_id, week_no);