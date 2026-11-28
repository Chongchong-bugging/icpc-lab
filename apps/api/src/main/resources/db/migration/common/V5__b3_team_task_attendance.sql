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

