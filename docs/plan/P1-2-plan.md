# P1-2 计划（培养与考核：FR-13 / FR-14 / FR-16 / FR-17）

- **版本**：v1.1（2026-11-30 交付：WP-P1-07..11 全部 `review`，待 H2.12；后端 171 测试、e2e 18 通过 4 skip、权限码仍 65）
- **红线**：Plan-Execute；阈值只提示/人工待办，不自动处罚或自动选拔；正式考核结果必须由有权人员确认；历史不可改写（规则版本、评价、指导记录只追加或留快照）；权限服务端校验；不新增权限码（复用 `member:assess`/`plan:write`/`report:read`/`problem:read`/`profile:read:self`）。
- **依赖**：P1-1 题库（维度=顶层算法分类、完成题数）、B3 训练/考勤/队伍、B4 竞赛与成绩、B6 新生培训、B5 权限回归。

## 1. 需求与验收（摘自需求规格 §1/§2/§3）

| FR | 要求 | 验收依据 |
| --- | --- | --- |
| FR-13 | 个人能力测评及多边形能力报告，展示证据与评估周期 | 每维可追溯题目/比赛/人工评价；缺数据标「未评估」 |
| FR-14 | 月度及学期考核、评优建议、未达标提醒与处理建议 | 可查原始数据与规则版本；正式结果由有权人员确认 |
| FR-16 | 新生综合评价、拔高与普及分组、双向师徒选择及指导记录 | 拔高师傅带徒 >3 时阻止确认（AT-05）；普及组偏离 5–7 提示（BR-09）；BR-08 约 15 名允许说明调整原因 |
| FR-17 | 新生内部选拔赛、潜力档案、进阶推荐与非竞赛发展记录 | 关联平时表现与比赛成绩；支持开发部/办公室评价 |

## 2. 表结构（V12__p1_assessment.sql）

1. `ability_assessment(id, person_id, term_id, period_start, period_end, method AUTO/MANUAL/MIXED, status DRAFT/CONFIRMED, score_count, overall numeric(5,2), confirmed_by, confirmed_at, note, created_by/updated_by, timestamps; uq(person_id, term_id, period_start); ck 状态/周期)`
2. `ability_score(id, assessment_id, dimension_id → algorithm_category(stage=1), score numeric(5,2) null, level WEAK/NORMAL/STRONG null, problems_done int, contest_best int null, manual_score numeric(5,2) null, evidence text; uq(assessment_id, dimension_id); score/level 同空同非空)` —— `score is null` 即「未评估」（F-13 验收口径）
3. `assessment_rule(id, term_id, name, version int, rule_json text, status DRAFT/PUBLISHED/ARCHIVED, published_by, published_at, created_by/updated_by, timestamps; uq(term_id, name, version))` —— 规则版本只追加，发布后不可改（改则新版本）
4. `assessment_run(id, rule_id, semester_id, period_type MONTHLY/SEMESTER, period_start, period_end, status DRAFT/CONFIRMED, generated_by, generated_at, confirmed_by, confirmed_at, note, timestamps; uq(rule_id, semester_id, period_type, period_start))`
5. `assessment_result(id, run_id, person_id, raw_json text, score numeric(5,2), level EXCELLENT/GOOD/QUALIFIED/OBSERVING/FAILED, suggestion varchar(500), tasks_done int, tasks_total int, attendance_rate numeric(5,2), contest_points numeric(5,2); uq(run_id, person_id))`
6. `newbie_evaluation(id, person_id, term_id, potential_level HIGH/NORMAL/LOW, comment varchar(500), evaluator_person_id, evaluator_department, created_at; uq(person_id, term_id, evaluator_person_id))` —— 综合评价（多评价并存取最新）
7. `newbie_selection(id, term_id, name, held_on date, ranking_json text, created_by, timestamps; uq(term_id, name))` + `newbie_selection_entry(id, selection_id, person_id, rank_no int, score numeric(5,2), selected bool, note; uq(selection_id, person_id))` —— 内部选拔赛
8. `mentor_group(id, term_id, kind BIAOGAO/PUJI, name, mentor_person_id, capacity int, status DRAFT/CONFIRMED, note, created_by/updated_by, timestamps; uq(term_id, name); ck kind/capacity>0)`
9. `mentor_assignment(id, group_id, mentee_person_id, status PENDING/ACCEPTED/DECLINED/CONFIRMED/CANCELLED, requested_by, requested_at, responded_at, decided_by, decided_at, note; uq(group_id, mentee_person_id))`
10. `mentor_log(id, assignment_id, occurred_on date, kind TASK/MENTORING/REVIEW/OTHER, content text, created_by, created_at)` —— 指导记录只追加
11. `development_record(id, person_id, term_id, department varchar(64), category varchar(32), content varchar(500), record_date date, created_by, created_at)` —— 非竞赛发展记录（开发部/办公室）

