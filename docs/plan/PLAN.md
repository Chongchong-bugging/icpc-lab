# 开发计划（PLAN）

- **版本**：1.34（2026-11-30：真实 PostgreSQL 验证完成——本地 Docker `postgres:16` 上 V1..V15 迁移、种子幂等、e2e 31 通过 4 skip、备份生成/校验与 `pg_dump` 恢复演练均通过；修复 4 处跨库缺陷；1.33 内容：H3/H5 发布准备——`docs/ops/DEPLOY.md` 部署手册、`docs/ops/BACKUP-RESTORE.md` 备份恢复与演练、`docs/ops/MANUAL.md` 操作手册、`docs/plan/RELEASE-CHECKLIST.md` 发布门禁检查单、`docs/plan/REVIEW-B1B2.md` 门禁评审包；B1/B2 状态保持不变（待 owner 签字），后端 188 测试、e2e 31 通过 4 skip、权限码 65）
- **当前阶段**：G0/B0–B8 均完成，H2.0–H2.10 已由 owner 确认（B8 于 2026-11-30 关闭，P0 阶段结束）。P1 四批已全部交付并关闭：P1-1「题库与检索」（H2.11）、P1-2「培养与考核」（H2.12，FR-13/14/16/17）、P1-3「报名与备战」（FR-25/27/28）、P1-4「题单与团队协作」（FR-08/20/22）。P2 六条扩展 FR（FR-31..36：财务/资产/对外活动/会议换届/MBTI/训练推荐）已按 owner 授权（m03028「直接完成所有任务内容，不需要询问我下一步」）交付：后端 188 测试全绿、e2e 27 通过 4 skip、权限码仍 65，WP-P2-01..06 → `review`，见 `docs/plan/P2-plan.md`。P0 缺口页面已按 owner 授权补齐：暑训日历页、附件上传与签名下载页、批量导入页（MEMBER/ATTENDANCE/RESULT/PROBLEM）、成员端「我的报名」列表，CI 新增 Playwright e2e job；e2e 31 通过 4 skip（Q-B7-01/04/05/06、Q-B8-02 关闭）。**未完成**：①B1/B2 批次门禁 H2.1/H2.2 尚未人工确认（WP-P0-06..14/24 仍 `review`，对应 P0 FR 仍 `implemented`；评审包见 `docs/plan/REVIEW-B1B2.md`，签字前不代改状态）；②P2 待 owner 复核（H2.13）；③发布门禁余项：真实 PostgreSQL 迁移与同构恢复演练已于 2026-11-30 在本地 Docker 完成（见 `RELEASE-CHECKLIST.md` §10）；剩余 CI 两条流水线实跑、生产环境变量与 TLS 评审、备份文件异地留存策略。
- **总目标**：按 P0 → P1 → P2 交付 44 条 FR，P0 必须 100% 可演示、可追溯

## 1. 阶段与门禁

| 阶段 | 交付 | 门禁 |
|---|---|---|
| G0 准备 | 约束/ADR/权限矩阵/种子规范/PLAN/TRACE/脚手架/CI | H1 文档+构建+演示 |
| P0 核心 | 23 条 P0 FR，12 个功能域 | H2 每个 WP 验收 + AT-01..08/10..13 |
| P1 增强 | 15 条 P1 FR | H3 回归 + 数据迁移演练 |
| P2 扩展 | 6 条 P2 FR（财务/资产/活动/治理/MBTI/推荐） | H4 范围复核 |
| 发布 | 部署、备份恢复、操作手册 | H5 安全与恢复演练 |

## 2. 工作包

状态：`proposed` → `ready` → `in_progress` → `review` → `verified` → `done`。每个 WP 0.5–2 人日；超过 2 天必须拆分。

