-- P1-3 报名与备战（FR-25 / FR-27 / FR-28）
-- 约束/索引名全库唯一，统一前缀以免误撞既有迁移。

-- 1) 报名补正历史（FR-25：补正、撤回、外部结果与成绩归档均留痕）
create table contest_registration_revision (
    id              uuid                     not null primary key,
    registration_id uuid                     not null,
    version_no      integer                  not null,
    form_json       text,
    note            varchar(500),
    reason          varchar(500),
    created_by      uuid                     not null,
    created_at      timestamp with time zone not null default current_timestamp,
    constraint uq_cregrev_version unique (registration_id, version_no),
    constraint ck_cregrev_version check (version_no >= 1),
    constraint fk_cregrev_registration foreign key (registration_id) references contest_registration (id) on delete restrict,
    constraint fk_cregrev_creator foreign key (created_by) references person (id) on delete restrict
);
create index idx_cregrev_registration on contest_registration_revision (registration_id, version_no);

-- 2) 年度/内部排序（FR-27：公式未确认前只登记人工依据，不自动折算；Q-08）
create table season_ranking (
    id            uuid                     not null primary key,
    term_id       uuid                     not null,
    name          varchar(128)             not null,
    method        varchar(16)              not null default 'MANUAL',
    rule_note     varchar(500),
    status        varchar(16)              not null default 'DRAFT',
    note          varchar(500),
    confirmed_by  uuid,
    confirmed_at  timestamp with time zone,
    created_by    uuid                     not null,
    created_at    timestamp with time zone not null default current_timestamp,
    updated_at    timestamp with time zone not null default current_timestamp,
    constraint uq_season_ranking unique (term_id, name),
    constraint ck_season_ranking_method check (method in ('MANUAL', 'AUTO')),
    constraint ck_season_ranking_status check (status in ('DRAFT', 'CONFIRMED', 'ARCHIVED')),
    constraint fk_season_ranking_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_season_ranking_confirmer foreign key (confirmed_by) references person (id) on delete restrict,
    constraint fk_season_ranking_creator foreign key (created_by) references person (id) on delete restrict
);
create index idx_season_ranking_term on season_ranking (term_id, status);

create table season_ranking_entry (
    id          uuid                     not null primary key,
    ranking_id  uuid                     not null,
    team_id     uuid                     not null,
    rank_no     integer,
    points      integer,
    selected    boolean                  not null default false,
    note        varchar(500),
    created_by  uuid                     not null,
    created_at  timestamp with time zone not null default current_timestamp,
    constraint uq_season_ranking_entry unique (ranking_id, team_id),
    constraint ck_season_ranking_entry_rank check (rank_no is null or rank_no >= 1),
    constraint fk_sre_ranking foreign key (ranking_id) references season_ranking (id) on delete restrict,
    constraint fk_sre_team foreign key (team_id) references team (id) on delete restrict,
    constraint fk_sre_creator foreign key (created_by) references person (id) on delete restrict
);
create index idx_season_ranking_entry_ranking on season_ranking_entry (ranking_id, rank_no);

-- 3) 赛站名额（FR-27：分配数量不得超名额）
create table station_quota (
    id         uuid                     not null primary key,
    term_id    uuid                     not null,
    station    varchar(128)             not null,
    quota      integer                  not null default 1,
    note       varchar(500),
    created_by uuid                     not null,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint uq_station_quota unique (term_id, station),
    constraint ck_station_quota_quota check (quota >= 0),
    constraint fk_station_quota_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_station_quota_creator foreign key (created_by) references person (id) on delete restrict
);

-- 4) 正赛备战（FR-28：每周模拟赛不足 3 次只提示；关联复盘）
create table season_preparation (
    id          uuid                     not null primary key,
    term_id     uuid                     not null,
    team_id     uuid                     not null,
    station     varchar(128)             not null,
    status      varchar(16)              not null default 'PREPARING',
    note        varchar(500),
    created_by  uuid                     not null,
    created_at  timestamp with time zone not null default current_timestamp,
    updated_at  timestamp with time zone not null default current_timestamp,
    constraint uq_season_preparation unique (term_id, team_id, station),
    constraint ck_season_preparation_status check (status in ('PREPARING', 'READY', 'FINISHED')),
    constraint fk_season_prep_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_season_prep_team foreign key (team_id) references team (id) on delete restrict,
    constraint fk_season_prep_creator foreign key (created_by) references person (id) on delete restrict
);
create index idx_season_prep_term on season_preparation (term_id, station);

create table team_mock (
    id             uuid                     not null primary key,
    term_id        uuid                     not null,
    team_id        uuid                     not null,
    name           varchar(128)             not null,
    held_at        timestamp with time zone not null,
    completed      boolean                  not null default false,
    formation_note varchar(500),
    score_summary  varchar(500),
    review_note    varchar(1000),
    created_by     uuid                     not null,
    created_at     timestamp with time zone not null default current_timestamp,
    constraint fk_team_mock_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_team_mock_team foreign key (team_id) references team (id) on delete restrict,
    constraint fk_team_mock_creator foreign key (created_by) references person (id) on delete restrict
);
create index idx_team_mock_team on team_mock (team_id, held_at);

create table station_material (
    id         uuid                     not null primary key,
    term_id    uuid                     not null,
    station    varchar(128)             not null,
    title      varchar(200)             not null,
    url        varchar(500),
    note       varchar(500),
    created_by uuid                     not null,
    created_at timestamp with time zone not null default current_timestamp,
    constraint fk_station_material_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_station_material_creator foreign key (created_by) references person (id) on delete restrict
);
create index idx_station_material_term on station_material (term_id, station);

create table season_summary (
    id         uuid                     not null primary key,
    term_id    uuid                     not null,
    station    varchar(128)             not null,
    content    text                     not null,
    created_by uuid                     not null,
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_season_summary unique (term_id, station),
    constraint ck_season_summary_content check (length(trim(content)) > 0),
    constraint fk_season_summary_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_season_summary_creator foreign key (created_by) references person (id) on delete restrict
);