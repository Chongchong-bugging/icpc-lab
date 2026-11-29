# B6 执行计划：新生培养（WP-P0-17 / FR-15）

- 版本：1.0（2026-11-29）
- 门禁：H2.5 已通过（B5 WP-P0-26 → verified）；计划变更 01 拆出 FR-16 → P1
- 范围：FR-15 新生课程计划、讲师、课件、直播/录屏链接、签到、反馈、总结（BR-05/06/07、AT-04）
- 非范围：FR-16 综合评价、拔高/普及分组、双向师徒、指导记录（P1，AT-05、BR-08/09 随 FR-16）

## 1. 数据模型（`V9__b6_newbie.sql`）

| 表 | 关键列 | 说明 |
| --- | --- | --- |
| `newbie_plan` | `id, term_id→term, name, start_date, status(DRAFT/SUBMITTED/APPROVED/ARCHIVED), submitted_at, approved_by, approved_at, filed_at, note, created_by/updated_by, created_at/updated_at`；`uq_newbie_plan(term_id,name)` | 新生培训计划，一个学期可多份（按届次），同学期同名唯一 |
| `newbie_session` | `id, plan_id→newbie_plan, session_no, title, lecturer_person_id→person, starts_at, ends_at, duration_minutes, material_file_id→file_object, live_url, recording_url, note`；`uq_newbie_session(plan_id,session_no)` | 讲师为外校/企业专家时 `lecturer_person_id` 为空，姓名写 note |
| `newbie_attendance` | `id, session_id→newbie_session, person_id→person, status(PRESENT/LATE/LEAVE/ABSENT), source(SELF/MANUAL), checked_by, checked_at`；`uq_newbie_attendance(session_id,person_id)` | 签到；本人签到幂等，工作人员代录覆盖并写审计（历史以 audit_log 保留） |
| `newbie_feedback` | `id, session_id, person_id, content, submitted_at`；`uq_newbie_feedback(session_id,person_id)` | 培训反馈，一人一课一次 |
| `newbie_summary` | `id, session_id unique, content, submitted_by, submitted_at` | 每次培训总结，一课一份 |

约束命名统一 `ck_newbie_*` / `uq_newbie_*` / `fk_newbie_*`（约束名 schema 级唯一，见 B4 教训）。

## 2. 接口（`/api/v1/newbie-*`，全部 `@PreAuthorize`）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/newbie-plans?termId=` | `plan:read` | 计划列表 |
| POST | `/newbie-plans` | `plan:write` | 建计划（DRAFT） |
| GET | `/newbie-plans/{id}` | `plan:read` | 计划详情（含统计摘要） |
| POST | `/newbie-plans/{id}/submit` | `plan:write` | DRAFT → SUBMITTED |
| POST | `/newbie-plans/{id}/approve` | `plan:approve` | SUBMITTED → APPROVED，写 `approved_by/approved_at/filed_at`，通知 `plan:approve` 持有者；`decision=REJECT/RETURN` → 回 DRAFT 并写审计 |
| GET | `/newbie-plans/{id}/sessions` | `plan:read` | 课程列表（含反馈数/总结/签到数） |
| POST | `/newbie-plans/{id}/sessions` | `plan:write` | 新增课程（校验时间、时长、场次号唯一、附件存在） |
| PUT | `/newbie-sessions/{id}` | `plan:write` | 修改课程（已归档计划禁改） |
| POST | `/newbie-sessions/{id}/attendance` | `plan:write` | 代录签到（可覆盖，写审计） |
| POST | `/newbie-sessions/{id}/attendance/self` | `plan:read` | 本人签到（仅 PRESENT/LATE，幂等） |
| POST | `/newbie-sessions/{id}/feedback` | `plan:read` | 本人反馈（一课一次，返回 `dueAt/overdue`） |
| POST | `/newbie-sessions/{id}/summary` | `plan:write` | 培训总结（一课一份） |
| GET | `/newbie-plans/{id}/stats` | `plan:read` | 次数 / 单次时长 / 周数 / 材料完整性 / 反馈到期与逾期 |

不新增权限码（仍 65）。

## 3. 业务规则落地

| 条款 | 实现 |
| --- | --- |
| BR-05 | 建计划校验 `start_date >= term.start_date` 且 `<= term.start_date+14 天`，超出仅记 `warnings`（提示不阻断）；审批通过写 `filed_at`（备案登记），审计 + 通知留痕 |
| BR-06 | `stats` 返回 `sessionCount`、`totalMinutes`、`minSessionMinutes`、`weeksCovered`（ISO 周去重），`sessionCount<8` 或任一次 `durationMinutes<90` → `warnings`，不阻断 |
| BR-07 | 反馈到期 = `ends_at + 3 个工作日`（周末顺延）；读取时计算 `overdue`；`stats` 返回 `feedbackExpected/submitted/overdue` 与 `summaryMissing`，不引入调度器 |
| AT-04 | `NewbieTest` 覆盖：建计划与审批、课程时长/次数统计、反馈期限与逾期、材料缺失提示 |

## 4. 测试（`NewbieTest`）

1. `planCreateAndApprove_BR05`：建计划 → submit → mentor 无 `plan:approve` 403 → minister 通过 → 状态 APPROVED、`filedAt` 存在；重复 approve 409。
2. `sessionDurationAndCountStats_BR06`：录入 3 次课（100/90/60 分钟）→ `stats.sessionCount=3`、`totalMinutes=250`、`minSessionMinutes=60`、`weeksCovered=2`、`warnings` 含「次数不足」「单次不足 90 分钟」。
3. `attendanceDualModeAndIdempotent`：本人签到两次幂等 → `present+late` 计数 1；他人代录需 `plan:write`。
4. `feedbackDeadlineAndOverdue_BR07`：正常提交返回 `overdue=false`；过期课程（`ends_at` 早于 3 个工作日前）提交返回 `overdue=true`；二次提交 409。
5. `summaryOnceAndMaterialComplete`：总结二次 409；缺附件课程计入 `materialsMissing`。
6. `permissionsEnforced`：MEMBER 建计划 403、未登录 401。

## 5. 验收与回写

- `mvn -f apps/api/pom.xml -B verify` 全绿（预期 132）；`node scripts/check-permissions.mjs` 65。
- 回写：PLAN（WP-P0-17 → `review`）、TRACEABILITY（FR-15 → `implemented`、AT-04 → `in_progress`、§12 B6 对照）、WORKLOG、本文件加交付记录。
- 提交：`feat(newbie): 新生课程计划、签到反馈与培训统计 [FR-15|BR-05|AT-04]`。

## 6. 交付记录（2026-11-29）

- 迁移 `V9__b6_newbie.sql`：5 表（plan/session/attendance/feedback/summary）+ 12 索引/唯一键。
- `newbie/NewbieService.java` + `newbie/NewbieController.java`：13 路由，权限复用 `plan:read/plan:write/plan:approve`，权限码仍 65。
- `NewbieTest`：6 例全过；全量 `Tests run: 132, Failures: 0, Errors: 0`。
- 修正：`person` 姓名列为 `name`；重复场次号断言改为重复已有场次。
- 状态：WP-P0-17 → `review`，待 H2.6。Q-B6-01/02/03 已登记于 TRACEABILITY §12。