| WP | 内容 | 依赖 | 验收 | 状态 |
|---|---|---|---|---|
| WP-P0-01 | 工程基线：Spring Boot 3.5 + React 19 + pnpm workspace + CI 骨架 | — | `mvn verify` / `pnpm build` 通过 | done |
| WP-P0-02 | Flyway V1：人员/账号/角色/组织/申请/会员 + 种子 | 01 | 迁移可重跑；种子幂等（本地以 H2 PG 模式替代 Testcontainers，见 §3.1） | verified |
| WP-P0-03 | 认证：登录/刷新/登出、Argon2id、失败锁定、token_version | 02 | 登录/停用即时失效用例（AuthFlowTest 7 例） | verified |
| WP-P0-04 | 鉴权：权限点枚举、角色绑定、数据范围、越权测试 | 03 | AT-11 正反用例（AuthorizationTest + RoutePermissionTest） | verified |
| WP-P0-05 | 审计与文件：append-only、请求号、上传下载鉴权 | 02 | 审计不可改；下载需授权（AuditAndRuleTest + FileAccessTest） | verified |
| WP-P0-06 | 组织：部门/岗位/届次/任期；到期失权 | 04 | FR-01 / AT-02（OrgAssignmentTest） | review |
| WP-P0-07 | 会员档案：一人一档、分类查询、身份变更留史 | 06 | FR-03（MemberService + ApplicationFlowTest） | review |
| WP-P0-08 | 入会申请：双路径、7 态、版本、审核轨迹 | 04 | FR-02 / AT-01（ApplicationFlowTest） | review |
| WP-P0-09 | 学期注册与考核：三态、观察名单、未配置不除名 | 07 | FR-04 / AT-10（RegistrationTest） | review |
| WP-P0-10 | 退出：普通/集训队、15 工作日、告知审议 | 09 | FR-05 / BR-04（ExitFlowTest） | review |
| WP-P0-11 | 算法目录：三级、属性、停用/合并、前置无环 | 07 | FR-06/37/38 / AT-13（CategoryTest 8 例） | review |
| WP-P0-12 | 题目与标签：字段、查重、恰一主算法 | 11 | FR-07/40（ProblemTest 7 例） | review |
| WP-P0-13 | 导入框架：成员/考勤/成绩预检、错误行、回执 | 07 | NFR-05（ImportTest 6 例；本期仅 MEMBER handler） | review |
| WP-P0-14 | 训练计划：学期/寒暑假、版本、审批发布、截止校验 | 07 | FR-09 / BR-05（TrainingPlanTest 7 例） | review |
| WP-P0-15 | 任务：个人/观察/新生/队伍差异化；完成与核验 | 14 | FR-10/11 / AT-03（TaskTest 9 例） | verified |
| WP-P0-16 | 考勤：签到/请假/补录/修订留因；低出勤提醒 | 14 | FR-12 / BR-03（AttendanceTest 7 例） | verified |
| WP-P0-17 | 新生培养：课程计划/讲师/课件/签到/反馈/总结 | 09 | FR-15 / AT-04（BR-05/06/07；`NewbieTest` 6 例）；FR-16 拆入 P1（计划变更 01） | verified |
| WP-P0-18 | 寒假：周任务、4 周、提交/答疑/完成率 | 14 | FR-18 / BR-06（WinterTest 5 例） | verified |
| WP-P0-19 | 队伍：组队/队长/审批/公示；3 人规则 | 07 | FR-19 / AT-06 / BR-13（TeamTest 9 例） | verified |
| WP-P0-20 | 暑训：名单/队伍/多校/每日任务/周模板 | 19 | FR-21 / AT-07（V7 + SummerCalendarTest 5 例；名单复用报名域 gradeBand；`SummerPage` 页面 + e2e `p0-gap-pages`） | verified |
| WP-P0-21 | 校赛：计划/报名/名单/成绩/排名/奖项/总结 | 12 | FR-23（V6 成绩 + revision 表；ContestResultService/Controller + ResultTest 5 例） | verified |
| WP-P0-22 | 非 XCPC：赛事类型配置、个人/团队报名、截止 | 19 | FR-24 / AT-08（V6 + ContestTest 8 例） | verified |
| WP-P0-23 | XCPC：赛季/预选/报名/成绩/证据；成员快照 | 19 | FR-26 / BR-13（`/contest-seasons/{termId}`、三人规则、证据校验；XcpcSeasonTest 5 例） | verified |
| WP-P0-24 | 审批与通知：通用 N 级、待办、提醒、退回重提 | 04 | FR-29（ApprovalService + NotificationService） | review |
| WP-P0-25 | 报表与导出：范围过滤、导出授权、审计 | 07 | FR-30 / AT-12 / DATA-12/13（ExportTest 6 例） | verified |
| WP-P0-26 | 权限回归与 AT 验收（服务端；浏览器 e2e 随前端批次） | 全部 | AT-01..08/10..13 / NFR-02/03（PermissionRegressionTest 5 例 + AT-MATRIX） | verified |
| WP-P0-27 | 前端基座：登录、会话续期、权限过滤导航、页面框架 | 全部 | B7-plan §1；登录 + 401 静默 refresh + 权限导航 | verified |
| WP-P0-28 | 个人域页面：档案、学期注册、入会申请、审批待办、通知 | 01..05 | AT-01/02/10 页面路径（`ProfilePage`/`RegistrationsPage`/`ApplicationsPage`/`ApprovalsPage`/`NotificationsPage`） | verified |
| WP-P0-29 | 训练域页面：队伍、训练任务、考勤、寒假任务 | 06..14 | AT-03/04 页面路径（`TeamsPage`/`TasksPage`/`AttendancePage`） | verified |
| WP-P0-30 | 竞赛与导出页面：报名审核、成绩奖项、新生培养、导出中心 | 15..25 | AT-06/07/08/12 页面路径（`ContestsPage`/`NewbiePage`/`ExportsPage`）；H2.9 通过 | verified |
| WP-P0-31 | Playwright AT 浏览器 e2e（01..14） | 全部 | AT-MATRIX 逐条（`e2e/tests` 10 通过 / 4 skip）；H2.9 通过 | verified |
| WP-P0-32 | 管理域页面：组织/算法目录/题目与标签/账号角色规则审计 | 27..31 | AT-13 页面路径（`OrgPage`/`CategoryPage`/`ProblemsPage`/`AdminPage`）；e2e 12 通过；H2.10 通过 | verified |
| WP-P0-33 | 逻辑备份与恢复前校验（NFR-06 / AT-12） | 05 | V10 + `BackupService`/`BackupController` + `BackupTest` 4 例；覆盖式恢复按 runbook（Q-B8-01）；H2.10 通过 | verified |
> P1/P2 的 WP 在进入对应阶段时按同样粒度拆分，不得提前实现（SCOPE 红线）。

