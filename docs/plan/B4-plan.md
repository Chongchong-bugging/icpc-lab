# B4 执行计划：竞赛 / 报名 / 暑训 / 报表导出（P0 收口）

- 版本：v1.5（2026-11-29；WP-P0-22、WP-P0-20、WP-P0-21、WP-P0-23、WP-P0-25 全部已交付，待 H2.4）
- 前置：H2.3 评审通过（`docs/plan/REVIEW-H2.3.md`），B3 转 `verified`
- 覆盖需求：FR-21、FR-23、FR-24、FR-26、FR-30；BR-13、BR-14、BR-15、BR-16；AT-06（服务端部分）、AT-07、AT-08、AT-12
- 覆盖工作包：WP-P0-20 暑训、WP-P0-21 校赛、WP-P0-22 非 XCPC 报名、WP-P0-23 XCPC 赛季与预选赛、WP-P0-25 统计与导出
- 约束：`docs/00-开发边界约束.md` §2/§3、DATA-04（字典入库）、DATA-12（导出审计与异步）、TECH-11（范围过滤进 SQL）、DOM-28/34/36、BR-17 仅 P1

## 1. 策略：先共享核心，后按赛事差异化

五条 FR 共用同一套「赛事配置 → 报名 → 校内审核 → 外部确认 → 名单/成绩」骨架，差异只在：

| 赛事 | 报名主体 | 资格与字段 | 成绩来源 |
| --- | --- | --- | --- |
| 校赛（FR-23） | 个人（可含队） | 学号/年级/学院；批次 | 导入成绩 → 排名 → 奖项 → 修订留依据 |
| 非 XCPC（FR-24） | 个人或团队（按赛事配置） | 蓝桥杯/码蹄杯/天梯赛/百度之星/武汉高校各自字段与资格 | 仅登记外部结果 + 证据 |
| XCPC 赛季（FR-26） | 团队（3 人，BR-13） | 同赛季多场网络预选赛；当场成员快照 | 外部成绩 + 证据，排序按 Q-08 人工登记 |
| 暑训（FR-21） | 个人（按年级分队） | 春期末名单、队伍、多校报名 | 不评成绩，产出训练/分享/补题/活动/休息日历 |

因此 **V6 一次性建竞赛域核心表**，`contest` 包先实现 WP-P0-22（最简单、验收 AT-08 最直接），WP-21/23 复用同一服务，只增加批次、成绩、快照视图与导入。

## 2. 数据模型（V6 `V6__b4_contest.sql`）

| 表 | 关键列 | 口径 |
| --- | --- | --- |
| `contest_type` | `code`、`name`、`active` | DATA-04 字典：`LANQIAO`、`MATI`、`TIANTI`、`BAIDU`、`WUHAN_OTHER`、`SCHOOL`、`XCPC_NETWORK`；可停用不可删 |
| `contest` | `season_term_id`、`contest_type_id`、`name`、`registration_mode(PERSON/TEAM)`、`batch`、`registration_open_at/close_at`、`fields_json`、`eligibility_json`、`status(DRAFT/OPEN/CLOSED/ARCHIVED)`、`external_organizer` | 报名字段与资格配置化，禁止写死在前端；状态决定能否报名 |
| `contest_registration` | `contest_id`、`subject_type(PERSON/TEAM)`、`subject_key`、`person_id`、`team_id`、`status(SUBMITTED/PENDING_EXTERNAL/CONFIRMED/REJECTED/WITHDRAWN)`、`form_json`、`version_no`、`reviewed_at/by`、`external_confirmed_at/by`、`note` | `unique(contest_id, subject_key)`；DOM-28：校内通过后是 `PENDING_EXTERNAL`，**不存在**「报名成功」中间语义 |
| `contest_registration_member` | `registration_id`、`version_no`、`person_id`、`person_name`、`grade`、`snapshot_at` | DOM-15：提交瞬间快照，之后调队不改写；重提只追加新版本 |
| `contest_result` | `contest_id`、`registration_id`、`rank_no`、`score`、`award`、`award_level`、`evidence_file_id`、`revision`、`status(DRAFT/PUBLISHED)` | DOM-34：团队奖项按奖项去重，成员另列人次；Q-08 未定 → `rank_no` 人工登记 |
| `contest_result_revision` | `result_id`、`revision_no`、`before_json`、`after_json`、`reason`、`changed_by` | DOM-14：修订留原因与前后值，原记录不改写 |