## 3. 接口

### 3.1 能力测评（FR-13）
- `GET /api/v1/ability/me?termId=`（`profile:read:self`）→ `AbilityView{personId,termId,periodStart,periodEnd,method,status,overall,assessedCount,dimensions:[{dimensionId,code,name,score,level,problemsDone,contestBest,manualScore,evidence}]}`
- `GET /api/v1/ability/persons/{personId}?termId=`（`report:read` + `scopeGuard.assertCanAccessPerson`）
- `POST /api/v1/ability/assessments`（`member:assess`）body `{personId,termId,periodStart,periodEnd,method?}` → 计算并落库（AUTO）。
- `PUT /api/v1/ability/assessments/{id}/scores/{dimensionId}`（`member:assess`）body `{manualScore,note}` —— 人工评价；有 manualScore 用人工，否则 AUTO。
- `POST /api/v1/ability/assessments/{id}/confirm`（`member:assess`）—— 确认后 `CONFIRMED` 且不可再改分数（改须新建下一次测评）。

### 3.2 考核（FR-14）
- `GET /rules`/`POST /rules`/`POST /rules/{id}/publish`（`rule:read` / `rule:write`；发布后只读）
- `POST /assessment-runs`（`member:assess`）`{ruleId,semesterId,periodType,periodStart,periodEnd}` → 生成 `DRAFT` 结果（含原始指标与建议，**不自动处罚**）
- `GET /assessment-runs/{id}`、`GET /assessment-runs?semesterId=`
- `POST /assessment-runs/{id}/results/{personId}/suggestion`（`member:assess`）人工补建议
- `POST /assessment-runs/{id}/confirm`（`member:assess`）→ `CONFIRMED`，之后只读（历史不可改写）

### 3.3 新生评价/选拔/潜力（FR-16/17）
- `POST /newbie-evaluations`（`member:assess`）、`GET /newbie-evaluations/persons/{personId}?termId=`
- `POST /newbie-selections`（`member:assess`）含 entries；`GET /newbie-selections?termId=`、`GET /newbie-selections/{id}`
- `GET /potential/{personId}?termId=`（`report:read`）→ 潜力档案聚合：能力 overall、培训统计（`NewbieService.stats` 口径）、选拔表现、综合评价、非竞赛发展记录、进阶推荐（`HIGH` 且 overall ≥ 阈值且选拔入选 → 建议进拔高，仅建议）
- `POST /development-records`（`plan:write`）、`GET /development-records?personId=&termId=`

### 3.4 师徒（FR-16 / BR-08/09 / AT-05）
- `POST /mentor-groups`（`plan:write`）`{termId,kind,name,mentorPersonId,capacity,note}`；拔高 capacity 默认 3 且 >3 → 400 `MENTOR_CAPACITY_INVALID`；普及 capacity 默认 6
- `GET /mentor-groups?termId=&kind=`
- `POST /mentor-groups/{id}/assignments`（`plan:write` 或本人 `plan:read`？——新生自荐走 `/mentorship/requests`）
- `POST /mentorship/requests`（`profile:read:self`）`{groupId,note}` → `PENDING`
- `POST /mentor-assignments/{id}/respond`（`plan:write`）`{accept:bool,note}`：拔高已确认 ≥ capacity → 409 `MENTOR_CAPACITY_EXCEEDED`（AT-05 文案「拔高师傅带徒上限 3 人」）；普及人数 <5 或 >7 → 200 + `warnings`（BR-09 只提示）
- `POST /mentor-assignments/{id}/confirm`（`member:assess`）
- `POST /mentor-assignments/{id}/logs`（`plan:write`）、`GET /mentor-assignments/{id}/logs`
- `POST /mentor-groups/{id}/newbie-batch`（`plan:write`）`{personIds,reason}` —— BR-08 批量进拔高组：人数偏离 15 → 响应 `warnings`（不阻断，负责人说明原因）

