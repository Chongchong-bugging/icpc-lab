-- B8 WP-P0-33：逻辑备份快照与恢复前校验（NFR-06 / AT-12）
-- 只记录备份元数据；备份内容以 JSON 附件存放在 file_object，业务表不被改写。

create table backup_snapshot (
    id             uuid                     not null primary key,
    file_id        uuid                     not null,
    format_version integer                  not null,
    table_count    integer                  not null,
    row_count      integer                  not null,
    sha256         varchar(64)              not null,
    status         varchar(16)              not null default 'CREATED',
    verify_message varchar(500),
    created_by     uuid                     not null,
    created_at     timestamp with time zone not null default current_timestamp,
    verified_at    timestamp with time zone,
    constraint ck_backup_status check (status in ('CREATED', 'VERIFIED', 'FAILED')),
    constraint ck_backup_counts check (table_count > 0 and row_count >= 0),
    constraint fk_backup_file foreign key (file_id) references file_object (id) on delete restrict,
    constraint fk_backup_creator foreign key (created_by) references person (id) on delete restrict
);

create index idx_backup_created on backup_snapshot (created_at);