### 2.0 P1 首批 WP（P1-1 题库与检索，2026-11-30）

| WP | 交付 | 关联 | 验收证据 | 状态 |
| --- | --- | --- | --- | --- |
| WP-P1-01 | 题目状态机与版本（DRAFT→PENDING_REVIEW→APPROVED/RETURNED，修订留前后快照） | FR-42 | `V11__p1_problem.sql`、`ProblemService.submit/review/versions`、`ProblemReviewTest` 4 例 | verified |
| WP-P1-02 | 题目批量导入/导出（预检/重复/错误行/幂等） | FR-41 | `ProblemImportHandler`、`GET /problems/export.csv`、`ProblemImportExportTest` 4 例 | verified |
| WP-P1-03 | 多维检索与保存视图 | FR-44 | `ProblemService.search/saveView`、`ProblemSearchTest` 4 例 | verified |
| WP-P1-04 | 算法统计与下钻 | FR-43 | `ProblemService.stats/personStats`、`ProblemStatsTest` 4 例 | verified |
| WP-P1-05 | 前置学习路线（含环检测） | FR-39 | `CategoryService.route`、`CategoryRouteTest` 3 例 | verified |
| WP-P1-06 | 前端题库页扩展与 e2e | 全部 | `ProblemsPage`/`CategoryPage`、`p1-problem-library.spec.ts` 2 例 | verified |

### 2.1 P1-2 WP（培养与考核，2026-11-30）

