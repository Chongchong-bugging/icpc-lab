-- B4 / WP-P0-25：报表导出作业（FR-30 / DATA-12 / DATA-13）。
-- 导出单独授权（export:request / export:approve / export:download），申请 → 审批 → 生成 → 下载；
-- 文件本体沿用 file_object（TECH-13），作业只保留筛选快照与行数，便于追溯（DATA-12）。

create table export_job (
    id            uuid                     not null primary key,
    job_type      varchar(32)              not null,
    format        varchar(8)               not null default 'CSV',
    filters_json  text,
    scope_json    text,
    status        varchar(16)              not null default 'PENDING',
    requested_by  uuid                     not null,
    requested_at  timestamp with time zone not null default current_timestamp,
    approved_by   uuid,
    approved_at   timestamp with time zone,
    reject_reason varchar(500),
    row_count     integer,
    file_id       uuid,
    error_message varchar(500),
    finished_at   timestamp with time zone,
    created_by    uuid,
    updated_by    uuid,
    created_at    timestamp with time zone not null default current_timestamp,
    updated_at    timestamp with time zone not null default current_timestamp,
    constraint ck_export_job_status check (
        status in ('PENDING', 'APPROVED', 'REJECTED', 'COMPLETED', 'FAILED')),
    constraint ck_export_job_format check (format in ('CSV')),
    constraint ck_export_job_reject check (
        (status <> 'REJECTED') or (reject_reason is not null and length(trim(reject_reason)) > 0)),
    constraint ck_export_job_rows check (row_count is null or row_count >= 0),
    constraint fk_export_job_requester foreign key (requested_by) references person (id) on delete restrict,
    constraint fk_export_job_approver foreign key (approved_by) references person (id) on delete restrict,
    constraint fk_export_job_file foreign key (file_id) references file_object (id) on delete restrict,
    constraint fk_export_job_created_by foreign key (created_by) references person (id) on delete restrict,
    constraint fk_export_job_updated_by foreign key (updated_by) references person (id) on delete restrict
);

create index idx_export_job_status on export_job (status, requested_at);
create index idx_export_job_requester on export_job (requested_by, requested_at);