# P1-4 计划与交付：题单、团队分工与模拟赛（FR-08 / FR-20 / FR-22）

- 版本：v1.0（2026-11-30）
- 批次：P1 第 4 批（≤6 FR），交付后按 H2.13 评审
- 授权：owner 于 2026-11-30 授权自主推进（m03028）

## 1. 范围

| FR | 需求要点 | 本批交付 |
| --- | --- | --- |
| FR-08 | 题单、题解、训练思路与资料归档；按个人/指导小组/队伍分配；保留已发布版本 | 题单草稿→发布冻结（版本快照）、按 PERSON/GROUP/TEAM 分配、`mine` 只看已发布且分给本人 |
| FR-20 | 团队知识点分工、个人任务、队长提醒、团队能力报告 | 知识点分工表、团队报告（成员任务完成/完成率/覆盖知识点/提示） |
| FR-22 | 团队模拟赛、赛前会议、赛后分析、规则检查清单；关联阵容与成绩；记录是否完成全程 | 模拟赛记录（阵容快照、清单、全程标记）、会议/分析/复盘备注、提示不阻断 |

题解仍沿用 `problem.solution_url` 链接（Q-P1-04），本批不建结构化题解表；指导小组以 `mentor_group` 的 ID 引用（Q-P1-4-02）。

## 2. 数据模型（V14__p1_teamwork.sql）

| 表 | 说明 |
| --- | --- |
| `problem_set` | 题单头，`uq(term_id,name)`，状态 DRAFT/PUBLISHED/ARCHIVED，`version_no`、`published_at` |
| `problem_set_item` | 题单项，`uq(set_id,problem_id)`，`sort_order` |
| `problem_set_assignment` | 分配，`target_type`（PERSON/GROUP/TEAM）+ `target_id`，`uq(set_id,target_type,target_id)` |
| `problem_set_version` | 发布快照（只追加），`uq(set_id,version_no)` |
| `team_division` | 团队成员负责知识点，`uq(team_id,person_id,category_id)` |
| `team_mock`（扩展列） | `meeting_note`、`analysis_note`、`checklist_json`、`formation_snapshot`、`full_match` |

## 3. 接口

| 方法 | 路径 | 权限 |
| --- | --- | --- |
| GET | `/api/v1/problem-sets?termId=` | `problem:read` |
| GET | `/api/v1/problem-sets/mine` | `problem:read` |
| GET | `/api/v1/problem-sets/{id}`、`/{id}/versions` | `problem:read` |
| POST | `/api/v1/problem-sets` | `problem:write` |
| PUT | `/api/v1/problem-sets/{id}` | `problem:write` |
| POST | `/api/v1/problem-sets/{id}/publish` | `problem:write` |
| POST | `/api/v1/problem-sets/{id}/assignments`、DELETE `/{id}/assignments/{assignmentId}` | `problem:write` |
| GET | `/api/v1/teams/{teamId}/divisions`、`/report` | `team:read` + 队伍范围 |
| POST | `/api/v1/teams/{teamId}/divisions` | `team:manage` |
| GET | `/api/v1/team-mock-sessions?termId=&teamId=` | `contest:read` |
| POST | `/api/v1/team-mock-sessions` | `contest:write` |
| PUT | `/api/v1/team-mock-sessions/{id}/notes` | `contest:write` |

## 4. 错误码

| 码 | HTTP | 场景 |
| --- | --- | --- |
| `PROBLEM_SET_INVALID` / `PERM` | 400 | 名称缺失 |
| `PROBLEM_SET_EXISTS` | 409 | 同学期同名题单 |
| `PROBLEM_SET_PUBLISHED` | 409 | 已发布题单再改 |
| `PROBLEM_SET_TARGET_INVALID` | 400 | 分配目标类型不在 PERSON/GROUP/TEAM |
| `PROBLEM_SET_ASSIGNMENT_EXISTS` | 409 | 重复分配同一对象 |
| `TEAM_DIVISION_INVALID` / `_MEMBER_INVALID` / `_CATEGORY_INVALID` | 400 | 缺成员/非本队/知识点停用 |
| `TEAM_MOCK_INVALID` | 400 | 学期/队伍/名称/时间缺失 |

## 5. 验收

- 服务端：`ProblemSetTest` 2 例、`TeamWorkTest` 2 例；全量 `mvn -f apps/api/pom.xml -B verify` → 180 测试全绿。
- 浏览器：`e2e/tests/p1-teamwork.spec.ts` 2 例（题单发布版本与队伍可见、分工报告与模拟赛提示），全量 e2e 22 通过 / 4 skip。
- 前端：`ProblemSetsPage`、`TeamWorkPage`，`tsc --noEmit` 与 `vite build` 通过（62 modules / 391.83 kB，gzip 107.29 kB）。
- 权限码不新增（仍 65），`node scripts/check-permissions.mjs` 一致。

## 6. 待确认

- **Q-P1-4-01**：题解为链接（`problem.solution_url`），是否需结构化题解文本/附件（属 FR-08 的另一半）。
- **Q-P1-4-02**：GROUP 分配只按 ID 引用，未校验指导小组存在性；是否要求选择器校验。
- **Q-P1-4-03**：模拟赛阵容/清单/全程只提示不阻断（BR-17 阈值未确认，遵守「阈值只提示」红线）。

## 7. 交付记录（2026-11-30）

- 迁移：`V14__p1_teamwork.sql`（4 张新表 + `team_mock` 5 列扩展 + 3 索引）。
- 后端：`problemset/ProblemSetService|Controller`、`teamwork/TeamWorkService|Controller`。
- 前端：`ProblemSetsPage.tsx`、`TeamWorkPage.tsx`；`Shell` 增「题单资料」「团队协作」；`App` 增两路由。
- 测试：`ProblemSetTest`（2）、`TeamWorkTest`（2）、`e2e/tests/p1-teamwork.spec.ts`（2）。
- 验证：后端 180 测试全绿；e2e 22 通过 4 skip；tsc/vite build 通过。
- 文档：PLAN v1.30、TRACEABILITY FR-08/20/22 + §18、AT-MATRIX v1.4、WORKLOG。