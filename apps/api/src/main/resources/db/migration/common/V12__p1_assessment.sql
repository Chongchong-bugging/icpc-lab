-- V12（P1-2 / FR-13 / FR-14 / FR-16 / FR-17）：能力测评、考核规则与运行、新生评价/选拔/师徒。
-- 口径：维度 = 顶层算法分类（algorithm_category.stage = 1）；缺数据 score/level 同时为空，表示「未评估」（FR-13）。
-- 阈值只提示/只出建议，不自动处罚、不自动选拔（docs/00 红线 3）。

-- 1) 能力测评（FR-13）：一个考核周期一份报告，确认后分数不可再改（改则新建一次测评）。
create table ability_assessment (
    id            uuid                     not null primary key,
    person_id     uuid                     not null,
    term_id       uuid                     not null,
    period_start  date                     not null,
    period_end    date                     not null,
    method        varchar(16)              not null default 'AUTO',
    status        varchar(16)              not null default 'DRAFT',
    assessed_count integer                 not null default 0,
    overall       numeric(5, 2),
    confirmed_by  uuid,
    confirmed_at  timestamp with time zone,
    note          varchar(500),
    created_by    uuid,
    updated_by    uuid,
    created_at    timestamp with time zone not null default current_timestamp,
    updated_at    timestamp with time zone not null default current_timestamp,
    constraint uq_ability_assessment unique (person_id, term_id, period_start),
    constraint ck_ability_assessment_method check (method in ('AUTO', 'MANUAL', 'MIXED')),
    constraint ck_ability_assessment_status check (status in ('DRAFT', 'CONFIRMED')),
    constraint ck_ability_assessment_period check (period_end >= period_start),
    constraint fk_ability_assessment_person foreign key (person_id) references person (id) on delete restrict,
    constraint fk_ability_assessment_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_ability_assessment_confirmer foreign key (confirmed_by) references person (id) on delete restrict
);

create index idx_ability_assessment_person on ability_assessment (person_id, period_start desc);

create table ability_score (
    id             uuid                     not null primary key,
    assessment_id  uuid                     not null,
    dimension_id   uuid                     not null,
    score          numeric(5, 2),
    level          varchar(16),
    problems_done  integer                  not null default 0,
    contest_best   integer,
    manual_score   numeric(5, 2),
    evidence       varchar(1000),
    constraint uq_ability_score unique (assessment_id, dimension_id),
    constraint ck_ability_score_level check (level is null or level in ('WEAK', 'NORMAL', 'STRONG')),
    constraint ck_ability_score_pair check ((score is null and level is null) or (score is not null and level is not null)),
    constraint ck_ability_score_manual check (manual_score is null or (manual_score >= 0 and manual_score <= 100)),
    constraint fk_ability_score_assessment foreign key (assessment_id) references ability_assessment (id) on delete restrict,
    constraint fk_ability_score_dimension foreign key (dimension_id) references algorithm_category (id) on delete restrict
);

create index idx_ability_score_assessment on ability_score (assessment_id);