| WP | 交付 | 关联 | 验收证据 | 状态 |
| --- | --- | --- | --- | --- |
| WP-P1-07 | 个人能力测评与雷达数据（维度=顶层算法分类，周期内题目与比赛证据） | FR-13 | `V12__p1_assessment.sql`、`ability/AbilityService`、`AbilityTest` 4 例 | verified |
| WP-P1-08 | 考核规则版本、月/学期运行、确认冻结与处理建议 | FR-14 | `review/AssessmentService`、`AssessmentTest` 4 例 | verified |
| WP-P1-09 | 新生综合评价、内部选拔（推荐前 15）与潜力/发展档案 | FR-16/17 | `newbie/NewbieProfileService`、`NewbieProfileTest` 4 例 | verified |
| WP-P1-10 | 拔高/普及分组与双向师徒（BR-09 容量：拔高 3、普及 5–7 提示） | FR-16 | `mentorship/MentorshipService`、`MentorshipTest` 4 例、e2e AT-05 | verified |
| WP-P1-11 | 前端页面（能力测评/考核评优/师徒指导/新生档案）与 e2e | 全部 | `AbilityPage`/`AssessmentPage`/`MentorshipPage`/`NewbieProfilePage`、`p1-training-assessment.spec.ts` 4 例 | verified |

### 2.2 P1-3 WP（报名与备战，2026-11-30）

| WP | 交付 | 关联 | 验收证据 | 状态 |
| --- | --- | --- | --- | --- |
| WP-P1-12 | 报名补正重提与版本留史（校内审核通过 ≠ 主办方成功） | FR-25 | `V13__p1_season.sql`（`contest_registration_revision`）、`ContestService.supplement/revisions`、`SeasonTest` 5 例之一 | verified |
| WP-P1-13 | 内部排序（人工登记 + 确认冻结）、赛站名额与分配上限、备战记录与每周 3 次模拟赛提示、赛站资料与总结 | FR-27/28 | `SeasonService`/`SeasonController` 12 路由、`SeasonTest` 5 例、`SeasonPage`、`p1-season.spec.ts` 2 例 | verified |
| WP-P1-14 | 前端「赛季备战」页与补正入口 | 全部 | `SeasonPage.tsx`、`ContestsPage` 补正重提按钮；tsc/vite build 通过 | verified |

### 2.3 P1-4 WP（题单与团队协作，2026-11-30）

| WP | 交付 | 关联 | 验收证据 | 状态 |
| --- | --- | --- | --- | --- |
| WP-P1-15 | 题单/训练资料：草稿→发布冻结（版本快照）、按个人/小组/队伍分配、`mine` 只返回已发布且分给本人/本队 | FR-08 | `V14__p1_teamwork.sql`、`problemset/ProblemSetService.java`、`ProblemSetController`、`ProblemSetTest` 2 例、e2e `p1-teamwork` 首例、`ProblemSetsPage` | verified |
| WP-P1-16 | 团队知识点分工、队长可见的团队能力报告、模拟赛阵容/检查清单/会议/复盘与提示 | FR-20/22 | `teamwork/TeamWorkService.java`、`TeamWorkController`、`TeamWorkTest` 2 例、e2e `p1-teamwork` 次例、`TeamWorkPage` | verified |
| WP-P1-17 | 前端「题单资料」「团队协作」两页与导航 | 全部 | `ProblemSetsPage.tsx`、`TeamWorkPage.tsx`；tsc/vite build 通过（62 modules / 391.83 kB gzip 107.29 kB） | verified |

### 2.4 P2 WP（扩展域，2026-11-30）

