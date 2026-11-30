-- P2：财务、资产、对外活动、会议换届、MBTI 与推荐（FR-31..36）

create table finance_entry (
    id uuid not null primary key,
    term_id uuid not null references term(id) on delete restrict,
    occurred_on date not null,
    category varchar(32) not null,
    amount numeric(12, 2) not null,
    description varchar(500) not null,
    voucher_file_id uuid references file_object(id) on delete restrict,
    created_by uuid not null references person(id) on delete restrict,
    status varchar(16) not null default 'DRAFT',
    submitted_at timestamp with time zone,
    decided_at timestamp with time zone,
    note varchar(300),
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint ck_fin_entry_status check (status in ('DRAFT', 'PENDING', 'APPROVED', 'REJECTED')),
    constraint ck_fin_entry_category check (category in ('EQUIPMENT', 'TRAVEL', 'COMPETITION', 'DAILY', 'SERVICE', 'OTHER')),
    constraint ck_fin_entry_amount check (amount >= 0)
);

create index idx_fin_entry_term on finance_entry (term_id, occurred_on);
create index idx_fin_entry_status on finance_entry (status);

-- 需要共同审批的条目：一行一个审批角色（>500 元时会长 + 指导老师）
create table finance_approval (
    id uuid not null primary key,
    entry_id uuid not null references finance_entry(id) on delete restrict,
    required_role varchar(32) not null,
    approver_person_id uuid references person(id) on delete restrict,
    decision varchar(16),
    comment varchar(300),
    decided_at timestamp with time zone,
    constraint uq_fin_approval unique (entry_id, required_role),
    constraint ck_fin_approval_role check (required_role in ('PRESIDENT', 'ADVISOR')),
    constraint ck_fin_approval_decision check (decision is null or decision in ('APPROVE', 'REJECT'))
);

create table finance_disclosure (
    id uuid not null primary key,
    term_id uuid not null references term(id) on delete restrict,
    title varchar(120) not null,
    content text not null,
    published_at timestamp with time zone not null default current_timestamp,
    created_by uuid not null references person(id) on delete restrict,
    constraint uq_fin_disclosure unique (term_id, title)
);

create table asset (
    id uuid not null primary key,
    code varchar(32) not null,
    name varchar(120) not null,
    category varchar(32) not null,
    status varchar(16) not null default 'IDLE',
    holder_person_id uuid references person(id) on delete restrict,
    department_id uuid references department(id) on delete restrict,
    acquired_on date,
    asset_value numeric(12, 2),
    note varchar(300),
    created_by uuid references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint uq_asset_code unique (code),
    constraint ck_asset_status check (status in ('IN_USE', 'IDLE', 'REPAIR', 'RETIRED')),
    constraint ck_asset_category check (category in ('EQUIPMENT', 'FURNITURE', 'BOOK', 'CONSUMABLE', 'OTHER'))
);

create table asset_maintenance (
    id uuid not null primary key,
    asset_id uuid not null references asset(id) on delete restrict,
    occurred_on date not null,
    kind varchar(16) not null,
    note varchar(500) not null,
    created_by uuid not null references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    constraint ck_asset_maintenance_kind check (kind in ('REPAIR', 'INSPECT', 'TRANSFER'))
);

create table asset_inventory (
    id uuid not null primary key,
    term_id uuid not null references term(id) on delete restrict,
    name varchar(120) not null,
    status varchar(16) not null default 'OPEN',
    started_on date not null,
    closed_on date,
    created_by uuid not null references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_asset_inventory unique (term_id, name),
    constraint ck_asset_inventory_status check (status in ('OPEN', 'CLOSED'))
);

create table asset_inventory_line (
    id uuid not null primary key,
    inventory_id uuid not null references asset_inventory(id) on delete restrict,
    asset_id uuid not null references asset(id) on delete restrict,
    state varchar(16) not null,
    note varchar(300),
    checked_by uuid references person(id) on delete restrict,
    checked_at timestamp with time zone,
    constraint uq_asset_inventory_line unique (inventory_id, asset_id),
    constraint ck_asset_inventory_line_state check (state in ('PRESENT', 'MISSING', 'DAMAGED'))
);

create table external_activity (
    id uuid not null primary key,
    term_id uuid not null references term(id) on delete restrict,
    title varchar(120) not null,
    planned_on date,
    place varchar(120),
    purpose varchar(500) not null,
    status varchar(16) not null default 'DRAFT',
    council_approved_at timestamp with time zone,
    school_approval_ref varchar(120),
    school_approved_at timestamp with time zone,
    summary varchar(1000),
    created_by uuid not null references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    updated_at timestamp with time zone not null default current_timestamp,
    constraint ck_activity_status check (status in ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED', 'FINISHED'))
);

create table meeting (
    id uuid not null primary key,
    term_id uuid not null references term(id) on delete restrict,
    title varchar(120) not null,
    held_at timestamp with time zone not null,
    location varchar(120),
    minutes text not null,
    created_by uuid not null references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp
);

create table election (
    id uuid not null primary key,
    term_id uuid not null references term(id) on delete restrict,
    title varchar(120) not null,
    status varchar(16) not null default 'DRAFT',
    opens_at timestamp with time zone,
    closes_at timestamp with time zone,
    note varchar(300),
    created_by uuid not null references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    constraint ck_election_status check (status in ('DRAFT', 'PUBLISHED', 'CLOSED'))
);

create table election_candidate (
    id uuid not null primary key,
    election_id uuid not null references election(id) on delete restrict,
    person_id uuid not null references person(id) on delete restrict,
    statement varchar(500),
    constraint uq_election_candidate unique (election_id, person_id)
);

create table election_ballot (
    id uuid not null primary key,
    election_id uuid not null references election(id) on delete restrict,
    candidate_id uuid not null references election_candidate(id) on delete restrict,
    voter_person_id uuid not null references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    constraint uq_election_ballot unique (election_id, voter_person_id)
);

create table election_result (
    id uuid not null primary key,
    election_id uuid not null references election(id) on delete restrict,
    candidate_id uuid not null references election_candidate(id) on delete restrict,
    votes integer not null,
    ranked integer not null,
    constraint uq_election_result unique (election_id, candidate_id)
);

create table person_mbti (
    id uuid not null primary key,
    person_id uuid not null references person(id) on delete restrict,
    type varchar(4) not null,
    note varchar(300),
    visible_scope varchar(16) not null default 'SELF',
    updated_at timestamp with time zone not null default current_timestamp,
    constraint uq_person_mbti unique (person_id),
    constraint ck_person_mbti_type check (length(type) = 4),
    constraint ck_person_mbti_scope check (visible_scope in ('SELF', 'ADVISOR', 'PUBLIC'))
);

-- 推荐的人工调整（“允许人工调整”）：对某人隐藏或前置某题
create table recommendation_adjustment (
    id uuid not null primary key,
    person_id uuid not null references person(id) on delete restrict,
    problem_id uuid not null references problem(id) on delete restrict,
    action varchar(8) not null,
    reason varchar(300) not null,
    created_by uuid not null references person(id) on delete restrict,
    created_at timestamp with time zone not null default current_timestamp,
    constraint ck_recommendation_action check (action in ('HIDE', 'PIN'))
);