# 备份与恢复手册（NFR-06 / AT-12）

> 备份分两层：**平台级 `pg_dump`（灾备）** 与 **应用级逻辑快照（业务自查与恢复前校验）**。
> 应用级接口只做「生成 + 校验」，覆盖式在线恢复不在应用内提供（Q-B8-01），恢复必须在停机窗口内人工执行并留档。

## 1. 应用级备份（SYSADMIN）

| 动作 | 请求 | 说明 |
|---|---|---|
| 生成 | `POST /api/v1/system/backups` | 遍历 50 张业务表白名单（不含 `audit_log`/`refresh_token`），按 FK 依赖排序导出 JSON，写 `file_object`（`visibility=INTERNAL`），记录表数/行数/SHA-256，状态 `CREATED` |
| 列表 | `GET /api/v1/system/backups` | 倒序 50 条，含创建人、状态、校验信息 |
| 校验 | `POST /api/v1/system/backups/{id}/verify` | 重算 SHA-256、核对 `format/version`、表集合、表数与行数；写 `VERIFIED`/`FAILED` 与 `verify_message`，审计 `system.backup.verify` |

权限：三个接口均要求 `system:config`（SYSADMIN），PRESIDENT/普通成员 403（`BackupTest.backupEndpointsAreSysadminOnly_AT12`）。

审计动作：`system.backup.create`、`system.backup.verify`（含操作人、requestId、IP）。

文件位置：`{APP_FILE_STORAGE}/backup-<UTC yyyyMMdd-HHmmss>.json`，内容结构：

```json
{
  "format": "icpc-lab-backup",
  "version": 1,
  "createdAt": "2026-11-30T12:00:00Z",
  "tables": {
    "person": [ { "...": "..." } ],
    "team": [ { "...": "..." } ]
  }
}
```

时间字段统一 ISO-8601 字符串（`normalize`），避免驱动时区差异。

## 2. 平台级备份（每日）

```bash
# 每日 02:30，保留 14 天
pg_dump -Fc --no-owner --no-privileges -d icpc_lab -f /srv/backup/icpc-$(date +%F).dump
find /srv/backup -name 'icpc-*.dump' -mtime +14 -delete
```

同时备份附件目录（`APP_FILE_STORAGE`，含题库/凭证/导出/备份快照）：

```bash
tar czf /srv/backup/files-$(date +%F).tgz -C /srv/icpc .data
```

两个产物必须同一批次；恢复时保持一致性（数据库里 `file_object` 行与磁盘文件互相对应）。

## 3. 恢复演练（每学期一次，H5 门禁）

**目标环境**：与生产同版本的临时库 `icpc_lab_restore`，禁止直接在生产库演练。

1. 取最近一次 `pg_dump` + `files-*.tgz`，在临时目录解包附件。
2. 建空库并恢复：
   ```bash
   createdb icpc_lab_restore
   pg_restore --no-owner --no-privileges -d icpc_lab_restore /srv/backup/icpc-YYYY-MM-DD.dump
   ```
3. 起一个指向临时库、`APP_FILE_STORAGE` 指向解包目录的后端实例（端口 8081，示例）：
   ```bash
   DB_URL=jdbc:postgresql://localhost:5432/icpc_lab_restore APP_FILE_STORAGE=/tmp/restore/.data \
   java -jar icpc-lab-api.jar --server.port=8081
   ```
4. 用应用级校验基线：`POST /api/v1/system/backups` 生成新快照并 `verify`，确认 `VERIFIED`。
5. 抽样核对（与生产对比行数）：
   ```sql
   select 'person' t, count(*) from person union all
   select 'team', count(*) from team union all
   select 'contest_result', count(*) from contest_result union all
   select 'audit_log', count(*) from audit_log;
   ```
6. 关键路径冒烟：用真实账号登录 → 查档案 → 查队伍 → 查成绩 → 导出一次 CSV → 下载签名附件。
7. 记录演练表（耗时、行数差异、发现的问题、处理人），归档到 `docs/ops/drills/`（本仓先以 WORKLOG 记录）。

**判据**：业务表行数一致（`audit_log` 允许因演练期间新审计行略有增加）；附件抽样可下载；登录与权限正常；导出与备份校验接口可用。

## 4. 生产恢复（停机窗口）

> 仅在数据库损坏、误删或升级失败且无法前滚时执行。需 owner 与 SYSADMIN 双人确认。

1. 公告停机窗口，停止后端进程（先停应用，避免写库）。
2. 备份现场：`pg_dump` 当前库（保留证据）+ 打包当前附件目录。
3. 恢复：
   ```bash
   dropdb icpc_lab && createdb -O icpc icpc_lab
   pg_restore --no-owner --no-privileges -d icpc_lab /srv/backup/icpc-YYYY-MM-DD.dump
   tar xzf /srv/backup/files-YYYY-MM-DD.tgz -C /srv/icpc
   ```
4. 启动后端；Flyway 发现 schema_history 已包含全部版本，不再执行迁移。
5. 校验：`/actuator/health`、一次登录、一次导出、一次备份 `verify`。
6. 写审计与 WORKLOG：恢复原因、快照来源、执行人、耗时、校验结果；相关通知发给 owner 与理事会。

**禁止事项**：

- 不得用应用级 JSON 快照做覆盖式在线恢复（会绕过 FK/审计，且附件与行不一致）。
- 不得删除或改写 `audit_log`、`refresh_token` 之外的审计证据；恢复后审计的「恢复操作」本身也要留痕（在 WORKLOG 与部署记录中）。
- 不得在生产库上演练。

## 5. 与代码的对应关系

| 能力 | 代码 | 测试 |
|---|---|---|
| 快照生成/列表/校验 | `apps/api/src/main/java/cn/edu/scuec/icpc/lab/system/BackupService.java`、`BackupController.java` | `BackupTest` 4 例 |
| 表结构 | `apps/api/src/main/resources/db/migration/common/V10__b8_backup.sql`（`backup_snapshot`） | 迁移成功 |
| 附件存储 | `file/FileService.storeGenerated`（`INTERNAL`） | 备份用例 + e2e |
| 恢复前校验 e2e | `e2e/tests/at-13-category-problem.spec.ts`（备份段） | e2e 通过 |