-- 2) 考核规则（FR-14）：版本只追加，发布后不可改。
create table assessment_rule (
    id           uuid                     not null primary key,
    term_id      uuid                     not null,
    name         varchar(100)             not null,
    version_no   integer                  not null default 1,
    rule_json    text                     not null,
    status       varchar(16)              not null default 'DRAFT',
    published_by uuid,
    published_at timestamp with time zone,
    created_by   uuid,
    updated_by   uuid,
    created_at   timestamp with time zone not null default current_timestamp,
    updated_at   timestamp with time zone not null default current_timestamp,
    constraint uq_assessment_rule unique (term_id, name, version_no),
    constraint ck_assessment_rule_status check (status in ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    constraint fk_assessment_rule_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_assessment_rule_publisher foreign key (published_by) references person (id) on delete restrict
);

create index idx_assessment_rule_term on assessment_rule (term_id, name, version_no desc);

-- 3) 考核运行与结果（FR-14）：生成时只算原始指标与建议，确认后只读。
create table assessment_run (
    id            uuid                     not null primary key,
    rule_id       uuid                     not null,
    semester_id   uuid                     not null,
    period_type   varchar(16)              not null,
    period_start  date                     not null,
    period_end    date                     not null,
    status        varchar(16)              not null default 'DRAFT',
    result_count  integer                  not null default 0,
    generated_by  uuid,
    generated_at  timestamp with time zone not null default current_timestamp,
    confirmed_by  uuid,
    confirmed_at  timestamp with time zone,
    note          varchar(500),
    constraint uq_assessment_run unique (rule_id, semester_id, period_type, period_start),
    constraint ck_assessment_run_type check (period_type in ('MONTHLY', 'SEMESTER')),
    constraint ck_assessment_run_status check (status in ('DRAFT', 'CONFIRMED')),
    constraint ck_assessment_run_period check (period_end >= period_start),
    constraint fk_assessment_run_rule foreign key (rule_id) references assessment_rule (id) on delete restrict,
    constraint fk_assessment_run_semester foreign key (semester_id) references semester (id) on delete restrict,
    constraint fk_assessment_run_confirmer foreign key (confirmed_by) references person (id) on delete restrict
);

create index idx_assessment_run_semester on assessment_run (semester_id, period_start desc);

create table assessment_result (
    id                uuid                     not null primary key,
    run_id            uuid                     not null,
    person_id         uuid                     not null,
    tasks_done        integer                  not null default 0,
    tasks_total       integer                  not null default 0,
    attendance_rate   numeric(5, 2),
    contest_points    numeric(5, 2)            not null default 0,
    score             numeric(5, 2),
    level             varchar(16),
    suggestion        varchar(500),
    raw_json          text,
    constraint uq_assessment_result unique (run_id, person_id),
    constraint ck_assessment_result_level check (level is null or level in ('EXCELLENT', 'GOOD', 'QUALIFIED', 'OBSERVING', 'FAILED')),
    constraint fk_assessment_result_run foreign key (run_id) references assessment_run (id) on delete restrict,
    constraint fk_assessment_result_person foreign key (person_id) references person (id) on delete restrict
);

create index idx_assessment_result_run on assessment_result (run_id, score desc);

-- 4) 新生综合评价与内部选拔（FR-16 / FR-17）。
create table newbie_evaluation (
    id                    uuid                     not null primary key,
    person_id             uuid                     not null,
    term_id               uuid                     not null,
    potential_level       varchar(16)              not null,
    comment               varchar(500),
    evaluator_person_id   uuid                     not null,
    evaluator_department  varchar(64),
    created_at            timestamp with time zone not null default current_timestamp,
    constraint uq_newbie_evaluation unique (person_id, term_id, evaluator_person_id),
    constraint ck_newbie_evaluation_level check (potential_level in ('HIGH', 'NORMAL', 'LOW')),
    constraint fk_newbie_evaluation_person foreign key (person_id) references person (id) on delete restrict,
    constraint fk_newbie_evaluation_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_newbie_evaluation_evaluator foreign key (evaluator_person_id) references person (id) on delete restrict
);

create index idx_newbie_evaluation_person on newbie_evaluation (person_id, term_id);

create table newbie_selection (
    id          uuid                     not null primary key,
    term_id     uuid                     not null,
    name        varchar(100)             not null,
    held_on     date,
    note        varchar(500),
    created_by  uuid,
    created_at  timestamp with time zone not null default current_timestamp,
    constraint uq_newbie_selection unique (term_id, name),
    constraint fk_newbie_selection_term foreign key (term_id) references term (id) on delete restrict
);

create table newbie_selection_entry (
    id           uuid                     not null primary key,
    selection_id uuid                     not null,
    person_id    uuid                     not null,
    rank_no      integer,
    score        numeric(5, 2),
    selected     boolean                  not null default false,
    note         varchar(500),
    constraint uq_newbie_selection_entry unique (selection_id, person_id),
    constraint ck_newbie_selection_entry_rank check (rank_no is null or rank_no >= 1),
    constraint fk_newbie_selection_entry_selection foreign key (selection_id) references newbie_selection (id) on delete restrict,
    constraint fk_newbie_selection_entry_person foreign key (person_id) references person (id) on delete restrict
);

