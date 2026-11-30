# B8 计划：管理域前端页面与备份验证（P0 收尾）

- 版本：v1.0（2026-11-30）
- 前置：B7 已由 H2.9 确认关闭（PLAN v1.22）；P0 的 23 条 FR 服务端全部交付
- 目标：把 P0 的「可演示」补齐——管理域（组织/算法目录/题目/账号角色/规则/审计/备份）前端页面，以及 AT-12 的「备份并验证恢复」能力
- 依据条款：FR-01（组织）、FR-06/37/38（目录）、FR-07/40（题目与标签）、NFR-02/03（权限）、NFR-05（导入回执）、NFR-06 / AT-12（备份与恢复验证）、TECH-09/11；红线 4（权限服务端校验、导出单独授权）、红线 5（历史不可改写）

## 1. 范围

| WP | 内容 | 依赖 | 验收 |
|---|---|---|---|
| WP-P0-32 | 管理域页面：组织管理、算法目录、题目与标签、账号/角色/规则/审计 | WP-27 基座 | AT-13 目录/题目页面路径；页面按权限过滤，写操作走既有服务端校验 |
| WP-P0-33 | 备份快照与恢复校验：生成 JSON 逻辑备份、SHA-256、结构/行数校验（不覆盖在线数据） | WP-02 迁移 | AT-12「恢复备份」证据：备份可生成、可校验、校验失败可回执；审计留痕 |

不做（维持红线）：**不实现覆盖式在线恢复**——真正的恢复属于部署演练（`pg_restore` + 停机窗口），应用只提供「备份 + 恢复前校验」，恢复动作由运维按 `docs/plan/B8-plan.md §5` 的 runbook 执行。登记 Q-B8-01。

