# P1 计划（增强阶段，15 条 P1 FR）

- **版本**：v1.2（2026-11-30，H2.11 确认：P1-1 全部 WP → `verified`，批次关闭；P1-2 启动，见 `docs/plan/P1-2-plan.md`）
- **前置**：P0 阶段 23 条 FR 全部关闭（PLAN v1.24）；B1/B2 批次门禁 H2.1/H2.2 仍待人工确认，不影响 P1 编码，但对应 FR 不转 `verified`。
- **红线不变**：Plan-Execute（先计划后编码）、阈值只提示不自动处置、导出单独授权并审计、历史不可改写（版本/修订留快照）、范围外模块不实现。

## 1. 批次划分（每批 ≤ 6 条 FR）

| 批次 | 主题 | FR | 说明 |
|---|---|---|---|
| P1-1 | 题库与检索 | FR-39/41/42/43/44 | 题目审核与版本、批量导入导出、多维检索与保存视图、算法统计与下钻、前置学习路线 |
| P1-2 | 培养与考核 | FR-13/14/16/17 | 能力测评与雷达图、月度/学期考核评优、新生综合评价与师徒互选、新生选拔与潜力档案 |
| P1-3 | 报名与备战 | FR-25/27/28 | 报名补正/撤回/外部结果、名额与人工排序、正赛备战与复盘 |
| P1-4 | 团队与资料 | FR-08/20/22 | 题单/题解/资料归档与发布版本、团队分工与能力报告、模拟赛与复盘清单 |

依赖顺序：P1-1 先做（题库是 P1-2 统计与 P1-4 题单的数据底座）；P1-2 与 P1-3 可并行；P1-4 最后。

## 2. P1-1 工作包

| WP | 内容 | FR | 验收 |
|---|---|---|---|
| WP-P1-01 | 题目状态机与版本：DRAFT→PENDING_REVIEW→APPROVED/RETURNED；修订留前后快照；下架留因 | FR-42 | 未审核不得进入正式题单/统计；修订可追溯；自审被拒 |
| WP-P1-02 | 题目批量导入/导出：`ImportService` 新增 `PROBLEM` handler（预检/重复/错误行 CSV/幂等），导出复用 `export_job` 新增 `PROBLEMS` | FR-41 | 导入预览分列「成功/重复/错误」，错误行可下载重传；导出与页面同源同权限 |
| WP-P1-03 | 多维检索与保存视图：算法（含子类）/难度/来源/OJ/完成状态/有题解 组合过滤 + `problem_view` 个人视图 | FR-44 | 组合条件结果正确；个人视图可保存/删除 |
| WP-P1-04 | 算法统计与下钻：题量、难度分布、训练覆盖率、完成率、薄弱知识点；可下钻到题目与人员 | FR-43 | 无训练数据显示「未评估」；下钻结果与明细一致 |
| WP-P1-05 | 前置学习路线：`GET /algorithm-categories/{id}/route`（前置链 + 后继 + 环检测复用） | FR-39 | 多前置可达；环路被拒绝；路线展示顺序稳定 |
| WP-P1-06 | 前端题库页扩展与 e2e：审核/版本、导入向导、保存视图、统计与下钻、路线面板 | 全部 | `tsc --noEmit` + `vite build`；e2e 覆盖导入重复/错误与未审核不可用 |

### 2.1 迁移 `V11__p1_problem.sql`

```sql
alter table problem add column review_status varchar(16) not null default 'APPROVED';
alter table problem add column reviewed_by uuid;
alter table problem add column reviewed_at timestamp with time zone;
alter table problem add column review_comment varchar(500);
alter table problem add column version_no integer not null default 1;
-- 约束名统一 ck_problem_* / fk_problem_* / idx_problem_*
create table problem_version (id uuid pk, problem_id uuid fk, version_no int, snapshot text, reason varchar(500), created_by uuid, created_at timestamptz, uq_problem_version(problem_id, version_no));
create table problem_view (id uuid pk, person_id uuid fk, name varchar(64), filters_json text, created_at timestamptz, uq_problem_view(person_id, name));
```

历史数据默认 `APPROVED` 保证既有题单/统计不受影响；新题默认 `DRAFT`（`ProblemService.create`）。

### 2.2 接口