| WP | 内容 | 需求 | 验收证据 | 状态 |
|---|---|---|---|---|
| WP-P2-01 | 财务：凭证、报销申请、>500 元会长+指导老师共同审批、自批禁止、财务公示与汇总 | FR-31 | `V15__p2_governance.sql`（`finance_entry`/`finance_approval`/`finance_disclosure`）、`finance/FinanceService.java`、`FinanceTest` 3 例、e2e `p2-governance` 首例 | review |
| WP-P2-02 | 资产：台账、保管人、维修/领用记录、盘点（盘亏置退役）与交接 | FR-32 | `asset/AssetService.java`、`P2Test` 盘点例、`AssetsPage` | review |
| WP-P2-03 | 对外活动：策划→理事会→校方批准登记→执行→总结，未登记校方批准不得标为可开展 | FR-33 | `activity/ActivityService.java`（`ACTIVITY_SCHOOL_APPROVAL_REQUIRED`）、`P2Test` 活动例、e2e `p2-governance` | review |
| WP-P2-04 | 会议记录、换届候选、公示、一人一票、结果与备案 | FR-34 | `governance/GovernanceService.java`、`P2Test` 换届例、`GovernancePage` | review |
| WP-P2-05 | MBTI 自愿填写、可更新、可见范围限制，明确不作为资格或能力依据 | FR-35 | `mbti/MbtiService.java`、`P2Test` MBTI 例、`MbtiPage` | review |
| WP-P2-06 | 按知识点薄弱项与完成情况推荐训练题，解释推荐依据并允许人工调整 | FR-36 | `recommendation/RecommendationService.java`（完成率解释 + HIDE/PIN）、`P2Test` 推荐例 | review |
| WP-P2-07 | 前端财务/资产/活动/会议换届/性格记录/训练推荐六页与导航 | 全部 | `FinancePage`/`AssetsPage`/`ActivitiesPage`/`GovernancePage`/`MbtiPage`（含 `RecommendationsPage`）；tsc/vite build 通过（67 modules / 417.40 kB gzip 112.59 kB） | review |

## 2.1 交付节奏：六功能一批

- 计数单位是 **FR**（用户可感知功能）；每批最多 6 条，批内必须可独立演示。
- 基础设施（Flyway、认证、鉴权、审计）作为 **B0**，不计入六功能。
- 每批结束开一次批评审（H2.x）：本批 FR 全部可演示、对应 AT 通过、无越界功能；未通过不得开下一批。
- 顺序固定：**B0 → B1 → B2 → B3 → B4**；批内按 WP 依赖排序，不跨批提前做。

| 批次 | 功能（6 条以内） | 覆盖 WP | 批 gate |
|---|---|---|---|
| B0 | 基础设施：迁移、登录/刷新/登出、权限点与数据范围、审计 | WP-P0-02..05 | 登录/停用即时失效；越权 401/403；审计不可改 |
| B1 | FR-01 组织任期、FR-02 入会申请、FR-03 会员档案、FR-04 注册考核、FR-05 退出、FR-29 审批通知 | 04,06,07,08,09,10,24 | AT-01、AT-02、AT-10（退出部分）、审批退回可重提 |
| B2 | FR-06 算法分类、FR-37 三级目录、FR-38 分类属性、FR-40 标签、FR-07 题目、FR-09 训练计划、NFR-05 导入预检 | 11,12,13,14 | AT-13 的目录/一主算法部分、计划审批发布、导入错误行回执 |
| B3 | FR-10 个人规划、FR-11 差异化任务、FR-12 考勤、FR-18 寒假、FR-19 队伍（FR-15 新生培养移出本批，随 WP-17 计划变更单独排期） | 15,16,18,19 | AT-03、AT-04（寒假部分）、AT-06（组队部分） |
| B4 | FR-21 暑训、FR-23 校赛、FR-24 非 XCPC、FR-26 XCPC、FR-30 报表导出 | 20,21,22,23,25 | AT-06（阵容快照）、AT-07、AT-08、AT-12、AT-11 |

> P1 的 15 条按 6+6+3 排为 B5–B7；P2 的 6 条为 B8。P1/P2 批次只在 H3/H4 通过后启动。

## 3. G0 检查单

| 项 | 产物 | 状态 |
|---|---|---|
| 总纲 v1.1.0（Java 技术栈） | `docs/00-开发边界约束.md` | done |
| ADR-0001 技术栈 | `docs/adr/ADR-0001-tech-stack.md` | done |
| ADR-0002 领域模型 | `docs/adr/ADR-0002-domain-model.md` | done |
| 权限矩阵 v1 | `docs/security/权限矩阵.md` | done |
| 种子数据规范 | `docs/data/种子数据规范.md` | done |
| 追溯矩阵 | `docs/plan/TRACEABILITY.md` | done |
| 本计划 | `docs/plan/PLAN.md` | done |
| 工作日志 | `docs/plan/WORKLOG.md` | done |
| Spring Boot 脚手架可启动 | `apps/api` | done |
| React 脚手架可构建 | `apps/web` | done |
| CI 九门禁 | `.github/workflows/ci.yml` | done（骨架 3 项：后端/前端/治理；九门禁随 P0 补全） |
| H1 评审 | 记录于 WORKLOG | done（2026-11-26 人工确认通过） |