## 4. 规则与默认口径（Q-P1-2-01..05，待 H2.12 确认）

- **Q-P1-2-01** 能力维度=顶层算法分类（`stage=1`），不新增维度字典；后续若需“比赛表现/协作”维度，以 `ability_dimension` 表扩展（P2）。
- **Q-P1-2-02** AUTO 分数：`score = min(100, 20 * sqrt(problemsDone) + contestBonus)`，`contestBonus = 10`（有 CONFIRMED 成绩且 rank ≤ 3）；无任何数据 → `score=null` 即「未评估」；人工分优先于 AUTO。
- **Q-P1-2-03** 考核规则 JSON 字段：`weights{attendance,tasks,contest}`、`thresholds{excellent,good,qualified}`、`observingBelow`；规则发布后不可改（改则新版本）。
- **Q-P1-2-04** 未达标处理只生成「处理建议」文本（如「建议安排补训」），不自动降级/处罚；`level=OBSERVING/FAILED` 也不写 membership。
- **Q-P1-2-05** BR-08「约 15 名」按「12–18 名」判断偏离并返回 `warnings`；拔高师傅容量固定 3（BR-09 阻止），普及 5–7 提示。

## 5. WP 拆分与验收

| WP | 范围 | 验收 |
| --- | --- | --- |
| WP-P1-07 | 能力测评与多边形数据（FR-13） | 维度=10 个顶层分类；无数据 score=null；题目/比赛/人工三类证据可追溯；确认后不可改 |
| WP-P1-08 | 考核规则版本与月/学期考核（FR-14） | 规则发布后只读；运行生成原始指标+建议不处罚；确认后只读；可查规则版本 |
| WP-P1-09 | 新生综合评价/选拔/潜力档案（FR-16/17） | 开发部/办公室可评价；潜力档案聚合能力+培训+选拔+发展记录；推荐仅建议 |
| WP-P1-10 | 拔高/普及分组与双向师徒（FR-16/BR-08/09/AT-05） | 4 名拔高徒弟 409 阻止；普及 5–7 外提示；指导记录只追加 |
| WP-P1-11 | 前端页面 + e2e | 能力雷达（SVG 多边形）、考核、师徒、潜力档案页面；e2e 覆盖 AT-05 阻止与 BR-09 提示 |

## 6. 回写

交付后：PLAN v1.27、TRACEABILITY（FR-13/14/16/17 + BR-08/09 + AT-05）、AT-MATRIX（AT-05 服务端+e2e）、WORKLOG、P1-2-plan v1.1

## 7. 交付记录（2026-11-30）

- 后端：`V12__p1_assessment.sql`（12 表）；`ability/`（能力测评，维度=顶层分类，自动分 `20*sqrt(题数)+比赛奖励`，人工分优先、确认冻结）、`review/`（考核规则 JSON 校验/版本发布只读/运行生成结果/确认冻结）、`mentorship/`（分组容量：拔高 3、普及 5–7 仅提示；双向选择与指导记录）、`newbie/` 扩展（潜力评价、内部选拔推荐前 15、发展记录）。
- 测试：`AbilityTest` 4、`AssessmentTest` 4、`MentorshipTest` 4、`NewbieProfileTest` 4；全量 `mvn -f apps/api/pom.xml -B verify` → 171 全绿。
- 前端：`AbilityPage`/`AssessmentPage`/`MentorshipPage`/`NewbieProfilePage` + Shell 导航 4 项 + App 路由；`tsc --noEmit` 通过、`vite build` 59 modules / 370.20 kB（gzip 103.10 kB）。
- e2e：新增 `e2e/tests/p1-training-assessment.spec.ts` 4 例（能力 PREVIEW、考核规则只读+运行确认、AT-05 第 4 名 409、选拔推荐 15 人）；全量 18 passed / 4 skipped。
- 已知偏差：Q-P1-2-01..06 见 §4 与 TRACEABILITY §16；能力雷达为表格+条状（页面已含维度条），SVG 多边形待前端批次细化。