`V7__b4_summer.sql`（WP-20）：`summer_calendar(id, term_id, name, start_date, end_date, template_kind, published_at, active)`、`summer_calendar_day(id, calendar_id, day, kind(TRAINING/SHARING/MAKEUP/ACTIVITY/REST), title, note, changed_reason)`；BR-14 周一至周六训练、周日 REST，周六下午 ACTIVITY；BR-16 起止人工确认，不预置 9 月。
`V8__b4_export.sql`（WP-25）：`export_job(id, dataset, filters_json, format, status(QUEUED/RUNNING/DONE/FAILED), request_id, row_count, file_path, requested_by, approved_by, created_at, finished_at)`。

## 3. 接口（`/api/v1`）

| 方法/路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /contest-types` | `contest:read` | 字典（DATA-04） |
| `GET /contests?termId&status&page&size` | `contest:read` | 分页；非 GLOBAL 只读本队/本人相关 |
| `GET /contests/{id}` | `contest:read` | 含字段与资格配置 |
| `POST /contests`、`PUT /contests/{id}` | `contest:write` | 建/改配置与状态；改状态写审计 |
| `POST /contests/{id}/registrations` | `registration:create` | 本人报名；指定他人需 GLOBAL；团队报名须队长（`team_member.role=CAPTAIN`） |
| `GET /registrations/mine` | `registration:create` | 自己的报名（本人/所属队） |
| `GET /contests/{id}/registrations?status` | `registration:review` | 审核视角，非 GLOBAL 注入数据范围 SQL（TECH-11） |
| `POST /registrations/{id}/review` | `registration:review` | `APPROVE`→`PENDING_EXTERNAL`，`REJECT`→`REJECTED`；禁自批（I-07） |
| `POST /registrations/{id}/external-confirm` | `registration:review` | 主办方回执确认 → `CONFIRMED`；无回执不得推进（DOM-28） |
| `POST /registrations/{id}/withdraw` | `registration:create` | 本人/本队队长或 GLOBAL；`SUBMITTED/PENDING_EXTERNAL` → `WITHDRAWN` |
| `GET /contests/{id}/registration-stats` | `registration:review` | DOM-36：按状态分列 + 队数/人数 |
| `GET /contests/{id}/results`、`POST .../results`、`PUT /results/{id}`、`POST /results/{id}/revise` | `result:write` / `result:verify` | 成绩登记、发布、修订（WP-21/23） |
| `POST /exports`、`GET /exports`、`POST /exports/{id}/approve`、`GET /exports/{id}/download` | `export:request/approve/download` | DATA-12/13：筛选条件、行数、异步任务、审计 |

错误码（新增）：`CONTEST_NOT_FOUND`、`CONTEST_STATUS_INVALID`、`REGISTRATION_CLOSED`、`REGISTRATION_MODE_INVALID`、`REGISTRATION_EXISTS`、`REGISTRATION_ELIGIBILITY_FAILED`、`REGISTRATION_STATUS_INVALID`、`REGISTRATION_NOT_CAPTAIN`、`RESULT_REVISION_REASON_REQUIRED`、`EXPORT_FILTER_INVALID`。

## 4. 分批与验收

### WP-P0-22 非 XCPC 报名（✅ 已交付 2026-11-29，`review`）
- 实现：V6 全部表 + `contest` 包（`ContestService`/`ContestController`，JdbcTemplate 直写，模式对齐 `TeamService`）+ 种子赛事类型 + `ContestTest`。
- 验收：`AT-08` 校内通过 → `PENDING_EXTERNAL`，外部确认后才 `CONFIRMED`；配置化字段/截止/批次；团队报名写 `contest_registration_member` 快照（DOM-15）；重复报名 409；资格不符 409；撤回与 DOM-36 统计；`mvn verify` 全绿。
- 交付记录：`V6__b4_contest.sql`（6 表）、`SeedRunner.seedContestTypes()`（7 类型）、`contest/ContestService.java` + `ContestController.java`（13 路由）、`ContestTest` 8 例；全量 100 测试全绿、权限码 65、二次种子幂等。

### WP-P0-20 暑训（✅ 已交付 2026-11-29，`review`）
- 名单：复用 `contest`（`contest_type=SCHOOL` 的暑训批次）或独立 `summer_list`？决定：复用报名域，`contest.batch=SUMMER`、`registration_mode=PERSON`，资格 `gradeBand=NEWBIE/HIGH`（混合年级待 Q-B3 确认前只允许单档）。
- 日历：`V7` 表 + `SummerCalendarService`；模板按 BR-14 生成六训一休+周六活动，临时变更必须 `changed_reason`；发布动作与生成分离。
- 验收：高年级/新生两队分别按规则报名（AT-07）；日历展示训练/分享/补题/活动/休息；起止日期人工确认（不预置 9 月）。
- 交付记录：`V7__b4_summer.sql`（summer_calendar/summer_calendar_day/summer_calendar_change）、`summer/SummerCalendarService.java` + `SummerCalendarController.java`（6 路由）、`ContestService` 增 `gradeBand` 资格；`SummerCalendarTest` 5 例；全量 105 测试全绿、权限码 65、二次种子幂等。

### WP-P0-21 校赛（✅ 已交付 2026-11-29，`review`）
- 在 `contest` 加 `SCHOOL` 类型实例：计划 → 报名 → 审核 → 名单导出 → 成绩导入 → 排名 → 奖项 → 总结；成绩修订走 `contest_result_revision`。
- 实现：成绩先 `DRAFT`，`result:verify` 发布为 `PUBLISHED`；正式成绩再改必须给原因，`revision_no+1` 并追加快照（DOM-14）；导入先逐行校验、有错误整批不写（NFR-05），相同内容重复导入计 `unchanged` 不产生修订；奖项统计团队奖按奖项计 1 项、人员另算人次（DOM-34）；排名人工登记（Q-08）。
- 接口：`GET/POST /api/v1/contests/{id}/results`、`POST .../results/import`、`POST .../results/publish`、`GET .../results/awards`、`GET .../results/{resultId}/revisions`。
- 验收状态：成绩导入幂等、奖项去重 + 人次分列（DOM-34）已由 `ResultTest` 覆盖；名单导出依赖 WP-P0-25（`export_job`，DATA-12/13）；校赛总结/公告暂未建表（Q-B4-09）。
- 交付记录：`contest/ContestResultService.java` + `contest/ContestResultController.java`（6 路由）、`ResultTest` 5 例；全量 110 测试全绿、权限码 65、二次种子幂等。

### WP-P0-23 XCPC 赛季与网络预选赛（✅ 已交付 2026-11-29，`review`）
- 赛季 = `term`，多场 `contest_type=XCPC_NETWORK` 实例；团队报名人数取 `rule_config.team.xcpc.size`（BLOCK，默认 3；非 BLOCK 不阻断），快照含当场名单。
- Q-08 未定：只提供 `rank_no`/`score` 人工录入与依据字段，不做自动排序/交叉排序。
- 实现：`GET /api/v1/contest-seasons/{termId}` 汇总同赛季每场赛事（类型、状态、报名数、待外部确认数、成绩数）与 `xcpcRoundCount`、`teamSize`；`ContestService.checkTeamEligibility` 对 `XCPC_NETWORK` 默认按规则校验人数；成绩登记校验 `evidence_file_id` 指向已上传 `file_object`（不存在 400 `EVIDENCE_FILE_NOT_FOUND`）；快照按每次报名版本独立写入，调队不改写旧版本（DOM-15）。
- 验收状态：同赛季多场预选、每场独立快照、成绩 + 证据、修订留史均由 `XcpcSeasonTest` 覆盖；AT-06 前端展示待前端批次。
- 交付记录：`ContestService` 增 `season()`/`xcpcRequiredSize()`、`ContestController` 增赛季路由、`ContestResultService.assertEvidence()`；`XcpcSeasonTest` 5 例；全量 115 测试全绿、权限码 65、二次种子幂等。

### WP-P0-25 统计与导出（FR-30 / AT-12 / DATA-12/13）——✅ 已交付 2026-11-29，review
- `report` 包：数据集 `members|teams|attendance|results`，全部先 SQL 过滤再导出（TECH-11）；导出申请 → 审批（`export:approve`，申请人不得自批）→ 惰性生成 → 下载（`export:download` 单独授权）→ 审计含筛选条件/行数。
- 验收：AT-12 修订考勤、导入成绩、导出名单三条链路日志与回执完整；分页查询与导出结果同源同权限。
- 实现：`V8__b4_export.sql`（`export_job`：状态 PENDING/APPROVED/REJECTED/COMPLETED/FAILED、`scope_json` 冻结范围、`file_id` 指向生成文件、行数/错误/时间戳）；`export/ExportService.java` + `export/ExportController.java`（catalog/申请/我的/审批/驳回/下载 8 路由）；`FileService.storeGenerated()` 生成 CSV 并落 `file_object`；CSV 带 BOM、CRLF、转义，按 `scope_json` 决定是否追加 `scopeClause()`（GLOBAL 不加，SELF 按 `personId` 过滤）。
- 交付记录：`export` 包 2 类、`V8__b4_export.sql`、`ExportTest` 6 例；全量 121 测试全绿、权限码 65、二次种子幂等。仅支持 CSV（Q-B4-14），惰性生成（Q-B4-13）。

## 5. 门禁与回写

- B4 每个 WP 完成 → `review`；B4 整体 gate：AT-06 服务端、AT-07、AT-08、AT-12、AT-11，`mvn verify` 全绿、`node scripts/check-permissions.mjs` 65（如增码则同步五处）。五个 WP 全部交付后已产出 `docs/plan/REVIEW-B4.md`（13 条门禁逐条证据），待 H2.4 人工确认。
- 回写：PLAN（WP 状态 + v1.7/v1.8）、TRACEABILITY（FR-21/23/24/26/30、BR-14/15/16、AT-07/08/12、DOM-28/34/36、DATA-12/13、TECH-11、§10 B4 对照）、WORKLOG、HANDOFF-B4。

## 6. 待确认（登记为 Q-B4-xx，不阻断编码，取安全默认）

| 编号 | 问题 | 默认 |
| --- | --- | --- |
| Q-B4-01 | 赛事类型最终清单与外部名称 | 先用 DATA-04 七类种子，可停用 |
| Q-B4-02 | 暑训名单是否对外公示 | 沿用 Q-B3-01：只队内/名单可见，不公开 |
| Q-B4-03 | 校赛同分排名与成绩小数位 | 人工录入 `rank_no`，同分并列，不自动折算 |
| Q-B4-04 | 导出异步载体（本地目录 vs 对象存储） | 本地 `export-dir` + 数据库状态，接口不变 |
| Q-B4-05 | XCPC 报名资格（是否需在册满一学期） | 仅要求会员在册 + 3 人规则，其余人工审核 |

## 7. 风险

- `contest` 表宽而杂（五种赛事共用）：用 `fields_json/eligibility_json` 承担差异，服务端只解析白名单键，禁止执行任意表达式。
- 导出同步实现会拖垮请求线程：即使本地也走 `QUEUED` 状态 + 后台线程，测试用 `DONE` 轮询。
- 成绩导入：CSV 编码/列序问题 → 只接受表头映射，未知列报错不静默跳过。