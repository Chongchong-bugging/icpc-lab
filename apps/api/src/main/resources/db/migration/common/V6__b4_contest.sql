-- B4 竞赛域核心（FR-23 / FR-24 / FR-26 / AT-08 / DOM-14 / DOM-15 / DOM-28 / DOM-34 / DOM-36）。
-- 一次性建共享骨架：赛事类型字典 → 赛事配置 → 报名 → 报名阵容快照 → 成绩 → 成绩修订。
-- H2 PostgreSQL 模式与 PostgreSQL 16 共同语法；JSON 以 text 存（ADR-0003 同 B2/B3）。
-- 只做加表；不改写既有数据（DATA-03/07）。回滚：开发期重建 H2；生产需反向迁移 drop 新表。

-- 1) 赛事类型字典（DATA-04）：入库可配置，只停用不删除（DATA-06）。
create table contest_type (
    id          uuid                     not null primary key,
    code        varchar(32)              not null,
    name        varchar(64)              not null,
    description varchar(500),
    active      boolean                  not null default true,
    created_at  timestamp with time zone not null default current_timestamp,
    updated_at  timestamp with time zone not null default current_timestamp,
    constraint uq_contest_type_code unique (code),
    constraint ck_contest_type_code check (code = upper(code))
);

-- 2) 赛事配置：一个「赛事实例」= 类型 + 赛季 + 批次；报名表字段与资格配置化（不写死前端）。
create table contest (
    id                   uuid                     not null primary key,
    season_term_id       uuid                     not null,
    contest_type_id      uuid                     not null,
    name                 varchar(128)             not null,
    registration_mode    varchar(16)              not null default 'PERSON',
    batch                varchar(64),
    registration_open_at timestamp with time zone,
    registration_close_at timestamp with time zone,
    fields_json          text,
    eligibility_json     text,
    status               varchar(16)              not null default 'DRAFT',
    external_organizer   varchar(128),
    active               boolean                  not null default true,
    created_by           uuid,
    updated_by           uuid,
    created_at           timestamp with time zone not null default current_timestamp,
    updated_at           timestamp with time zone not null default current_timestamp,
    constraint ck_contest_mode check (registration_mode in ('PERSON', 'TEAM')),
    constraint ck_contest_status check (status in ('DRAFT', 'OPEN', 'CLOSED', 'ARCHIVED')),
    constraint ck_contest_window check (
        registration_open_at is null or registration_close_at is null
        or registration_close_at >= registration_open_at
    ),
    constraint fk_contest_term foreign key (season_term_id) references term (id) on delete restrict,
    constraint fk_contest_type foreign key (contest_type_id) references contest_type (id) on delete restrict,
    constraint fk_contest_created_by foreign key (created_by) references person (id) on delete restrict,
    constraint fk_contest_updated_by foreign key (updated_by) references person (id) on delete restrict
);

create index idx_contest_term_status on contest (season_term_id, status);
create index idx_contest_type on contest (contest_type_id);

-- 3) 报名：subject_key 让个人/团队共用唯一约束；状态严格区分「校内通过」与「外部确认」
--    （DOM-28：PENDING_EXTERNAL 不等于报名成功；CONFIRMED 才是有主办方回执）。
create table contest_registration (
    id                    uuid                     not null primary key,
    contest_id            uuid                     not null,
    subject_type          varchar(16)              not null,
    subject_key           varchar(80)              not null,
    person_id             uuid,
    team_id               uuid,
    status                varchar(20)              not null default 'SUBMITTED',
    version_no            integer                  not null default 1,
    form_json             text,
    note                  varchar(500),
    submitted_at          timestamp with time zone not null default current_timestamp,
    reviewed_at           timestamp with time zone,
    reviewed_by           uuid,
    external_confirmed_at timestamp with time zone,
    external_confirmed_by uuid,
    created_by            uuid,
    updated_by            uuid,
    created_at            timestamp with time zone not null default current_timestamp,
    updated_at            timestamp with time zone not null default current_timestamp,
    constraint uq_contest_registration unique (contest_id, subject_key),
    constraint ck_creg_subject_type check (subject_type in ('PERSON', 'TEAM')),
    constraint ck_creg_status check (status in
        ('SUBMITTED', 'PENDING_EXTERNAL', 'CONFIRMED', 'REJECTED', 'WITHDRAWN')),
    constraint ck_creg_subject check (
        (subject_type = 'PERSON' and person_id is not null and team_id is null)
        or (subject_type = 'TEAM' and team_id is not null and person_id is null)
    ),
    constraint ck_creg_version check (version_no >= 1),
    constraint fk_registration_contest foreign key (contest_id) references contest (id) on delete restrict,
    constraint fk_registration_person foreign key (person_id) references person (id) on delete restrict,
    constraint fk_registration_team foreign key (team_id) references team (id) on delete restrict,
    constraint fk_registration_reviewed_by foreign key (reviewed_by) references person (id) on delete restrict,
    constraint fk_registration_confirmed_by foreign key (external_confirmed_by) references person (id) on delete restrict,
    constraint fk_registration_created_by foreign key (created_by) references person (id) on delete restrict,
    constraint fk_registration_updated_by foreign key (updated_by) references person (id) on delete restrict
);

