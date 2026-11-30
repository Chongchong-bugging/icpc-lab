-- P1-4：题单与资料归档（FR-08）、团队分工与团队能力报告（FR-20）、团队模拟赛/赛前会议/赛后分析/规则检查（FR-22）。

create table problem_set (
    id uuid not null primary key,
    term_id uuid not null,
    name varchar(120) not null,
    description text,
    status varchar(16) not null default 'DRAFT',
    published_at timestamp with time zone,
    version_no integer not null default 1,
    created_by uuid,
    updated_by uuid,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint uq_problem_set unique (term_id, name),
    constraint ck_problem_set_status check (status in ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    constraint fk_problem_set_term foreign key (term_id) references term (id) on delete restrict,
    constraint fk_problem_set_creator foreign key (created_by) references person (id) on delete restrict,
    constraint fk_problem_set_updater foreign key (updated_by) references person (id) on delete restrict
);

create table problem_set_item (
    id uuid not null primary key,
    set_id uuid not null,
    problem_id uuid not null,
    sort_order integer not null default 0,
    note varchar(500),
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_problem_set_item unique (set_id, problem_id),
    constraint fk_problem_set_item_set foreign key (set_id) references problem_set (id) on delete restrict,
    constraint fk_problem_set_item_problem foreign key (problem_id) references problem (id) on delete restrict
);

create table problem_set_assignment (
    id uuid not null primary key,
    set_id uuid not null,
    target_type varchar(16) not null,
    target_id uuid not null,
    note varchar(500),
    created_by uuid,
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_problem_set_assignment unique (set_id, target_type, target_id),
    constraint ck_problem_set_target check (target_type in ('PERSON', 'GROUP', 'TEAM')),
    constraint fk_problem_set_assignment_set foreign key (set_id) references problem_set (id) on delete restrict,
    constraint fk_problem_set_assignment_creator foreign key (created_by) references person (id) on delete restrict
);

create table problem_set_version (
    id uuid not null primary key,
    set_id uuid not null,
    version_no integer not null,
    snapshot text not null,
    reason varchar(500) not null,
    created_by uuid,
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_problem_set_version unique (set_id, version_no),
    constraint fk_problem_set_version_set foreign key (set_id) references problem_set (id) on delete restrict,
    constraint fk_problem_set_version_creator foreign key (created_by) references person (id) on delete restrict
);

create table team_division (
    id uuid not null primary key,
    team_id uuid not null,
    person_id uuid not null,
    category_id uuid not null,
    note varchar(500),
    created_by uuid,
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_team_division unique (team_id, person_id, category_id),
    constraint fk_team_division_team foreign key (team_id) references team (id) on delete restrict,
    constraint fk_team_division_person foreign key (person_id) references person (id) on delete restrict,
    constraint fk_team_division_category foreign key (category_id) references algorithm_category (id) on delete restrict,
    constraint fk_team_division_creator foreign key (created_by) references person (id) on delete restrict
);

alter table team_mock add column meeting_note text;
alter table team_mock add column analysis_note text;
alter table team_mock add column checklist_json text;
alter table team_mock add column formation_snapshot text;
alter table team_mock add column full_match boolean not null default true;

create index idx_problem_set_term on problem_set (term_id, status);
create index idx_problem_set_item_set on problem_set_item (set_id, sort_order);
create index idx_team_division_team on team_division (team_id);