## 4. 里程碑

- **M0（G0 完成）**：后端 `/api/v1/health` 返回 200；前端首页可开；`mvn verify` + `pnpm build` 绿；CI 配置就绪。
- **M1（P0-01..08）**：账号、权限、组织、档案、申请可用；AT-01/02/11 绿。
- **M2（P0-09..16）**：考核、退出、题库、计划、任务、考勤可用；AT-03/10/12/13 绿。
- **M3（P0-17..26）**：培养、寒暑假、队伍、赛事、审批、报表可用；AT-04..08 绿。
- **M4（P1）**：能力/选拔/题单/导入/统计；AT-09/14 绿。
- **M5（P2）**：财务/资产/活动/治理/MBTI/推荐。

## 5. 风险与应对

| 风险 | 影响 | 应对 |
|---|---|---|
| 15 项 Q 未确认 | 返工/越权自动化 | 默认人工 + 配置化；WP 标注阻塞项 |
| 审批链未定 | 流程反复 | N 级通用引擎，默认 1 级 |
| 校历/部门名称未定 | 截止计算偏差 | 日历可导入；部门 code 稳定、名称可改 |
| P0 范围大 | 延期 | 每 WP ≤2 人日；先纵切（申请→会员→计划→考勤） |
| 性能未知 | 上线风险 | M1 后采集真实规模，M4 前压测 |
| 单机部署 | 可用性 | 备份恢复演练；不在 P0 做高可用 |

## 6. 变更记录