- `POST /api/v1/problems/{id}/submit`（problem:write）→ DRAFT/RETURNED → PENDING_REVIEW
- `POST /api/v1/problems/{id}/review`（problem:write，禁自审）`{decision: APPROVE|RETURN, comment}` → APPROVED（进正式题单）/ RETURNED
- `GET /api/v1/problems/{id}/versions`（problem:read）
- `POST /api/v1/imports/preview?kind=PROBLEM`、`/{id}/apply`、`GET /{id}/errors.csv`（复用 import:write）
- `GET /api/v1/exports/catalog` 增加 `PROBLEMS`
- `GET /api/v1/problems/search?categoryIds&difficulty&source&hasSolution&completed&page&size`（problem:read）
- `GET|POST|DELETE /api/v1/problem-views`（problem:read）
- `GET /api/v1/problems/statistics?termId`、`GET /api/v1/problems/statistics/{categoryId}`（problem:read）
- `GET /api/v1/algorithm-categories/{id}/route`（problem:read）

### 2.3 错误码

`PROBLEM_STATE_INVALID`(409)、`SELF_REVIEW_DENIED`(403)、`PROBLEM_REVIEW_COMMENT_REQUIRED`(400)、`PROBLEM_IMPORT_DUPLICATE_IN_FILE`(行级)、`PROBLEM_VIEW_EXISTS`(409)、`PROBLEM_VERSION_NOT_FOUND`(404)。

### 2.4 待确认

- **Q-P1-01**：「正式题单」落地形态（题单表属 FR-08/P1-4）——P1-1 先以 `review_status=APPROVED` 作为可见性闸门，FR-08 再引入题单表。
- **Q-P1-02**：完成状态来源（`task_completion.problem_id` 与训练任务绑定），无完成记录时统计显示「未评估」。
- **Q-P1-03**：难度字典是否入库（当前 `problem.difficulty` 为自由文本 EASY/MEDIUM/HARD），P1-1 只做枚举校验不改字典表。

## 3. 验收与回写

每交付一个 WP：`mvn -f apps/api/pom.xml -B verify` 全绿 + `node scripts/check-permissions.mjs` 65/新增码五处同步 + 前端 `tsc --noEmit`/`vite build` + e2e；回写 PLAN/TRACEABILITY（§15 P1-1 对照）/AT-MATRIX/WORKLOG，并提交 `<type>(<scope>): <summary> [FR-xx]`。
## 4. 交付记录

### 4.1 P1-1 题库与检索（2026-11-30，review）

- **WP-P1-01 状态机与版本**：V11__p1_problem.sql 给 problem 增 review_status/reviewed_by/reviewed_at/review_comment/version_no/solution_url，新建 problem_version、problem_view；ProblemService.submit/review/versions/recordVersion（自审 403 SELF_REVIEW_DENIED，已发布修订必须带原因）；ProblemController 增 POST /{id}/submit、POST /{id}/review、GET /{id}/versions；ProblemReviewTest 4 例。
- **WP-P1-02 导入导出**：ProblemImportHandler（列 标题,来源,主算法编码,链接,难度,题面，行级错误可下载重传）；ImportService.KINDS 加 PROBLEM；GET /problems/export.csv（BOM、>5000 行 400、审计记录筛选与行数）；ProblemImportExportTest 4 例。
- **WP-P1-03 检索与视图**：GET /problems/search（分类/难度/来源/有题解/完成状态/关键词，非编辑者只见 APPROVED）、GET|POST /views、DELETE /views/{id}；ProblemSearchTest 4 例。
- **WP-P1-04 统计下钻**：GET /problems/stats、GET /problems/stats/persons（无训练数据 assessed=false 前端显示「未评估」）；ProblemStatsTest 4 例。
- **WP-P1-05 学习路线**：GET /algorithm-categories/{id}/route（前置 → 目标 → 直接后继，环在写入时拒绝，路线只读）；CategoryRouteTest 3 例。
- **WP-P1-06 前端与 e2e**：ProblemsPage（检索、保存视图、录入含题解链接、审核/版本/停用、统计与人员下钻）、CategoryPage（学习路线面板）；e2e/tests/p1-problem-library.spec.ts 2 例（FR-42 独立审核闸门、FR-44 检索+视图+FR-43 未评估+FR-39 路线）。
- **验证**：mvn -f apps/api/pom.xml -B verify → 155 测试全绿；
ode scripts/check-permissions.mjs → 65；tsc --noEmit 通过；vite build 51 → 55 modules 337.40 kB（gzip 96.06 kB）；e2e 全量 14 通过 / 4 skip。
- **待确认**：Q-P1-04 题解仅存链接（题解表属 FR-08）；Q-P1-05 题目导出未并入 export_job 异步导出中心；Q-P1-06 导入模板暂不含标签与次算法。
