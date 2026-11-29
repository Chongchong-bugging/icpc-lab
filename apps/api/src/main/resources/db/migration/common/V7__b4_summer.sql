-- B4 / WP-P0-20 暑训日历（FR-21；BR-14/15/16；AT-07）
-- 起止日期一律人工填写，不预置（BR-16）；模板仅按星期生成，例外用变更记录留因（BR-14）。

create table summer_calendar (
    id uuid not null primary key,
    term_id uuid not null,
    name varchar(120) not null,
    start_date date not null,
    end_date date not null,
    status varchar(16) not null default 'DRAFT',
    published_at timestamp with time zone,
    note text,
    created_by uuid not null,
    updated_by uuid not null,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint fk_summer_calendar_term foreign key (term_id) references term (id) on delete restrict,
    constraint ck_summer_calendar_status check (status in ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    constraint ck_summer_calendar_range check (end_date >= start_date),
    constraint uq_summer_calendar_term_name unique (term_id, name)
);

create index idx_summer_calendar_term_status on summer_calendar (term_id, status);

create table summer_calendar_day (
    id uuid not null primary key,
    calendar_id uuid not null,
    day_date date not null,
    kind varchar(16) not null,
    afternoon_kind varchar(16),
    title varchar(200),
    note text,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint fk_summer_day_calendar foreign key (calendar_id) references summer_calendar (id) on delete restrict,
    constraint uq_summer_day unique (calendar_id, day_date),
    constraint ck_summer_day_kind check (kind in ('TRAINING', 'SHARING', 'MAKEUP', 'ACTIVITY', 'REST')),
    constraint ck_summer_day_afternoon check (
        afternoon_kind is null or afternoon_kind in ('ACTIVITY', 'SHARING')
    )
);

create index idx_summer_day_calendar on summer_calendar_day (calendar_id, day_date);

-- 临时变更只追加：保留变更前后内容与原因（DOM-14 的同构做法），不覆盖历史
create table summer_calendar_change (
    id uuid not null primary key,
    calendar_id uuid not null,
    day_id uuid not null,
    day_date date not null,
    before_kind varchar(16) not null,
    after_kind varchar(16) not null,
    before_afternoon_kind varchar(16),
    after_afternoon_kind varchar(16),
    before_title varchar(200),
    after_title varchar(200),
    reason varchar(500) not null,
    changed_by uuid not null,
    changed_at timestamp with time zone not null default current_timestamp,
    constraint fk_summer_change_calendar foreign key (calendar_id) references summer_calendar (id) on delete restrict,
    constraint fk_summer_change_day foreign key (day_id) references summer_calendar_day (id) on delete restrict,
    constraint ck_summer_change_reason check (length(trim(reason)) > 0)
);

create index idx_summer_change_calendar on summer_calendar_change (calendar_id, changed_at);