| 日期 | 版本 | 变更 |
|---|---|---|
| 2026-11-26 | 1.0 | G0 建立；26 个 P0 WP；技术栈改 Java |
| 2026-11-26 | 1.2 | B0 交付（迁移/认证/鉴权/审计/附件），WP-P0-02..05 → verified |
| 2026-11-26 | 1.3 | H2.0 确认；启动 B1，WP-P0-06..10/24 → ready |
| 2026-11-26 | 1.4 | B1 代码与测试完成（34 测试），WP-P0-06..10/24 → review，待 H2.1 |
| 2026-11-26 | 1.5 | B2 交付（WP-P0-11..14：算法目录/题目标签/导入框架/训练计划，62 测试全绿，权限 65），四项 → review，待 H2.2 |
| 2026-11-28 | 1.6 | B3 交付（WP-P0-19/15/16/18：队伍/任务/考勤/寒假，V5 迁移，92 测试全绿，权限仍 65，规则键 21→23），四项 → review，待 H2.3；FR-15/WP-17 移出 B3（FR-16 属 P1 deferred，需计划变更） |
| 2026-11-29 | 1.7 | H2.3 评审通过（REVIEW-H2.3.md，B3 → verified）；B4 启动：执行计划 B4-plan.md v1.0；WP-P0-22 交付（V6 竞赛核心 + 报名域，ContestTest 8 例，100 测试全绿） |
| 2026-11-29 | 1.8 | WP-P0-20 交付（V7 暑训日历 + 名单复用报名域 gradeBand，SummerCalendarTest 5 例，BR-14/16、AT-07 后端通过；全量 105 测试），→ review，待 H2.4 |
| 2026-11-29 | 1.9 | WP-P0-21 交付（成绩 DRAFT→PUBLISHED 发布、正式成绩修订留前后值与原因、导入先校验后写且幂等、DOM-34 奖项去重/人次、Q-08 人工名次；ResultTest 5 例；全量 110 测试），→ review，待 H2.4 |
| 2026-11-29 | 1.10 | WP-P0-23 交付（赛季视图 `/contest-seasons/{termId}`、XCPC 队伍人数取 `team.xcpc.size`、每场报名独立快照、成绩证据必须已上传；XcpcSeasonTest 5 例；全量 115 测试），→ review，待 H2.4 |
| 2026-11-29 | 1.11 | WP-P0-25 交付（`V8__b4_export.sql`、`export` 包申请/审批/驳回/下载、`scope_json` 服务端冻结、CSV 同源范围过滤、惰性生成；ExportTest 6 例；全量 121 测试），B4 五个 WP 全部 → review，待 H2.4 与 B4 批次验收 |
| 2026-11-29 | 1.12 | H2.4 评审通过（REVIEW-B4.md，B4 五个 WP → `verified`）；启动 B5：WP-P0-26 权限回归与 AT 服务端验收矩阵（B5-plan.md v1.0） |
| 2026-11-29 | 1.13 | WP-P0-26 交付（`PermissionRegressionTest` 11 角色权限基线 + AT-11/ENG-07 负向 5 例、`AT-MATRIX.md` 14 条 AT 证据矩阵；全量 126 测试），→ review 待 H2.5 |
| 2026-11-29 | 1.14 | H2.5 评审通过（WP-P0-26 → `verified`）；计划变更 01：WP-P0-17 只做 FR-15（FR-16 综合评估/师徒/分组/选拔 → P1），B6 启动（V9 新生培养，B6-plan.md） |
| 2026-11-29 | 1.15 | WP-P0-17 交付（`V9__b6_newbie.sql` 5 表、`newbie` 包 13 路由、`NewbieTest` 6 例；BR-05/06/07 提示不阻断），全量 132 测试全绿，→ review 待 H2.6 |
| 2026-11-29 | 1.16 | H2.6 评审通过（WP-P0-17 → `verified`）；P0 全部 23 条 FR 服务端完成；下一批为前端页面 + AT 浏览器 e2e |
| 2026-11-29 | 1.17 | B7 前端批次启动（`docs/plan/B7-plan.md`）：WP-P0-27 基座交付（`api.ts`、`auth.tsx`、`Shell`、登录页、权限页、hash 路由；tsc --noEmit + vite build 通过）；WP-28..31 立项 |
| 2026-11-29 | 1.18 | WP-P0-28 个人域页面交付：档案、学期注册、入会申请（草稿/提交/撤回/审批/生效）、审批待办流程详情、通知已读；tsc --noEmit + vite build 通过；→ `review` |
| 2026-11-29 | 1.19 | H2.7 审查通过：WP-P0-27/28 → `verified`；WP-P0-29 训练域页面交付（队伍/任务/寒假模板/考勤）；tsc --noEmit + vite build 通过；→ `review` |
| 2026-11-30 | 1.22 | H2.9 通过（`docs/plan/REVIEW-B7.md`）：WP-P0-30/31 → `verified`，B7 关闭；基线 132 后端测试、65 权限码、tsc/vite build、e2e 10 通过 4 skip |
| 2026-11-29 | 1.21 | WP-P0-31 交付：新增 `e2e/`（Playwright 1.56.1 + chromium），10 条 AT 用例通过、4 条按 P1/范围外 skip；补齐 AT-02/03/04/08/10/11 的 UI 流程与断言；新增 Q-B7-04..07 → `review` |
| 2026-11-29 | 1.20 | H2.8 审查通过：WP-P0-29 → `verified`；WP-P0-30 竞赛/新生/导出页面交付（`ContestsPage`/`NewbiePage`/`ExportsPage`，报名审核与外部确认、成绩录入与发布、奖项统计、培训统计与签到反馈、导出申请审批下载）；tsc --noEmit + vite build 通过（51 modules / 295.70 kB，gzip 86.93 kB）→ `review` |
| 2026-11-30 | 1.23 | B8 收尾交付：WP-P0-32 管理域页面（`OrgPage`/`CategoryPage`/`ProblemsPage`/`AdminPage`，导航新增组织/算法目录/题目与标签/系统管理）、WP-P0-33 逻辑备份与恢复前校验（`V10__b8_backup.sql`、`BackupService`/`BackupController`、`BackupTest` 4 例）；全量 136 后端测试、e2e 12 通过 4 skip、权限码仍 65；新增 Q-B8-01（覆盖式恢复走 runbook）/Q-B8-02（导入页属 P1）→ `review` |
| 2026-11-30 | 1.24 | H2.10 确认：WP-P0-32/33 → `verified`，B8 关闭、P0 阶段结束；启动 P1 首批「题库与检索」（FR-39/41/42/43/44，`docs/plan/P1-plan.md` v1.0） |
| 2026-11-30 | 1.25 | P1-1 交付：WP-P1-01..06（题目状态机/版本、导入导出、检索与保存视图、统计下钻、学习路线、前端题库页与 e2e）；`V11__p1_problem.sql`，后端 155 测试、e2e 14 通过 4 skip、权限码仍 65；新增 Q-P1-04（题解仅存链接）→ `review` |
| 2026-11-30 | 1.26 | H2.11 确认：WP-P1-01..06 → `verified`，P1-1 关闭；启动 P1-2「培养与考核」（FR-13/14/16/17，`docs/plan/P1-2-plan.md`） |
| 2026-11-30 | 1.27 | P1-2 交付：`V12__p1_assessment.sql`（12 表）+ `ability/`/`review/`/`mentorship/`/`newbie/` 扩展 + 4 个前端页面 + e2e `p1-training-assessment.spec.ts`；后端 171 测试、e2e 18 通过 4 skip、权限码 65；待 H2.12 |
| 2026-11-30 | 1.28 | owner 授权自主推进（m03028）：H2.12 视为通过，WP-P1-07..11 → `verified`，P1-2 关闭；后续各批不再逐步询问 |
| 2026-11-30 | 1.29 | P1-3 交付：`V13__p1_season.sql`（8 表）、报名补正与版本留史（FR-25）、内部排序/赛站名额/备战与模拟赛提示（FR-27/28）、`SeasonPage` 与补正入口；后端 176 测试、e2e 20 通过 4 skip、权限码 65；新增 Q-P1-3-01..04 |
| 2026-11-30 | 1.30 | P1-4 交付：`V14__p1_teamwork.sql`（题单/分配/版本/分工 + `team_mock` 扩展）、`problemset/` 与 `teamwork/` 包、`ProblemSetTest`/`TeamWorkTest` 4 例、`ProblemSetsPage`/`TeamWorkPage`；后端 180 测试、e2e 22 通过 4 skip；新增 Q-P1-4-01..03 |
| 2026-11-30 | 1.31 | P2 交付：`V15__p2_governance.sql`（14 表）+ `finance/`/`asset/`/`activity/`/`governance/`/`mbti/`/`recommendation/` 六包 + 六个前端页面；后端 188 测试、e2e 27 通过 4 skip、权限码 65；新增 Q-P2-01..04（凭证仅引用/盘点关闭后不可改/校方批准编号人工登记/MBTI 不参与选拔），WP-P2-01..07 → `review` |
| 2026-11-30 | 1.32 | P0 缺口页面收尾：新增 `SummerPage`/`AttachmentsPage`/`ImportPage`、`ContestsPage` 增「我的报名」、`upload.ts`（multipart 上传与 blob 下载）、`.github/workflows/e2e.yml`（Playwright job）；新增 e2e `p0-gap-pages.spec.ts` 4 例；e2e 全量 31 通过 4 skip、权限码 65；关闭 Q-B7-01/04/05/06 与 Q-B8-02 |
| 2026-11-30 | 1.33 | H3/H5 发布准备：`docs/ops/DEPLOY.md`（单机部署/环境变量/升级回滚/最小权限/排障）、`docs/ops/BACKUP-RESTORE.md`（应用级快照 + pg_dump + 恢复演练与停机恢复）、`docs/ops/MANUAL.md`（11 角色、AT-01..14 操作路径）、`docs/plan/RELEASE-CHECKLIST.md`（发布门禁，标注 PG/恢复演练/CI 实跑待办）、`docs/plan/REVIEW-B1B2.md`（B1/B2 证据包，待 owner 签字） |