## 2. 接口（全部复用既有权限码，不新增）

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/v1/org/departments`、`/positions`、`/terms`、`/semesters` | `org:read` | 下拉数据 |
| POST | 同上四个集合 | `org:write` | 建部门/岗位/届次/学期 |
| GET/POST | `/api/v1/org/position-assignments` | `org:read` / `position:assign` | 任职列表/新增 |
| POST | `/api/v1/org/position-assignments/{id}/end` | `position:assign` | 结束任职（回收角色，历史保留） |
| GET/POST/PUT | `/api/v1/algorithm-categories[/{id}]` | `problem:read` / `category:write` | 三级目录树、属性 |
| POST | `/api/v1/algorithm-categories/{id}/deactivate`、`/{id}/merge`、`/{id}/relations` | `category:write` | 停用/合并/前置关系（前置无环由服务端保证） |
| GET/POST/PUT | `/api/v1/problems[/{id}]`、`/{id}/deactivate` | `problem:read` / `problem:write` | 题目与「恰一主算法」 |
| GET/POST | `/api/v1/tags`、`/{id}/deactivate` | `problem:read` / `category:write` | 标签 |
| GET/POST | `/api/v1/accounts`、`/{id}/disable`、`/{id}/enable`、`/{id}/reset-password` | `account:read/write/reset` | 账号 |
| GET/GET/POST/DELETE | `/api/v1/roles`、`/roles/assignments`、`/roles/assignments/{id}` | `role:read` / `role:assign` | 角色与授权 |
| GET/PUT | `/api/v1/rules`、`/rules/{key}` | `rule:read` / `rule:write` | 规则键（阈值只提示） |
| GET | `/api/v1/audit-logs` | `audit:read` | 只追加审计 |
| GET/POST | `/api/v1/system/backups`、`/{id}/verify` | `system:config` | 逻辑备份与恢复校验（SYSADMIN 专属） |

## 3. 备份实现口径（WP-P0-33）

- 新增迁移 `V10__b8_backup.sql`：`backup_snapshot(id uuid pk, file_id uuid fk file_object, format_version int, table_count int, row_count int, sha256 varchar(64), status varchar(16) CREATED/VERIFIED/FAILED, created_by fk person, created_at, verified_at, verify_message varchar(500))`；约束 `ck_backup_status`。
- `system/BackupService.java`（JdbcTemplate + FileService + AuditService）：
  - `create()`：按白名单导出核心表（`person, account, role_assignment, department, position, term, semester, membership, membership_application, team, team_member, task, task_assignment, attendance_session, attendance_record, contest, contest_registration, contest_registration_member, contest_result, newbie_plan, newbie_session, export_job`）→ JSON `{format:"icpc-lab-backup", version:1, createdAt, tables:{t:[row...]}}`；SHA-256；`fileService.storeGenerated("backup-<ts>.json","application/json",...,"INTERNAL","backup_snapshot",id)`；写 `backup_snapshot` 并审计 `system.backup.create`。
  - `verify(id)`：读回文件 → 校验 `format`、`version`、必需表集合、每表行数与记录一致、文件 SHA-256 与记录一致；结果写 `status VERIFIED/FAILED` + `verify_message`，审计 `system.backup.verify`；返回 `VerifyView{ok, checks[], tableCount, rowCount}`。
  - `list()`：按创建时间倒序。
- **不写业务表**：`verify` 只做结构校验与行数核对，不改动任何业务数据（红线 5 历史不可改写）。
- 恢复 runbook（部署时执行）：`pg_restore` 到新库 → 启动应用跑 Flyway `validate` → 按 `backup_snapshot.sha256` 核对附件 → 抽样核对会员/训练/报名/附件关联（NFR-06 验收方式）。

## 4. 页面结构

- `apps/web/src/pages/OrgPage.tsx`：五个卡片（部门/岗位/届次/学期/任职），任职支持「按人筛选」「新增」「结束（填原因）」。
- `apps/web/src/pages/CategoryPage.tsx`：三级树（`stage` 1/2/3 缩进）、创建/编辑、属性、前置关系、「停用」「合并」。
- `apps/web/src/pages/ProblemsPage.tsx`：分页列表 + 创建/编辑（多算法、恰一主）、标签管理、停用。
- `apps/web/src/pages/AdminPage.tsx`：五个标签页——账号（搜索/创建/停用/启用/重置密码）、角色（角色列表/授权/撤销）、规则（值+模式+原因）、审计（按对象/动作筛选）、备份（新建/校验/列表）。
- `Shell.tsx` 导航新增 `categories`（`problem:read`）、`problems`（`problem:read`）、`admin`（`account:read`）；`org` 由占位页换成真实页面（`org:read`）。

## 5. 验收与证据

1. `cd apps/web; node node_modules/typescript/bin/tsc --noEmit`、`node node_modules/vite/bin/vite.js build` 通过。
2. 后端 `mvn -f apps/api/pom.xml -B verify` 全绿：**136 测试**（新增 `BackupTest` 4 例：创建+列表、校验通过、非 SYSADMIN 403、未知 id 404）。
3. e2e 新增 `at-13-category-problem.spec.ts`：主席建三级目录 → 第四级拒绝（DOM-18）→ 建题目（双主算法拒绝、恰一主通过）→ 停用；`at-12` 增补「备份生成 + 校验」段（SYSADMIN）。
4. 回写：PLAN v1.23、TRACEABILITY（FR-01/06/07/37/38/40 的页面路径证据、AT-12/AT-13、§14 B8 对照、Q-B8-01）、AT-MATRIX、B8-plan §6 交付记录、WORKLOG。

## 6. 交付记录

（执行后回写）

## 6. 交付记录

- 2026-11-30：WP-P0-32/33 交付，状态 → `review`（待 H2.10）。
  - 后端：`V10__b8_backup.sql`（`backup_snapshot`）、`system/BackupService.java`（50 表白名单 JSON 快照 + sha256 + 表集/行数校验 + 审计）、`system/BackupController.java`（`/api/v1/system/backups`，`system:config`）、`BackupTest` 4 例。
  - 前端：`OrgPage.tsx`、`CategoryPage.tsx`、`ProblemsPage.tsx`、`AdminPage.tsx`；`Shell.tsx` 增 `categories`/`problems`/`admin`、`org` 换真实页；`App.tsx` 路由与占位集合同步。
  - 验证：`mvn verify` 136 全绿；`tsc --noEmit` 通过；`vite build` 55 modules / 329.41 kB（gzip 94.23 kB）；`check-permissions` 65 一致；e2e 全量 12 通过 / 4 skip（新增 AT-13 与 AT-12 备份段）。
  - 回写：PLAN v1.23、TRACEABILITY（AT-12/13 行、NFR-06、§14）、AT-MATRIX v1.2、WORKLOG。
  - 遗留：Q-B8-01（覆盖式恢复走 runbook）、Q-B8-02（题目导入属 P1）、Q-B7-04/05/06 仍开放。