create index idx_newbie_selection_entry_person on newbie_selection_entry (person_id, selection_id);

-- 5) 拔高/普及分组与双向师徒（FR-16 / BR-08 / BR-09 / AT-05）。
create table mentor_group (
    id                uuid                     not null primary key,
    term_id           uuid                     not null,
    kind              varchar(16)              not null,
    name              varchar(100)             not null,
    mentor_person_id  uuid                     not null,
    capacity          integer                  not null,
    status            varchar(16)              not null default 'DRAFT',
    note              varchar(500),
    created_by        uuid,
    updated_by        uuid,
    created_at        timestamp with time zone not null default current_timestamp,
    updated_at        timestamp with time zone not null default current_timestamp,
    constraint uq_mentor_group unique (term_id, name),
    constraint ck_mentor_group_kind check (kind in ('BIAOGAO', 'PUJI')),
    constraint ck_mentor_group_status check (status in ('DRAFT', 'CONFIRMED', 'ARCHIVED')),
    constraint ck_mentor_group_capacity check (capacity > 0),
    constraint fk_mentor_group_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_mentor_group_mentor foreign key (mentor_person_id) references person (id) on delete restrict
);

create index idx_mentor_group_term on mentor_group (term_id, kind);

create table mentor_assignment (
    id               uuid                     not null primary key,
    group_id         uuid                     not null,
    mentee_person_id uuid                     not null,
    status           varchar(16)              not null default 'PENDING',
    requested_by     uuid,
    requested_at     timestamp with time zone not null default current_timestamp,
    responded_at     timestamp with time zone,
    decided_by       uuid,
    decided_at       timestamp with time zone,
    note             varchar(500),
    constraint uq_mentor_assignment unique (group_id, mentee_person_id),
    constraint ck_mentor_assignment_status check (status in ('PENDING', 'ACCEPTED', 'DECLINED', 'CONFIRMED', 'CANCELLED')),
    constraint fk_mentor_assignment_group foreign key (group_id) references mentor_group (id) on delete restrict,
    constraint fk_mentor_assignment_mentee foreign key (mentee_person_id) references person (id) on delete restrict
);

create index idx_mentor_assignment_mentee on mentor_assignment (mentee_person_id, status);
create index idx_mentor_assignment_group on mentor_assignment (group_id, status);

-- 指导记录只追加（历史不可改写）。
create table mentor_log (
    id            uuid                     not null primary key,
    assignment_id uuid                     not null,
    occurred_on   date                     not null,
    kind          varchar(16)              not null,
    content       text                     not null,
    created_by    uuid,
    created_at    timestamp with time zone not null default current_timestamp,
    constraint ck_mentor_log_kind check (kind in ('TASK', 'MENTORING', 'REVIEW', 'OTHER')),
    constraint fk_mentor_log_assignment foreign key (assignment_id) references mentor_assignment (id) on delete restrict,
    constraint fk_mentor_log_author foreign key (created_by) references person (id) on delete restrict
);

create index idx_mentor_log_assignment on mentor_log (assignment_id, occurred_on desc);

-- 6) 非竞赛发展记录（FR-17）：开发部/办公室评价。
create table development_record (
    id           uuid                     not null primary key,
    person_id    uuid                     not null,
    term_id      uuid                     not null,
    department   varchar(64),
    category     varchar(32)              not null,
    content      varchar(500)             not null,
    record_date  date                     not null,
    created_by   uuid,
    created_at   timestamp with time zone not null default current_timestamp,
    constraint ck_development_record_category check (category in ('PROJECT', 'SERVICE', 'CONTRIBUTION', 'OTHER')),
    constraint fk_development_record_person foreign key (person_id) references person (id) on delete restrict,
    constraint fk_development_record_term foreign key (term_id) references term (id) on delete restrict
);

create index idx_development_record_person on development_record (person_id, record_date desc);