create index idx_registration_contest_status on contest_registration (contest_id, status);
create index idx_registration_person on contest_registration (person_id);
create index idx_registration_team on contest_registration (team_id);

-- 4) 报名阵容快照（DOM-15 / AT-06）：提交瞬间写姓名与年级，之后调队不改写；重提只追加版本。
create table contest_registration_member (
    id              uuid                     not null primary key,
    registration_id uuid                     not null,
    version_no      integer                  not null,
    person_id       uuid                     not null,
    person_name     varchar(64)              not null,
    grade           varchar(32),
    role            varchar(16)              not null default 'MEMBER',
    snapshot_at     timestamp with time zone not null default current_timestamp,
    constraint uq_registration_member unique (registration_id, version_no, person_id),
    constraint ck_creg_member_role check (role in ('CAPTAIN', 'MEMBER')),
    constraint fk_rm_registration foreign key (registration_id) references contest_registration (id) on delete restrict,
    constraint fk_rm_person foreign key (person_id) references person (id) on delete restrict
);

create index idx_registration_member_reg on contest_registration_member (registration_id, version_no);

-- 5) 成绩（FR-23 / FR-26 / DOM-34 / DOM-14）：团队奖项按奖项去重、成员人次另列；
--    排序公式未确认（Q-08）→ rank_no 人工登记，不做自动折算。
create table contest_result (
    id               uuid                     not null primary key,
    contest_id       uuid                     not null,
    registration_id  uuid,
    subject_key      varchar(80)              not null,
    subject_type     varchar(16)              not null,
    rank_no          integer,
    score            numeric(10, 3),
    award            varchar(64),
    award_level      varchar(32),
    evidence_file_id uuid,
    revision         integer                  not null default 1,
    status           varchar(16)              not null default 'DRAFT',
    published_at     timestamp with time zone,
    created_by       uuid,
    updated_by       uuid,
    created_at       timestamp with time zone not null default current_timestamp,
    updated_at       timestamp with time zone not null default current_timestamp,
    constraint uq_contest_result unique (contest_id, subject_key),
    constraint ck_result_subject_type check (subject_type in ('PERSON', 'TEAM')),
    constraint ck_result_status check (status in ('DRAFT', 'PUBLISHED')),
    constraint ck_result_rank check (rank_no is null or rank_no >= 1),
    constraint fk_result_contest foreign key (contest_id) references contest (id) on delete restrict,
    constraint fk_result_registration foreign key (registration_id) references contest_registration (id) on delete restrict,
    constraint fk_result_evidence foreign key (evidence_file_id) references file_object (id) on delete restrict
);

create index idx_result_contest_status on contest_result (contest_id, status);

-- 6) 成绩修订（DOM-14）：正式成绩修改必须留原因与前后值，原记录不被覆盖。
create table contest_result_revision (
    id          uuid                     not null primary key,
    result_id   uuid                     not null,
    revision_no integer                  not null,
    before_json text,
    after_json  text,
    reason      varchar(500)             not null,
    changed_by  uuid,
    changed_at  timestamp with time zone not null default current_timestamp,
    constraint uq_result_revision unique (result_id, revision_no),
    constraint fk_revision_result foreign key (result_id) references contest_result (id) on delete restrict,
    constraint fk_revision_changed_by foreign key (changed_by) references person (id) on delete restrict
);