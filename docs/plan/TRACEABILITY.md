# 需求追溯矩阵（TRACEABILITY）

- **版本**：1.4（B3 队伍/任务/考勤/寒假回写，2026-11-28）
- **权威来源**：《需求规格说明书》FR-01..44、BR-01..21、NFR-01..08、AT-01..14
- **维护规则**：每个 WP 合并前更新本表；`状态` 只能由验证人改为 `verified`；代码/测试列填仓库相对路径（GOV-04）。

## 0. 状态图例

| 状态 | 含义 |
|---|---|
| `planned` | 已排入 WP，未开工 |
| `in_progress` | 正在实现 |
| `implemented` | 代码完成，测试未全绿 |
| `verified` | 验收断言全部通过，可演示 |
| `deferred` | P1/P2 暂缓或未排期 |
| `blocked` | 依赖未确认问题，只能做安全骨架 |

## 1. 功能需求（44 条）

| 需求 | 优先级 | 验收要点（摘要） | WP | 代码 | 测试 | 状态 |
|---|---|---|---|---|---|---|
| FR-01 | P0 | 部门/岗位/任期/授权；任期结束权限失效，历史可查 | WP-P0-06 | `org/OrgService.java`、`org/PositionAssignment.java` | `org/OrgAssignmentTest` | implemented |
| FR-02 | P0 | 入会双路径；每次审核留人/时间/意见 | WP-P0-08 | `application/ApplicationService.java`、`application/ApplicationReview.java` | `application/ApplicationFlowTest` | implemented |
| FR-03 | P0 | 会员档案与分类查询；学号不重复；身份变更留史 | WP-P0-07 | `member/MemberService.java`、`member/IdentityHistory.java` | `application/ApplicationFlowTest`、`member/RegistrationTest` | implemented |
| FR-04 | P0 | 学期注册、考核、观察名单、恢复；未配置不自动除名 | WP-P0-09 | `member/RegistrationService.java`、`member/SemesterRegistration.java` | `member/RegistrationTest` | implemented |
| FR-05 | P0 | 退出/告知/审议/奖惩；普通与集训队流程不同 | WP-P0-10 | `application/ApplicationService.java`（effect/validateExitNotice）、`member/DisciplineRecord.java` | `application/ExitFlowTest` | implemented |
| FR-06 | P0 | 知识点分层、难度、关联题目；停用可追溯 | WP-P0-11 | `category/CategoryService.java`、`category/AlgorithmCategory.java` | `category/CategoryTest`（停用/合并/迁移） | implemented |
| FR-07 | P0 | 题目字段完整；同来源题号重复提示；多知识点 | WP-P0-12 | `problem/ProblemService.java`、`problem/Problem.java` | `problem/ProblemTest`（字段/重复 409） | implemented |
| FR-08 | P1 | 题单/题解/资料归档并按对象分配，保留发布版本 | WP-P1-15 | `problemset/ProblemSetService.java`、`problemset/ProblemSetController.java`、`V14__p1_teamwork.sql`（`problem_set`/`problem_set_item`/`problem_set_assignment`/`problem_set_version`） | `ProblemSetTest` 2 例、e2e `p1-teamwork` | implemented |
| FR-09 | P0 | 学期/寒假/暑假计划；目标/频次/时长/负责人；审批发布 | WP-P0-14 | `trainingplan/TrainingPlanService.java`、`trainingplan/TrainingPlan.java` | `trainingplan/TrainingPlanTest` | implemented |
| FR-10 | P0 | 个人规划与薄弱点任务；月度调整留前后版本 | WP-P0-15 | `task/TaskService.java`、`task/Task.java`（PERSONAL/WEEKLY + task_problem） | `task/TaskTest` | implemented（月度调整版本化随计划版本复用，个人规划模板待前端） |
| FR-11 | P0 | 观察/新生/非观察/队伍差异化任务；个人与团队不重复计分 | WP-P0-15 | `task/TaskService.java`（target_type 校验、assign、分列完成率） | `task/TaskTest.differentiatedAssignmentAndDuplicateRejected_FR11`、`personAndTeamCountedSeparately_FR11` | implemented |
| FR-12 | P0 | 签到/请假/补录/完成/错题；修改留原因 | WP-P0-16 | `attendance/AttendanceService.java`、`attendance/AttendanceAmendment.java` | `attendance/AttendanceTest`（幂等/修订留因/三时长） | implemented（错题本随 P1 题库） |
| FR-13 | P1 | 能力测评与雷达图；证据可追溯；缺数据标未评估 | WP-P1-07 | `ability/AbilityService.java`、`ability/AbilityController.java`、`V12__p1_assessment.sql` | `AbilityTest` 4 例、e2e `p1-training-assessment` | verified |
| FR-14 | P1 | 月度/学期考核、评优、提醒；绑定规则版本 | WP-P1-08 | `review/AssessmentService.java`、`review/AssessmentController.java` | `AssessmentTest` 4 例、e2e `p1-training-assessment` | verified |
| FR-15 | P0 | 新生课程/讲师/课件/录屏/签到/反馈/总结 | WP-P0-17 | `newbie/NewbieService.java`、`newbie/NewbieController.java`、`V9__b6_newbie.sql` | `NewbieTest` 6 例 | verified |
| FR-16 | P1 | 新生综合评价、拔高/普及分组、师徒互选；>3 阻断 | WP-P1-09/10 | `newbie/NewbieProfileService.java`、`mentorship/MentorshipService.java` | `MentorshipTest` 4 例、`NewbieProfileTest` 4 例、e2e AT-05 | verified |
| FR-17 | P1 | 新生选拔赛、潜力档案、进阶推荐 | WP-P1-09 | `newbie/NewbieProfileService.java`（选拔/推荐/发展记录）、`V12__p1_assessment.sql` | `NewbieProfileTest` 4 例、e2e `p1-training-assessment` | verified |
| FR-18 | P0 | 寒假按周任务；新生第一学期 4 周；提交/答疑/完成率 | WP-P0-18 | `task/TaskService.java`（winterTemplate、week_no）、V5 `uq_task_plan_week` | `task/WinterTest` | implemented |
| FR-19 | P0 | 组队/队长/沟通/审批/公示/调整；正式 3 人；阵容留史 | WP-P0-19 | `team/TeamService.java`、`team/TeamMember.java`、`security/ScopeGuard.java`（TEAM） | `team/TeamTest` | implemented |
| FR-20 | P1 | 团队分工、队长提醒、团队能力报告 | WP-P1-16 | `teamwork/TeamWorkService.java`（`divisions`/`assignDivision`/`report`）、`teamwork/TeamWorkController.java`、`V14__p1_teamwork.sql`（`team_division`） | `TeamWorkTest` 2 例之一、e2e `p1-teamwork` | implemented |
| FR-21 | P0 | 暑训名单/队伍/多校/每日任务/周安排；区分年级 | WP-P0-20 | `summer/SummerCalendarService.java`、`summer/SummerCalendarController.java`、`V7__b4_summer.sql`；名单复用 `contest` 报名域（`batch=SUMMER` + `gradeBand`） | `SummerCalendarTest` 5 例 | verified |
| FR-22 | P1 | 模拟赛/赛前会/赛后复盘/规则检查清单 | WP-P1-16 | `teamwork/TeamWorkService.java`（`mocks`/`createMock`/`updateNotes`）、`team_mock` 扩展列 | `TeamWorkTest`、e2e `p1-teamwork` | implemented |
| FR-23 | P0 | 校赛计划/报名/名单/成绩/排名/奖项/总结；导出导入 | WP-P0-21 | `contest/ContestResultService.java`、`contest/ContestResultController.java`、`V6__b4_contest.sql`（成绩/修订表）；报名复用 `ContestService` | `ResultTest` 5 例；`ContestTest` 报名链路 | verified |
| FR-24 | P0 | 非 XCPC 赛事配置化报名（个人/团队、字段、截止） | WP-P0-22 | `contest/ContestService.java`、`contest/ContestController.java`、`V6__b4_contest.sql` | `ContestTest` 8 例 | verified |
| FR-25 | P1 | 补正/撤回/通知/外部结果；校内与主办方状态分开 | WP-P1-12 | `contest/ContestService.java`（`supplement`/`revisions`）、`V13__p1_season.sql` | `SeasonTest.correctionResubmitsAndKeepsRevisionHistory_FR25`、e2e `p1-season` | implemented |
| FR-26 | P0 | 赛季/预选/报名/成绩/证据；同赛季多场；成员快照 | WP-P0-23 | `contest/ContestService.java`（`season()`、`xcpcRequiredSize()`）、`contest/ContestResultService.java`（`assertEvidence`）、`V6__b4_contest.sql` | `XcpcSeasonTest` 5 例 | verified |
| FR-27 | P1 | 内部排序/名额/选择；公式未定只能人工 | WP-P1-13 | `season/SeasonService.java`（`rankings`/`createRanking`/`addEntry`/`confirmRanking`/`quotas`/`setQuota`/`allocate`） | `SeasonTest.rankingIsManualAndLocksAfterConfirmation_FR27`、`allocationCannotExceedStationQuota_FR27`、e2e `p1-season` | implemented |
| FR-28 | P1 | 正赛备战/每周模拟/赛站资料/成绩奖项总结 | WP-P1-13 | `season/SeasonService.java`（`preparations`/`addMock`/`addMaterial`/`upsertSummary`） | `SeasonTest.mockRecordsDriveWeeklyHint_FR28_BR17`、e2e `p1-season` | implemented |
| FR-29 | P0 | 审批待办/通知/提醒/结果/归档；退回可重提 | WP-P0-24 | `approval/ApprovalService.java`、`notification/NotificationService.java` | `application/ApplicationFlowTest`（待办/退回重提/通知） | implemented |
| FR-30 | P0 | 按学期/年级/状态/部门/队伍统计与导出；同权限+审计 | WP-P0-25 | `export/ExportService.java`、`export/ExportController.java`、`V8__b4_export.sql` | `ExportTest` 6 例 | verified |
| FR-31 | P2 | 财务账簿/凭证/报销/双审批/公示 | WP-P2-01 | `finance/FinanceService.java`、`V15__p2_governance.sql` | `FinanceTest` 3 例、e2e `p2-governance` | implemented |
| FR-32 | P2 | 资产台账/保管/维护/盘点/交接 | WP-P2-02 | `asset/AssetService.java` | `P2Test` 资产盘点例 | implemented |
| FR-33 | P2 | 对外活动策划/审核/校方批准/总结 | WP-P2-03 | `activity/ActivityService.java` | `P2Test` 活动门禁例、e2e `p2-governance` | implemented |
| FR-34 | P2 | 会议/换届/公示/表决/备案 | WP-P2-04 | `governance/GovernanceService.java` | `P2Test` 换届例、e2e `p2-governance` | implemented |
| FR-35 | P2 | MBTI 记录与展示；自愿、限可见、不作资格依据 | WP-P2-05 | `mbti/MbtiService.java` | `P2Test` MBTI 例、e2e `p2-governance` | implemented |
| FR-36 | P2 | 薄弱项推荐训练题；解释依据、人工可调 | WP-P2-06 | `recommendation/RecommendationService.java` | `P2Test` 推荐例、e2e `p2-governance` | implemented |
| FR-37 | P0 | 算法大类/子类/知识点三级目录；增改排序停用合并 | WP-P0-11 | `category/CategoryService.java`（MAX_DEPTH=3、merge） | `category/CategoryTest.categoryTreeAllowsThreeLevelsAndRejectsFourth_DOM18`、`mergeMovesProblemsAndKeepsAlias_DOM21` | implemented |
| FR-38 | P0 | 分类属性：简称/说明/阶段/建议难度/排序/负责人 | WP-P0-11 | `category/AlgorithmCategory.java`（short_name/description/stage/suggested_difficulty/owner_person_id/sort_order）、`category/CategoryAttribute.java` | `category/CategoryTest.attributeUpsertValidatesValueType_DOM18` | implemented |
| FR-39 | P1 | 前置关系与学习路线；阻止循环依赖 | WP-P1-05 | `category/CategoryService.java`（`route`/`collectPrerequisites`）、`V4__b2_problem_plan.sql`（`category_relation`） | `CategoryRouteTest` 3 例 | verified |
| FR-40 | P0 | 标签区分主/辅算法、题型、技巧、年份、级别；恰一主算法 | WP-P0-12 | `problem/ProblemService.java`（PRIMARY_ALGORITHM_REQUIRED/MULTIPLE_PRIMARY_ALGORITHMS）、`problem/Tag.java` | `problem/ProblemTest`（双主/无主/改主） | implemented |
| FR-41 | P1 | 题目批量导入/导出/去重/校验；错误行可下载重传 | WP-P1-02 | `importing/ProblemImportHandler.java`、`ImportService`（KINDS 含 PROBLEM）、`ProblemService.exportCsv`、`V11__p1_problem.sql` | `ProblemImportExportTest` 4 例 | verified |
| FR-42 | P1 | 题目审核/纠错/下架/版本；未审核不进正式题单 | WP-P1-01 | `problem/ProblemService.java`（`submit`/`review`/`versions`/`recordVersion`）、`ProblemController`、`V11__p1_problem.sql`（`problem_version`、`review_status`） | `ProblemReviewTest` 4 例 | verified |
| FR-43 | P1 | 按算法统计题量/难度/覆盖率/完成率/薄弱点；可下钻 | WP-P1-04 | `problem/ProblemService.java`（`stats`/`personStats`） | `ProblemStatsTest` 4 例 | verified |
| FR-44 | P1 | 多维组合检索；结果正确；常用筛选可保存 | WP-P1-03 | `problem/ProblemService.java`（`search`/`savedViews`/`saveView`/`deleteView`）、`V11__p1_problem.sql`（`problem_view`） | `ProblemSearchTest` 4 例 | verified |

## 2. 业务规则（21 条）

| 规则 | 系统处理 | 落地 WP | 测试断言 | 状态 |
|---|---|---|---|---|
| BR-01 | 按学期生成注册与考核记录，支持观察名单 | WP-P0-09 | 注册唯一 + 观察状态流转 | implemented |
| BR-02 | 连续不合格次数未确认：只生成待审名单，保留决定 | WP-P0-09 | 未配置时不自动除名 | implemented（`RegistrationService` 只记录结论，不改生命周期） |
| BR-03 | 三次缺勤/出勤率 50% 未确认：只提醒 + 人工审议 | WP-P0-16 | 低出勤提醒不改变资格 | implemented（`AttendanceService.closeSession` 只发 ATTENDANCE_REVIEW 通知；summary `manualPending=true`；`AttendanceTest.lowAttendanceOnlyRemindsAndNeverChangesMembership_BR03` 断言 lifecycle 不变） |
| BR-04 | 集训队退出提前 15 个工作日校验，审批链可配置 | WP-P0-10 | 不足 15 日阻断提交并说明 | implemented（`validateExitNotice`；普通会员不阻断） |
| BR-05 | 开学 2 周内完成计划，按业务日历计算 | WP-P0-14 | `plan.submit_deadline_weeks`=2（BLOCK）：超期提交 400 PLAN_SUBMIT_DEADLINE_PASSED | implemented（节假日/调休日历待 P0-24） |
| BR-06 | 培训 ≥8 次、每次 ≥90 分钟；寒假 4 周；第二学期 12 周 | WP-P0-17/18 | 次数与时长分别统计 | implemented（寒假部分：`winter.weeks` 可配，`WinterTest.weeksFollowRuleConfig_BR06`；培训次数/时长统计与 12 周模板待 WP-17） |
| BR-07 | 培训结束 3 个工作日内反馈/总结提醒 | WP-P0-17 | 到期提醒 + 逾期状态 | planned |
| BR-08 | 拔高组约 15 人，允许说明调整原因 | P1-培养 | 规模提示不阻断（随 FR-16 移入 P1） | deferred |
| BR-09 | 师傅 ≤3 人阻断；普及 5–7 人仅提示 | P1-培养 | 第 4 人阻断；4/8 人提示（随 FR-16 移入 P1） | deferred |
| BR-10 | 指导小组 2–3 名干事，可多人指导 | WP-P0-17 | 多人指导关系有效 | planned |
| BR-11 | 选拔赛 3 个工作日内排名与总结 | WP-P0-17 | 成绩/总结分别计时 | planned |
| BR-12 | 大一暑假前能力测评；每月复盘 | P1-能力 | 名单与月度任务生成 | deferred |
| BR-13 | XCPC 正式队 3 人；草稿可不满员 | WP-P0-19 | 2 人确认失败、3 人成功 | implemented（`TeamService.assertConfirmedSize` 读 `team.xcpc.size` BLOCK；`TeamTest.draftAllowsTwoButSubmitRequiresThree_BR13`） |
| BR-14 | 暑训周一至周六，周日休；周六下午集体活动 | WP-P0-20 | 日历模板生成正确 | planned |
| BR-15 | 高年级多校、新生可只牛客；混合队待确认 | WP-P0-20 | 按阶段校验报名 | planned |
| BR-16 | 暑训起止由负责人确认，不预置日期 | WP-P0-20 | 空日期不允许发布 | planned |
| BR-17 | 正赛队每周 ≥3 次模拟赛；请假例外待确认 | P1-备战 | 未达标提醒不处罚 | deferred |
| BR-18 | 月度与学期考核分别出结果 | P1-考核 | 两类周期独立 | deferred |
| BR-19 | 单笔 >500 元会长 + 指导老师双审批 | P2-财务 | 500 不触发、501 触发 | deferred |
| BR-20 | 财务公示 ≥3 工作日；活动总结 3 工作日 | P2-财务 | 公示记录与提醒 | deferred |
| BR-21 | 分类被引用只能停用/合并；每题至少一主算法 | WP-P0-11/12 | 无删除端点；停用有子 409 CATEGORY_HAS_CHILDREN；合并迁移题目；每题恰一主算法（400） | implemented |

## 3. 验收场景（14 个）

| AT | 场景 | 主要 FR | WP | E2E | 状态 |
|---|---|---|---|---|---|
| AT-01 | 竞赛类/综合管理类入会申请分别处理，学号不重复 | FR-02..04 | WP-P0-08 | `e2e/tests/at-01-membership-application.spec.ts`（服务端：`ApplicationFlowTest`） | verified（e2e `at-01-membership-application.spec.ts` 通过） |
| AT-02 | 会员+任职+队长，任期结束后权限调整、历史保留 | FR-01/03/19 | WP-P0-06 | `e2e/tests/at-02-approval-todo.spec.ts`（服务端：`OrgAssignmentTest`） | verified（e2e `at-02-approval-todo.spec.ts` 通过） |
| AT-03 | 多算法周任务 + 重复/待核实成绩；按三级下钻 | FR-06..12/37..44 | WP-P0-15 | e2e/at-03.spec.ts（服务端：`TaskTest` 待核实不计分/去重/口径可配） | verified（e2e `at-03-team.spec.ts` 通过） |
| AT-04 | 新生培训+寒假任务；次数/时长/周数/反馈分别检查 | FR-15/18 | WP-P0-17/18 | `NewbieTest`（BR-06 次数/时长/周数）、`WinterTest`；`e2e/tests/at-04-newbie.spec.ts` | verified（e2e `at-04-newbie.spec.ts` 通过） |
| AT-05 | 第 4 名同期徒弟被阻断 | FR-16 | WP-P1-10 | `MentorshipTest`（`MENTOR_CAPACITY_EXCEEDED`）、`e2e/tests/p1-training-assessment.spec.ts` | verified（服务端 + e2e） |
| AT-06 | 未满 3 人只能草稿；补齐后确认；历史阵容不变 | FR-19/26 | WP-P0-19/23 | `TeamTest` + `XcpcSeasonTest.roundSnapshotIsFrozenAfterRosterChange_DOM15` + e2e | verified（e2e `at-06-lineup-snapshot.spec.ts` 通过） |
| AT-07 | 暑训报名与训练安排；年级/日历分别校验 | FR-21 | WP-P0-20 | `SummerCalendarTest.templateFollowsBr14MondayToSaturdayTrainingSundayRest`、`registrationSplitsNewbieAndHighGradeBands_AT07`；`e2e/tests/at-07-summer-calendar.spec.ts` | verified（e2e `at-07-summer-calendar.spec.ts` 与 `p0-gap-pages.spec.ts` 暑训页通过；Q-B7-04 已关闭） |
| AT-08 | 校内通过但无外部回执：显示"待外部确认" | FR-24/25 | WP-P0-22 | `ContestTest.internalApprovalIsPendingExternalNotSuccess_AT08`；`e2e/tests/at-08-external-confirm.spec.ts` | verified（e2e `at-08-external-confirm.spec.ts` 通过） |
| AT-09 | 名额分配不超额；排序依据与调整可追溯 | FR-27 | WP-P1-13 | `SeasonTest`（`STATION_QUOTA_EXCEEDED`、`SEASON_RANKING_CONFIRMED`）+ e2e `p1-season` | verified |
| AT-10 | 低出勤提醒不除名；普通/集训队退出分别处理 | FR-05 | WP-P0-10 | `e2e/tests/at-10-exit-notice.spec.ts`（服务端：`ExitFlowTest`、`RegistrationTest`） | verified（e2e `at-10-exit-notice.spec.ts` 通过） |
| AT-11 | 普通会员/队长/离任部长越权读取与下载被拒 | NFR-02/03 | WP-P0-26 | `PermissionRegressionTest`（11 角色权限基线 + member/captain/council 403 + 未认证 401 + SYSADMIN 不得审批）、`AuthorizationTest`、`FileAccessTest`、`ExportTest.onlyRequesterOrGlobalDownloaderMayFetch`；浏览器 e2e 待前端批次 | verified（e2e `at-11-permission.spec.ts` 通过） |
| AT-12 | 考勤修订/成绩导入/导出/恢复备份；日志回执完整 | FR-12/30；NFR-06 | WP-P0-25/33 | `e2e/tests/at-12-export-audit.spec.ts`、`e2e/tests/at-13-category-problem.spec.ts`（备份段）；服务端 `AttendanceTest` 修订、`ResultTest.importIsValidatedFirstThenIdempotent`、`ExportTest.downloadBeforeApprovalIsRejectedThenGeneratesSignedCsv_DATA12`、`BackupTest` 4 例（生成/校验/仅 SYSADMIN/未知 404） | verified（考勤修订、成绩导入、导出审批下载、备份生成与恢复前校验 e2e 均通过；覆盖式恢复按 runbook 人工执行，Q-B8-01） |
| AT-13 | 三级目录+前置无环+导入重复/错误；每题一主算法 | FR-37..42 | WP-P0-11/12/32 | `e2e/tests/at-13-category-problem.spec.ts`（UI 建 图论→最短路→Dijkstra、第四级 400 `CATEGORY_DEPTH_EXCEEDED`、前置成环 409 `CATEGORY_RELATION_CYCLE`、恰一主算法 400 `PRIMARY_ALGORITHM_REQUIRED`）；服务端 `CategoryTest`/`ProblemTest`/`ImportTest` | verified（目录/前置/主算法段 e2e 通过；题目批量导入 FR-41 与前端导入页已交付，Q-B8-02 关闭） |
| AT-14 | 多维检索与算法覆盖统计，可下钻到有效完成 | FR-43/44 | P1-统计 | e2e/at-14.spec.ts | deferred |

## 4. 非功能需求（8 条）

| NFR | 要求 | 落地 | 状态 |
|---|---|---|---|
| NFR-01 | 桌面管理 + 手机报名/签到/任务/反馈 | Web 响应式 + P0-16 | planned |
| NFR-02 | 服务端按角色与数据范围校验；停用即时失效 | WP-P0-03/04/26；`JwtAuthenticationFilter`、`ScopeGuard`、`AuthService` | in_progress（B0 服务端已交付，E2E 待 WP-P0-26） |
| NFR-03 | 敏感信息按需展示、限制批量导出、密码不明文 | WP-P0-03/25；Argon2id、refresh 仅 HttpOnly、`FileService` 可见性 | in_progress（密码/令牌已满足，导出限制待 P0-25） |
| NFR-04 | 审批/状态/权限/成绩/考勤/导出可审计 | WP-P0-05；`AuditService` + PG V2 触发器 | in_progress（B1 申请/审核/生效/任职/档案/注册已接入审计与通知） |
| NFR-05 | 一致性校验、导入预检、错误行与回执 | WP-P0-13；`importing/ImportService.java`（PREVIEW/APPLIED/FAILED、row_error、错误 CSV） | implemented |
| NFR-06 | 定期备份并验证恢复 | WP-P0-33；`V10__b8_backup.sql`、`system/BackupService.java`（50 表 JSON 快照 + SHA-256 + 表集/行数校验）、`system/BackupController.java`（`/api/v1/system/backups`）、`BackupTest` | verified（生成与恢复前校验 e2e + BackupTest 通过；覆盖式恢复走部署 runbook，Q-B8-01） |
| NFR-07 | 规则/学期/日历/赛事/难度/审批人可配置 | WP-P0-02/24 | planned |
| NFR-08 | 性能目标按真实规模评审后压测 | G1 前 | planned |

## 5. 覆盖统计（G0 基线）

| 项 | 总数 | P0 | P1 | P2 | verified |
|---|---|---|---|---|---|
| FR | 44 | 23 | 15 | 6 | 10 |
| BR | 21 | 15 | 4 | 2 | 0 |
| AT | 14 | 10 | 4 | 0 | 0 |
| NFR | 8 | 8 | 0 | 0 | 0 |

> P0 的 23 条 FR 与 GOV-001 §8 一致；P1/P2 在本表用 `deferred` 明确"未交付"，不得以 P0 验收宣称全量完成。
> B2 交付后新增 `implemented`：FR-06/07/09/37/38/40、NFR-05、BR-05/21（B1 的 `implemented` 见上表）。B3 交付后新增 `implemented`：FR-10/11/12/18/19、BR-03/13（BR-06 寒假部分）。B4 交付后新增 `implemented`：FR-24（WP-22 非 XCPC 配置化报名 + 审核/外部确认/撤回/统计）、FR-21（WP-20 暑训日历 + 年级分档名单）、FR-23（WP-21 校赛成绩发布/修订留痕/奖项统计；名单导出待 WP-25）、FR-26（WP-23 赛季视图 + 每场报名快照 + 成绩证据）、FR-30（WP-25 报表导出申请/审批/下载、同源范围过滤与审计）。H2.3 确认 B3（FR-10/11/12/18/19）、H2.4 确认 B4（FR-21/23/24/26/30）后，这两批的 `implemented` 已改为 `verified`（FR 合计 10 条）；B1/B2 仍待 H2.1/H2.2 评审，AT 端到端 e2e 待前端批次。
## 6. B0 基础设施条款对照（2026-11-26）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| DOM-01 学号唯一 | `db/migration/common/V1__core.sql`（`uq_person_student_no`） | 迁移成功；`SeedIdempotencyTest` | implemented |
| DOM-06 服务端鉴权 | `config/SecurityConfig.java`、各 Controller `@PreAuthorize`、`security/ScopeGuard.java` | `AuthorizationTest`、`RoutePermissionTest` | implemented |
| DOM-11 业务记录不物理删除 | V1 全部 FK `on delete restrict`；`file_object.archived_at`、`role_assignment.revoked_at`；无删除 API | 代码评审 + `FileAccessTest` 归档用例 | implemented |
| DOM-12 阈值配置化 | `rule_config` + `rule/RuleService.java` | `AuditAndRuleTest`、`SeedIdempotencyTest` | implemented |
| DOM-27 审计字段 | `audit/AuditLog.java`、`AuditService`（actor/时间/IP/对象/前后快照/原因/requestId） | `AuditAndRuleTest` | implemented |
| TECH-08 RBAC + 数据范围 | `role`、`role_permission`、`role_assignment`（SELF/TEAM/DEPARTMENT/GLOBAL） | `SeedIdempotencyTest`（11 角色）、`AuthorizationTest` | implemented（TEAM 判定待 B1 队伍模型） |
| TECH-09 权限码 `模块:动作` | `security/PermissionCode.java`、`packages/shared/src/permissions.ts` | `node scripts/check-permissions.mjs` → 65 个一致 | implemented |
| TECH-10 路由-权限元测试 | `src/test/.../security/RoutePermissionTest.java` | 24 测试全绿 | implemented |
| TECH-11 数据范围注入查询 | `security/ScopeGuard.java`、`audit/AuditService.java`（非 GLOBAL 只查本人） | `AuthorizationTest` | implemented（B0 域有限） |
| TECH-12 会话与即时失效 | `security/JwtService.java`、`auth/AuthService.java`、`auth/LoginAttemptService.java` | `AuthFlowTest` 7 例 | implemented |
| TECH-13 附件与签名下载 | `file/FileService.java`、`file/FileTokenService.java`、`file/FileController.java` | `FileAccessTest` 3 例 | implemented |
| DATA-05 / I-21 审计只增不改 | PG `V2__audit_append_only.sql` 触发器；无写改删端点 | `AuditAndRuleTest`（无 DELETE 路由）；触发器待 PG 实库验证 | implemented |
| I-23 / DENY-04 未确认阈值只提示 | 5 个 `MANUAL` 空值规则键；`RuleService` 拒绝 MANUAL 带值 | `AuditAndRuleTest`、`SeedIdempotencyTest` | implemented |
| DENY-11 / DENY-12 密钥与日志 | 密钥仅环境变量（prod 强制）、错误响应不含堆栈/凭据 | `GlobalExceptionHandler`；`application-prod.yml` | implemented |


## 7. B1 条款对照（2026-11-26）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| DOM-07 申请 7 态与审批轨迹 | `application/ApplicationStatus.java`、`ApplicationService`、`ApplicationVersion`（快照）、`ApplicationReview`（只追加） | `ApplicationFlowTest`（退回→v2→重提→通过） | implemented |
| D-05 审批通过 ≠ 生效 | `ApplicationService.effect`（APPROVED 后由 member:write 确认，写入 effectedAt 才建会员） | `ApplicationFlowTest`（审批后 membership 为空，生效后才 PROBATION） | implemented |
| I-07 申请人不得自批 | `ApprovalService.decide`（actor==申请人 → 403 SELF_APPROVAL_DENIED）+ `ScopeGuard.assertNotSelf` | `ApplicationFlowTest.applicantCannotApproveOwnApplication` | implemented |
| DOM-12 / I-23 未确认阈值只提示 | `validateExitNotice` 用 `rule_config.exit.notice_workdays`；考核/缺勤阈值仍 MANUAL | `ExitFlowTest`、`RegistrationTest` | implemented |
| DOM-15 历史不可改写 | `identity_history`、`approval_node`、`application_review` 只追加；无删除入口 | 代码评审 + 各测试断言状态不回退 | implemented |
| FR-01 组织任期与到期失权 | `org/OrgService.assign/end`（结束任职回收角色并递增 token_version） | `OrgAssignmentTest`（结束任职后旧令牌 401） | implemented |
| FR-02 入会申请双路径 | `channel`（COMPETITION/GENERAL）持久化；审批人按 `application:review` 通知 | `ApplicationFlowTest`（channel=COMPETITION） | implemented（路径分流规则待 Q 确认） |
| FR-03 一人一档与身份变更留史 | `MemberService.profile`（含终态成员回看最近身份）、`IdentityHistory` | `ApplicationFlowTest`、`ExitFlowTest` | implemented |
| FR-04 学期注册与考核三态 | `RegistrationService`（幂等注册、三态校验、同步 membership.assessment） | `RegistrationTest` | implemented |
| FR-05 退出与告知期 | `ApplicationService.effect`（EXIT→EXITED+exitedAt+exitReason）、`validateExitNotice` | `ExitFlowTest` 3 例 | implemented |
| FR-29 审批与通知 | `ApprovalService`（N 级、待办、退回）、`NotificationService`（站内信） | `ApplicationFlowTest`（todo/通知/退回重提） | implemented |

## 8. B2 条款对照（2026-11-26）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| DOM-18 三级目录、同级唯一、排序/停用/合并 | `db/migration/common/V4__b2_problem_plan.sql`（`name_key` 唯一、`stage` 1..3）、`category/CategoryService.java`（MAX_DEPTH=3、nameKey=`parentId|name`） | `CategoryTest.categoryTreeAllowsThreeLevelsAndRejectsFourth_DOM18`、`sameSiblingNameRejectedButDifferentParentsAllowed_DOM18` | implemented |
| DOM-19 每题恰一主算法 + 多标签 | `problem/ProblemService.java`（主算法唯一性校验、`primary_key` 可空唯一）、`problem/Tag.java`（TYPE/SKILL/YEAR/LEVEL） | `ProblemTest.createRequiresExactlyOnePrimaryAlgorithm_DOM19`、`updateMovesPrimaryAlgorithmAndKeepsSinglePrimary_DOM19`、`tagDictionaryValidatesTypeAndInactiveReuse_DOM19` | implemented |
| DOM-20 前置关系保存时拒环 | `category/CategoryService.addRelation`（自环 400、DFS `reaches` 成环 409）、`category_relation` 唯一对 + 非自引用 check | `CategoryTest.relationGraphRejectsSelfAndCycle_DOM20` | implemented（`FR-39` 学习路线仍 deferred） |
| DOM-21 被引用分类只能停用/合并 | 无删除端点；`deactivate` 有启用子节点 409 `CATEGORY_HAS_CHILDREN`；`merge` 迁移 `problem_algorithm` 并留 `merged_into_id` | `CategoryTest.deactivateKeepsRowAndBlocksNewChildren_DOM21`、`mergeMovesProblemsAndKeepsAlias_DOM21`、`mergeRejectsNonSiblingTarget_DOM21` | implemented |
| DOM-22 未审核题不进正式题单 | B2 未建题单模型（FR-08 P1 deferred）；`problem.active` 已隔离停用题 | `ProblemTest.deactivateExcludesProblemFromActiveList_DOM11` | planned（题单 P1 实现时接入 `problem:review`） |
| DOM-23 同来源+题号重复必须提示 | `problem` 表 `uq_problem_source_title(source_key,title_key)` + `ProblemService` 预检 409 `PROBLEM_DUPLICATE`（提示而非静默覆盖） | `ProblemTest.duplicateSourceAndTitleRejected_DOM23` | implemented |
| DOM-24 导入两阶段 + 错误行可下载 + 幂等 | `importing/ImportService.java`（PREVIEW→APPLIED、`import_row_error` 只追加）、`ImportController`（`/preview`、`/{id}/apply`、`/{id}/errors.csv`） | `ImportTest.previewReportsRowErrorsWithoutWritingBodies_DOM24`、`applyRejectedWhenPreviewHasErrors_DOM24`、`guardsFileKindAndHeader_DOM24` | implemented（仅 MEMBER 开放，见 §8 偏差） |
| DOM-10 计划状态机与发布版本 | `trainingplan/TrainingPlanService.java`（DRAFT→SUBMITTED→APPROVED→PUBLISHED，`training_plan_version` 快照） | `TrainingPlanTest.submitApprovePublishLifecycle_DOM10`、`editCreatesVersionSnapshotAndValidatesContent_DOM10`、`reviseAfterPublishCreatesNewVersionAndKeepsHistory_DOM10` | implemented |
| DOM-11 逻辑删除 | `problem.active`、`tag.active`、`algorithm_category.active`；无 DELETE API | `ProblemTest.deactivateExcludesProblemFromActiveList_DOM11` | implemented |
| DOM-12 阈值配置化 | `TrainingPlanService.submit` 只读 `rule_config.plan.submit_deadline_weeks`（缺省 2），不硬编码 | `TrainingPlanTest.semesterSubmitDeadlineComesFromRuleConfig_BR05` | implemented |
| DOM-15 历史不可改写 | `training_plan_version` 只追加、`import_row_error` 只追加、审批轨迹复用 `approval_node` | 各测试断言发布后拒绝编辑（409 `PLAN_PUBLISHED_IMMUTABLE`） | implemented |
| DATA-05 不变量双保险 | DB：`uq_problem_source_title`、`uq_problem_algorithm_primary`、`ck_problem_algorithm_primary`、`uq_category_relation`；服务：先校验后写 | `ProblemTest`、`CategoryTest`（违反唯一/主算法） | implemented |
| DATA-06 命名与审计列 | V4 全部 snake_case，新表含 `created_at`/`updated_at`（`import_row_error`、`training_plan_version` 只追加无 updated_at） | 迁移与实体一致（`category_relation.updated_at` 已补齐） | implemented |
| DATA-09 分页上限 100 | `ProblemService.list`、`TrainingPlanService.list` 对 `size` 截断 | `ProblemTest.filtersByCategoryTagAndKeywordWithCappedPageSize_DATA09` | implemented |
| DATA-11 导入幂等（同文件重复提交返回原结果） | `import_batch.file_sha256` + `kind` 查已有批次，`duplicate=true` 直接返回 | `ImportTest.applyIsIdempotentForSameFile_DATA11` | implemented |
| ENG-02 统一错误体 / ENG-03 分页体 | `GlobalExceptionHandler`（code/message/requestId）、`PageResponse`（items/page/size/total） | 各测试断言 `$.code` 与 `$.size` | implemented |
| TECH-11 每 API 至少 1 个 403 | 四个新模块均有负向用例 | `CategoryTest.categoryWriteRequiresCategoryWrite_TECH11`、`ProblemTest.problemWriteRequiresProblemWrite_TECH11`、`ImportTest.importRequiresImportWrite_TECH11`、`TrainingPlanTest.planWriteRequiresPlanWrite_TECH11` | implemented |
| 权限码四方一致 | `security/PermissionCode.java` 新增 `import:write`、`packages/shared/src/permissions.ts`、`packages/shared/src/labels.ts`（中文标签，`Record<PermissionCode,string>` 缺项会令前端 `tsc --noEmit` 失败）、`docs/security/权限矩阵.md` | `node scripts/check-permissions.mjs` → 65 个一致；`AuthFlowTest` 目录数 65 | implemented |
| BR-21 / AT-13 服务端部分 | 见上（DOM-19/20/21/24） | `CategoryTest` + `ProblemTest` + `ImportTest` 共 21 例 | implemented（E2E `e2e/at-13.spec.ts` 待 P1） |

已知偏差（须在 H2.2 评审确认）：
1. `training_plan.content`、`training_plan_version.snapshot` 由计划中的 `jsonb` 改为 `text`（H2 PostgreSQL 模式对 jsonb 绑定不稳定），由服务层 Jackson 序列化与校验。
2. V4 计划中的 `import_batch.file_object_id` 未建：原始导入文件不落库，`import_row_error` 保留错误明细，`errors.csv` 由错误明细重生成（同时避免留存个人信息副本）。
3. `ATTENDANCE`/`RESULT` 两类导入仅登记 kind 枚举，暂无 handler，调用返回 400 `IMPORT_KIND_NOT_SUPPORTED`；`MEMBER` 已开放。
4. `publish` 只改状态不写版本快照（内容未变，重复写会违反 `uq_training_plan_version`）；内容修订走 `POST /{id}/versions`。
5. `DOM-22`（未审核题不进正式题单）随 P1 题单模型实现，B2 只保证停用题不进入默认列表。

## 9. B3 条款对照（2026-11-28）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| DOM-15 阵容历史不可改写 | `db/migration/common/V5__b3_team_task_attendance.sql`（`team_member` 区间 + `active_key` 可空唯一）、`team/TeamService.removeMember`（结束旧行 + 插新行，无 UPDATE 覆盖） | `TeamTest.memberAdjustmentEndsOldRowAndKeepsHistory_DOM15`（离队行 joined_at 不变、left_at 非空） | implemented |
| DOM-12 / BR-13 阈值配置化 | `TeamService.confirmedSize` 只读 `rule_config.team.xcpc.size`（BLOCK）；MANUAL/空值不阻断 | `TeamTest.draftAllowsTwoButSubmitRequiresThree_BR13` | implemented |
| DOM-04 / TECH-11 TEAM 数据范围 | `security/ScopeGuard.java`（`canAccessTeam`/`teamIdsOf`/`hasGlobal`）；`TeamService.list`、`TaskService.list/assignments/completionRate`、`AttendanceService.records` 均 SQL 层注入范围条件 | `TeamTest.teamListAndDetailScopedToOwnTeams_DOM04`、`TaskTest.taskWriteVerifyAndForeignSubmitForbidden_TECH11`、`AttendanceTest.attendanceWriteAmendAndSummaryRequirePermission_TECH11` | implemented |
| DOM-16 原始/认定分离 | `task_completion.raw_status`（原始）与 `verified_status`/`counted`（认定）分列；`ck_task_completion_counted` DB 兜底 | `TaskTest.pendingVerificationNotCountedUntilVerified_DOM16`（待核实 rate=0，核验后 rate=1） | implemented |
| DOM-30 去重计数 | `uq_task_completion(assignment_id, problem_id)`；重复提交不新增行；完成率 `count(distinct problem_id)` | `TaskTest.duplicateSubmissionAndCrossTaskDedup_DOM30`（跨任务同题仍计 1） | implemented |
| DOM-33 完成率口径可配 | `task.count_waived`/`task.count_late`（WARN 种子键，21→23）；分母 0 → rate=null | `TaskTest.waivedInclusionFollowsRuleConfig_DOM33`、`lateInclusionFollowsRuleConfig_DOM33`、`zeroDenominatorReturnsNotApplicable_DOM33` | implemented |
| DOM-14 / DOM-27 修订留因 | `attendance_amendment` 只追加（reason NOT NULL + check）；`AttendanceService.amend` 先写修订再改记录；审计前后值 | `AttendanceTest.amendRequiresReasonAndKeepsBeforeAfter_DOM14`（无原因 400、二次修订首条不改写） | implemented |
| DOM-12 / DENY-04 低出勤只提醒 | `AttendanceService.closeSession` 只发 `ATTENDANCE_REVIEW` 通知；`manualPending()` 检测三个 MANUAL 键；不触碰 membership | `AttendanceTest.lowAttendanceOnlyRemindsAndNeverChangesMembership_BR03`（lifecycle 仍 PROBATION） | implemented |
| DOM-35 三时长分列 | `attendance_session.planned_minutes`、`attendance_record.checked_minutes`、`self_reported_minutes`；summary 分列返回 | `AttendanceTest.threeDurationColumnsStaySeparate_DOM35`（150/120/100 互不替代） | implemented |
| DOM-13 补交保留原截止 | `task.due_at` 不因补做改写；`raw_status=LATE` 标记逾期；被拒后重提重置原行为待核实 | `TaskTest.lateInclusionFollowsRuleConfig_DOM33`、`verifyRejectAndStatusGuards_DOM16` | implemented |
| BR-06 / FR-18 寒假周模板 | `task.week_no` + `uq_task_plan_week(plan_id, week_no)`；`TaskService.winterTemplate` 读 `winter.weeks`（缺省 4） | `WinterTest.templateGeneratesConfiguredWeeks_BR06`、`weeksFollowRuleConfig_BR06`、`duplicateWeekRejected_WINTER_WEEK_EXISTS` | implemented |
| I-07 禁自批（队伍） | `ApprovalService.permissionFor` 增加 `TEAM → team:approve`；`decide` 复用禁自批 | `TeamTest.selfApprovalDenied_I07` | implemented |
| 审批 ≠ 公示 | `TeamService.publish` 独立接口：仅 CONFIRMED 且未公示；写 `published_at` + 通知队员 | `TeamTest.approveConfirmThenPublishSeparately_AT06` | implemented |
| DATA-05 不变量双保险 | DB：`uq_team_season_name`、`uq_team_member_active`、`uq_task_assignee`、`uq_task_completion`、`uq_attendance_record`、`uq_task_plan_week`；服务：先校验后写 | 各测试 409 用例（TEAM_NAME_EXISTS / TEAM_MEMBER_EXISTS / TASK_ASSIGNMENT_EXISTS / ATTENDANCE_RECORD_EXISTS / WINTER_WEEK_EXISTS） | implemented |
| DATA-06 / DATA-09 | V5 全 snake_case、新表含 created_at/updated_at（amendment/task_problem 只追加除外）；列表 size 截断 100；批量取 task_problem 防 N+1 | 迁移与实体对齐；`TeamTest`/`TaskTest` 分页断言 | implemented |
| ENG-02 / ENG-03 | 复用 `GlobalExceptionHandler` 与 `PageResponse{items,page,size,total}` | 各测试 `$.code`/`$.size` 断言 | implemented |
| TECH-09 权限码 | 未新增（仍 65）；复用 team/task/attendance 既有 11 个权限码 | `node scripts/check-permissions.mjs` → 65 个一致 | implemented |
| B2 遗留缺陷修复 | `TrainingPlanService.writeVersion`：无内容计划 snapshot 以 `{}` 兜底（原 null 违反 NOT NULL → 409） | `WinterTest`（无内容 WINTER 计划创建成功）；`TrainingPlanTest` 7 例回归不受影响 | implemented |

已知偏差（须在 H2.3 评审确认）：
1. 已确认队伍调队后人数 ≠ 规则值 → 自动回 DRAFT 重新确认（安全默认，B3-plan §8.4）；历史区间行不受影响。
2. 完成率周期过滤按 `task.due_at`；指定周期时无 due_at 的任务不计入（B3-plan §8.5）。
3. 考勤 `/records` 为双模式接口（本人签到幂等 + 工作人员代录），`@PreAuthorize('attendance:read')` + 服务层区分；summary 需 GLOBAL（B3-plan §8.8/8.9）。
4. 寒假模板必须绑定 WINTER 计划；`winter.weeks` 上限 52 防误配（B3-plan §8.10）。
5. FR-15 新生培养未做（WP-P0-17 含 P1 deferred 的 FR-16，需先计划变更）；BR-06 的培训次数/时长统计与第二学期 12 周模板随 WP-17。
6. 规则键 21→23（`task.count_waived`/`task.count_late`），`SeedIdempotencyTest` 计数同步；权限码不变。

## 10. B4 条款对照（2026-11-29，WP-P0-22 已交付部分）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| DOM-28 校内通过 ≠ 报名成功 | `contest_registration.status` 分 `SUBMITTED/PENDING_EXTERNAL/CONFIRMED/REJECTED/WITHDRAWN`；`ContestService.review`（APPROVE→`PENDING_EXTERNAL`）、`externalConfirm` 仅接受 `PENDING_EXTERNAL` → `CONFIRMED` | `ContestTest.internalApprovalIsPendingExternalNotSuccess_AT08`（审核后 status=PENDING_EXTERNAL，非 CONFIRMED） | implemented |
| DOM-36 报名人数按状态分列 | `GET /contests/{id}/registration-stats` 返回 `byStatus`（5 状态全含 0）+ `total` + `teamCount` + `personCount`（个人报名 ∪ 队伍当前版本快照去重，同一学生不重复计） | `ContestTest.duplicateWithdrawAndStatusStats_DOM36` | implemented |
| DOM-15 阵容快照可查 | `contest_registration_member` 随报名版本写入（`version_no` 递增时追加快照）；`GET /registrations/{id}` 返回 `snapshot` 成员 | `ContestTest.teamRegistrationSnapshotsRoster_DOM15`（调队后旧报名快照不变） | implemented |
| DOM-14 成绩修订留因 | V6 已建 `contest_result_revision`（`reason`/`before_value`/`after_value`/`revision_no`），修订接口随 WP-P0-21 | 表结构评审（无接口，`RoutePermissionTest` 不涉及） | planned（WP-P0-21） |
| DATA-04 赛事类型字典可配置 | `contest_type` 表 + `SeedRunner.seedContestTypes()` 种子 7 种（SCHOOL/XCPC_NETWORK/LANQIAO/MATI/TIANTI/BAIDU/WUHAN_OTHER），`GET /contest-types` 读取；新增类型走数据而非改代码 | `ContestTest.contestTypesAreSeededAndConfigurable_DATA04`；`SeedIdempotencyTest`（二次种子 updated=70 幂等） | implemented |
| DOM-36/FR-24 模式与资格 | `contest.mode`（PERSON/TEAM）决定 `subject_type`；`contest.eligibility`（memberOnly/minGrade/teamConfirmed/teamSize）在 `register` 服务端校验；团队报名须队长（`REGISTRATION_NOT_CAPTAIN`） | `ContestTest.registrationRespectsStatusWindowAndMode`、`onlyCaptainCanRegisterTeam_REGISTRATION_NOT_CAPTAIN` | implemented |
| TECH-11 数据范围进 SQL | `ContestService.listRegistrations` 非 GLOBAL 注入 `and (person_id = ? or team_id in (select team_id from team_member where person_id = ? and left_at is null))`；`detail/snapshot` 同口径范围校验 | `ContestTest.permissionsEnforced_ENG07` | implemented |
| TECH-09 权限码 | 未新增（仍 65）：`contest:read/write`、`registration:create/review` 复用既有码 | `node scripts/check-permissions.mjs` → 65 个一致；`RoutePermissionTest`（13 路由全带 `@PreAuthorize`） | implemented |
| DATA-05 不变量双保险 | DB：`uq_contest_type_code`、`uq_contest_registration(contest_id, subject_key)`、`uq_registration_member(registration_id, version_no, person_id)`、`uq_contest_result(contest_id, subject_key)`、`uq_result_revision(result_id, revision_no)`；服务：重复报名 `REGISTRATION_EXISTS` 前置校验 | `ContestTest.duplicateWithdrawAndStatusStats_DOM36`（重报 version_no+1） | implemented |
| I-07 禁自批 | `ContestService.review` 调 `scopeGuard.assertNotSelf(submittedBy)` → 403 `SELF_APPROVAL_DENIED` | `ContestTest.reviewerCannotApproveOwnRegistration_I07` | implemented |

已知偏差（须在 H2.4 评审确认，默认口径见 B4-plan §5 Q-B4-01..05）：

1. 报名窗口：`open_at`/`close_at` 为赛事级统一窗口；WP-22 不做「批次(batch)」模型，批次按需在 WP-21 校赛或 P1 报名补正时引入。
2. 不合格驳回：校内审核 REJECT 后允许 `SUBMITTED` 重新提交（`version_no+1`），不提供独立「补正」状态（FR-25 为 P1 deferred）。
3. 撤回：`withdraw` 只允许申请人本人/队长或 `registration:review`，撤回后保留快照与审计，统计中单列 `WITHDRAWN`。
4. 外部确认：仅 `registration:review` 持有者可标 `CONFIRMED`，且必须由 `PENDING_EXTERNAL` 流转（不可跳跃），防止把「校内通过」当「报名成功」。
5. 赛事类型自定义：WP-22 用固定 7 种种子 + `contest_type` 可增行；`code` 稳定标识，展示名可改，不提供删除端点。
### WP-P0-20 暑训日历（追加 2026-11-29）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| BR-14 六训一休 + 周六下午集体活动 | `summer/SummerCalendarService.generateTemplate`：周一至周六 `TRAINING`、周六 `afternoon_kind=ACTIVITY`、周日 `REST`；`V7__b4_summer.sql` CHECK 约束枚举 | `SummerCalendarTest.templateFollowsBr14MondayToSaturdayTrainingSundayRest`（12 训练 + 2 休息，周六共 2 个下午活动） | implemented |
| BR-14 临时变更必须留因、不改写历史 | `PUT /summer-calendars/{id}/days/{dayId}` 无 `reason` → 400 `SUMMER_CHANGE_REASON_REQUIRED`；写 `summer_calendar_change`（before/after + reason，只追加）并审计 | `SummerCalendarTest.temporaryChangeRequiresReasonAndKeepsHistory_BR14`（两条历史并存，旧行不被覆盖） | implemented |
| BR-16 起止日期人工确认、不预置 | `POST /summer-calendars` 起止日期必填（缺 → 400 `SUMMER_CALENDAR_INVALID`），只校验顺序与上限 6 个月，绝不默认日期 | `SummerCalendarTest.datesMustBeProvidedAndOrdered_BR16` | implemented |
| AT-07 生成与公示分离 | 创建即 `DRAFT`；`POST /{id}/publish` 需 `plan:publish`（PRESIDENT/ADMIN），重复发布 409 `SUMMER_CALENDAR_STATE_INVALID`，发布后通知 `plan:read` 持有者 | `SummerCalendarTest.publishIsSeparateFromGeneration_AT07`（导师/会员 403） | implemented |
| AT-07 高年级/新生分档报名 | 名单复用 `contest`（`batch=SUMMER`）；`ContestService.checkPersonEligibility` 新增 `gradeBand`：`NEWBIE`=grade ≤ 1、`HIGH`=grade ≥ 2，未知档 400 | `SummerCalendarTest.registrationSplitsNewbieAndHighGradeBands_AT07` | implemented |
| TECH-11 数据范围 | 日历读接口按 `plan:read` 全局可见（学期级安排）；变更/发布均 GLOBAL 校验 | `SummerCalendarTest` 403 用例 | implemented |
| TECH-09 权限码 | 未新增（仍 65）：复用 `plan:read/write/publish` 与 `contest/registration` 既有码 | `node scripts/check-permissions.mjs` → 65 个一致；`RoutePermissionTest` | implemented |

已知偏差（须在 H2.4 评审确认，登记为 Q-B4-06..08）：

1. **Q-B4-06**：BR-14 模板是否允许按学期配置休息日（当前固定周日休息、周六下午活动）；如需「调休」「考试周停训」由临时变更承载并留因。
2. **Q-B4-07**：混合年级队伍（高年级+新生）的暑训报名档位未定义（BR-15 原文待确认），当前只支持单档赛事；确认后在 `eligibility.gradeBand` 增加 `MIXED` 语义。
3. **Q-B4-08**：暑训「名单」当前复用竞赛报名域（`contest.batch=SUMMER`，个人报名 + 年级档），未建独立 `summer_list` 表；若评审要求与竞赛报名解耦再拆表（不影响接口字段）。

### WP-P0-21 校赛成绩与奖项（追加 2026-11-29）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| FR-23 成绩录入与发布 | `contest/ContestResultService.java`：成绩先 `DRAFT`，`POST /contests/{id}/results/publish` 需 `result:verify` 且只发布 `DRAFT`，无待发布 → 409 `RESULT_NOTHING_TO_PUBLISH` | `ResultTest.rankingOrdersByRankNoAndPublishNeedsVerify`（导师 403、主席发布 2 条、二次发布 409） | implemented |
| DOM-14 正式成绩修订留原因与前后值 | `entry`：已发布成绩无原因 → 400 `RESULT_REVISION_REASON_REQUIRED`；`update` 写 `contest_result_revision`（`before_json`/`after_json`/`reason`）且 `revision_no+1`，原行只更新状态字段不删除 | `ResultTest.officialResultRevisionKeepsBeforeAndAfter_DOM14`（revision=2，`beforeJson` 含 rankNo 2、`afterJson` 含 rankNo 1） | implemented |
| FR-23 成绩导入幂等 | `POST /contests/{id}/results/import`：逐行校验（报名存在、属于本赛、状态已通过），有错误整批不写并返回错误行（NFR-05）；相同值计 `unchanged` 不产修订；变更计 `updated` | `ResultTest.importIsValidatedFirstThenIdempotent`（错误行 400 且零写入；重复导入 unchanged=2；改排名 updated=2） | implemented |
| DOM-34 奖项去重 + 人次分列 | `GET /contests/{id}/results/awards`：按 `award|awardLevel` 聚合，团队奖项计 1 项、`teamAwards` 单列，`personTimes` 按报名快照成员数累计 | `ResultTest.awardsDedupeTeamAwardAndCountPersonTimes_DOM34`（3 人团队 1 项奖 → totalAwards=1、personTimes=3） | implemented |
| Q-08 排名人工登记 | 只接收 `rankNo`/`score`，不做公式折算或自动交叉排序；列表按 `rank_no nulls last, score desc` | `ResultTest.rankingOrdersByRankNoAndPublishNeedsVerify`（先录第 2 名再录第 1 名，返回按名次） | implemented |
| 成绩只能登记已通过校内审核的报名 | `requireRegistration` + 状态白名单 `PENDING_EXTERNAL/CONFIRMED`，否则 409 `RESULT_REGISTRATION_NOT_APPROVED` | `ResultTest.resultEntryRequiresApprovedRegistrationAndResultWrite`（SUBMITTED 时 409；会员 403） | implemented |
| TECH-09 权限码 | 未新增（仍 65）：`result:write`（MRNTOR/PRESIDENT/ADMIN）、`result:verify`（PRESIDENT/ADMIN）、`contest:read` | `node scripts/check-permissions.mjs` → 65 个一致；`RoutePermissionTest` | implemented |

已知偏差（须在 H2.4 评审确认，登记为 Q-B4-09/10）：

1. **Q-B4-09**：FR-23「校赛总结」与公告未建独立表（当前由 `contest` 状态 `ARCHIVED` + 审计承载）；如评审要求结构化总结/公示，再补 `contest_summary` 表与审批。
2. **Q-B4-10**：成绩导入当前接受 JSON 行（`{registrationId,rankNo,score,award,awardLevel,evidenceFileId,reason}`），Excel/CSV 解析留待前端导出模板批次（WP-25 一并处理）；证据文件仅存 `evidence_file_id`，上传走既有附件接口。

### WP-P0-23 XCPC 赛季与网络预选赛（追加 2026-11-29）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| FR-26 同赛季多场预选赛 | `GET /api/v1/contest-seasons/{termId}`：按 `contest.season_term_id` 列出全部赛事，`roundCount`/`xcpcRoundCount`，每场带报名数、待外部确认数、成绩数 | `XcpcSeasonTest.seasonListsAllRoundsWithXcpcTeamSize`（2 轮 XCPC + 1 校赛 → roundCount=3、xcpcRoundCount=2）、`sameSeasonResultsArePerRound`（每场独立成绩计数） | implemented |
| BR-13 / DOM-12 队伍人数 | `ContestService.checkTeamEligibility`：`XCPC_NETWORK` 赛事在未显式配置 `teamSize` 时取 `rule_config.team.xcpc.size`（BLOCK，默认 3；非 BLOCK 不阻断） | `XcpcSeasonTest.xcpcTeamRegistrationRequiresThreeMembers_BR13`（2 人队 409，补到 3 人 200） | implemented |
| DOM-15 / AT-06 当场成员快照 | 报名时按 `version_no` 写 `contest_registration_member`，此后调队不改写旧版本；`GET /registrations/{id}/members` 返回当版快照 | `XcpcSeasonTest.roundSnapshotIsFrozenAfterRosterChange_DOM15`（加第 4 人后旧快照仍 3 人且姓名不变；第二场需重新确认队伍） | implemented |
| FR-26 成绩证据 | `ContestResultService.assertEvidence`：`evidence_file_id` 必须存在于 `file_object`，否则 400 `EVIDENCE_FILE_NOT_FOUND`（避免 FK 500） | `XcpcSeasonTest.resultEvidenceMustExistAndRevisionKeepsHistory`（随机 UUID 400；发布后修订 revision=2 且留原因） | implemented |
| Q-08 排序未定 | 只存人工 `rank_no`/`score`，不做自动折算或赛站交叉排序 | `ResultTest.rankingOrdersByRankNoAndPublishNeedsVerify` | implemented |
| TECH-09 权限码 | 未新增（仍 65）：赛季读用 `contest:read`，成绩证据登记沿用 `result:write` | `node scripts/check-permissions.mjs` → 65 个一致；`RoutePermissionTest` | implemented |

已知偏差（须在 H2.4 评审确认，登记为 Q-B4-11/12）：

1. **Q-B4-11**：XCPC 队伍人数规则若在赛季中调整（如从 3 改 4），已报名队伍的旧快照不重算；当前策略是「旧版本不动、重报生成新版本」，如需强制重报需额外动作。
2. **Q-B4-12**：Q-08 的赛站选择顺序/交叉排序未确认，赛季视图只汇总场次与状态，不提供自动出线计算；确认后在 `season()` 增 `advance` 字段与审批。
### WP-P0-25 报表与导出（追加 2026-11-29）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| FR-30 统计与导出 | `GET /api/v1/exports/catalog`（4 个数据集：成员/队伍/考勤/成绩）、`POST /api/v1/exports` 申请、`GET /{id}/download` 下载（APPROVED 惰性生成 CSV） | `ExportTest.catalogListsReportsAndValidatesRequests_DATA13`（SECRET/XLSX/伪造 scope 400、无权限 403）、`downloadBeforeApprovalIsRejectedThenGeneratesSignedCsv_DATA12` | implemented |
| DATA-12 导出授权与审计 | 申请 `export:request`、审批 `export:approve`、下载 `export:download` 三权分离；`audit_log` 记 `export.request/approve/generate/download/fail`（含类型、筛选、行数） | `ExportTest.requesterCannotApproveOwnExport_I07`、`rejectRequiresReasonAndBlocksDownload` | implemented |
| DATA-13 导出与页面同源同权限 | `ExportService.request` 冻结 `scope_json`（GLOBAL 或 personId），生成时按同一 SQL 范围子句追加过滤，客户端不可注入范围 | `ExportTest.scopedExportOnlyContainsOwnRows_TECH11`（SELF 申请仅 1 行）、`onlyRequesterOrGlobalDownloaderMayFetch`（他人 403） | implemented |
| TECH-11 范围过滤进 SQL | 四个数据集均在 SQL 层追加 `person_id = ?` 或队伍子查询/所在队集合，分页接口同源 | 同上 `scopedExportOnlyContainsOwnRows_TECH11` | implemented |
| TECH-09 权限码 | 未新增（仍 65）：导出三权沿用 `export:request/approve/download`，报表数据沿用 `report:read` | `node scripts/check-permissions.mjs` → 65 个一致；`RoutePermissionTest` | implemented |

已知偏差（须在 H2.4 评审确认，登记为 Q-B4-13/14）：

1. **Q-B4-13**：导出为「审批后首次下载时惰性生成」，未建后台线程轮询；接口语义按 `PENDING/APPROVED/COMPLETED/REJECTED/FAILED` 保留异步状态，后续可平滑替换为 `@Scheduled` worker。
2. **Q-B4-14**：本地 Maven 仓库无 Apache POI，本期仅支持 CSV；`format=XLSX` 返回 400 `EXPORT_FORMAT_UNSUPPORTED`，需要 Excel 时再引入依赖并登记计划变更。
## 11. B5 条款对照（WP-P0-26，2026-11-29）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| TECH-09 权限码三方一致 | 未新增（仍 65）；`PermissionCode` / `packages/shared/src/permissions.ts` / `docs/security/权限矩阵.md` 同步 | `node scripts/check-permissions.mjs` → 65 个一致 | implemented |
| NFR-02/03 + AT-11 越权拒绝 | `security/PermissionRegressionTest`：11 角色 `GET /auth/me` 权限集合基线（mustHave/mustNotHave，覆盖 B4 新增 `contest:*`/`registration:*`/`result:*`/`export:*`/`report:*`）；会员访问 `/roles`、`/accounts`、`/exports/all`、导出审批 403；队长/理事会读管理资源 403；未认证 401 `UNAUTHENTICATED` | `PermissionRegressionTest` 5 例全过；`AuthorizationTest`、`FileAccessTest` | implemented |
| ENG-07 系统管理员不替业务角色审批 | SYSADMIN 对 `export:approve`、`application:review`、`result:verify` 均 403；权限基线断言其不含 `export:approve`/`application:review`/`result:verify`/`plan:approve`/`plan:publish`/`team:approve` | `PermissionRegressionTest.sysadminCannotApproveBusinessActions_ENG07` | implemented |
| AT-01..14 验收矩阵 | `docs/plan/AT-MATRIX.md`：每条 AT 列出服务端测试类/方法与浏览器 e2e 状态 | 服务端 11 条有证据（01/02/03/04 寒假/06/07/08/10/11/12/13）；05/09/14 属 P1 或 WP-17 | implemented |

已知偏差（须在 H2.5 确认，登记为 Q-B5-01/02）：

1. **Q-B5-01**：浏览器端 e2e 全部未执行（`apps/web` 只有健康检查页）；AT 状态不得改为 `verified`，待前端页面批次按 `AT-MATRIX.md` 逐条补 `e2e/at-xx.spec.ts`。
2. **Q-B5-02**：权限码实际名称是 `role:assign`（不是 `role:write`），SOFTWARE 文档与种子一致；回归测试曾按错误名称失败一次，已按实际枚举修正，无遗留偏差。

## 12. B6 条款对照（2026-11-29，新生培养 FR-15）

| 条款 / 需求 | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| FR-15 课程计划/讲师/课件/直播录屏/签到/反馈/总结 | `newbie/NewbieService.java`（计划 create/submit/approve，课程 add/update，签到 attendance/self，反馈/总结，stats）、`newbie/NewbieController.java` 13 路由、`V9__b6_newbie.sql` 5 表 | `NewbieTest` 6 例 | implemented |
| BR-05 计划两周内、部长审批、备案抄送 | `NewbieService.create` 对 `term.start_date+14` 生成提示；`approve` 写 `approved_by/approved_at/filed_at` 并通知 `plan:approve` 持有者办理备案（抄送对象待确认） | `NewbieTest.planCreateAndApprove_BR05` | implemented（Q-B6-01 备案载体待确认） |
| BR-06 次数/单次时长/周数分别统计 | `NewbieService.stats` 返回 `sessionCount/totalMinutes/minSessionMinutes/maxSessionMinutes/weeksCovered`，不足只入 `warnings` 不阻断 | `NewbieTest.sessionDurationAndCountStats_BR06` | implemented |
| BR-07 反馈 3 个工作日与逾期 | `dueDate(endsAt)` 跳过周末计 3 个工作日；`feedback`/`summary` 返回 `dueAt/overdue`；`stats.feedbackExpected/submitted/overdue`、`summaryMissing` | `NewbieTest.feedbackDeadlineAndOverdue_BR07` | implemented（读取时计算，不引入调度器） |
| 材料完整性 | `stats.materialsTotal/materialsMissing`；`material_file_id` 外键到 `file_object` | `NewbieTest.summaryOnceAndMaterialCompleteness` | implemented |
| 权限 | 复用 `plan:read/plan:write/plan:approve`，未新增权限码（仍 65） | `NewbieTest.permissionsEnforced`；`RoutePermissionTest` | implemented |
| FR-16 / BR-08 / BR-09 / AT-05 | 随计划变更 01 移入 P1（综合评价、分组、师徒互选、指导记录） | — | deferred |

已知偏差（登记 Q-B6-01/02/03）：

1. **Q-B6-01**：BR-05「理事会备案、抄送培训部」未建备案单，以 `filed_at` + 审计 + 通知留痕；备案载体与抄送部门名称待确认。
2. **Q-B6-02**：BR-07 的 3 个工作日按「自然日 + 跳过周末」计算，未接校历节假日。
3. **Q-B6-03**：BR-06 未达 8 次或单次不足 90 分钟只提示不阻断（红线 3「阈值只提示」）。
## 13. B7 前端批次对照（2026-11-29 交付；2026-11-30 H2.9 确认，B7 关闭）

| 条款 / WP | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| WP-P0-27 前端基座 | `apps/web/src/api.ts`（Bearer + 401 静默 refresh + `{code,message}` 错误）、`apps/web/src/auth.tsx`（AuthProvider、`can()`）、`apps/web/src/components/Shell.tsx`（按 `me.permissions` 过滤导航）、`apps/web/src/pages/LoginPage.tsx`、`HomePage.tsx`、`PermissionsPage.tsx`、hash 路由 | `node node_modules/typescript/bin/tsc --noEmit` 通过；`node node_modules/vite/bin/vite.js build` 通过（239 kB / gzip 75 kB） | implemented |
| AT-01/02/10 页面路径（WP-P0-28，e2e 通过） | `apps/web/src/pages/ProfilePage.tsx`、`RegistrationsPage.tsx`、`ApplicationsPage.tsx`、`ApprovalsPage.tsx`、`NotificationsPage.tsx`；导航按 `profile:read:self`/`member:read`/`application:read:self`/`approval:read`/`notification:read:self` 过滤 | `tsc --noEmit` 通过；`vite build` 通过；`at-01`/`at-02`/`at-10` 通过 | implemented（页面与 e2e 均通过） |
| AT-03/04 页面路径（WP-P0-29） | `apps/web/src/pages/TeamsPage.tsx`（建队/成员/提交/审核/公示）、`TasksPage.tsx`（创建/分配/完成率口径/寒假模板）、`AttendancePage.tsx`（场次/本人签到/代录/汇总/修订） | `tsc --noEmit` 通过；`vite build` 通过；`at-01`/`at-02`/`at-10` 通过 | implemented（页面与 e2e 均通过） |
| AT-06/07/08/12 页面路径（WP-P0-30） | `apps/web/src/pages/ContestsPage.tsx`（竞赛列表/创建/个人或团队报名/校内审核/外部确认/报名统计分列/成绩录入与发布/奖项去重与人次）、`NewbiePage.tsx`（培训计划/课程/本人签到/反馈/次数与单次时长分列统计）、`ExportsPage.tsx`（导出目录/申请/驳回原因/审批/惰性生成后下载） | `tsc --noEmit` 通过；`vite build` 通过（51 modules / 295.70 kB，gzip 86.93 kB）；`at-06`/`at-07`/`at-08`/`at-12` 通过 | implemented（页面与 e2e 均通过） |
| AT-01..14 浏览器 e2e（WP-P0-31，H2.9 通过） | `e2e/playwright.config.ts`、`e2e/tests/support/api.ts`、`e2e/tests/at-*.spec.ts`；Playwright 1.56.1 + chromium，后端 H2 内存库、前端 Vite 5173 | `cd e2e; node node_modules/@playwright/test/cli.js test` → 10 通过 / 4 skip（AT-05/09 属 P1、AT-13 缺目录页、AT-14 属 P1），见 `docs/plan/AT-MATRIX.md` v1.1 | implemented |

已知偏差（登记 Q-B7-01/02/03）：

1. **Q-B7-01**：Playwright 与浏览器二进制需联网安装，本地未装；e2e 在 CI 安装运行。
2. **Q-B7-02**：页面视觉沿用现有 `styles.css`，未做设计稿评审。
3. **Q-B7-03**：前端不缓存业务数据、不做离线草稿。
4. **Q-B7-04**：~~暑训日历只有接口、无前端页面~~ → **已关闭（2026-11-30）**：`apps/web/src/pages/SummerPage.tsx` 提供生成/查看/变更/公示，e2e `p0-gap-pages.spec.ts` 第 1 例通过。
5. **Q-B7-05**：~~附件上传/签名下载未建~~ → **已关闭（2026-11-30）**：`apps/web/src/pages/AttachmentsPage.tsx`（sha256 与签名链接展示）+ e2e 第 2 例通过。
6. **Q-B7-06**：~~成员端看不到本人报名状态~~ → **已关闭（2026-11-30）**：`ContestsPage` 增「我的报名」卡片（`GET /registrations/mine`，返回 `PageResponse`，状态区分校内审核与主办方确认），e2e 第 4 例通过。
7. **Q-B7-07**：退出告知期只对 `TEAM_MEMBER` 生效，e2e 需先走一次「转入集训队」；普通会员退出不阻断属预期。
8. **Q-B7-08**：AT-12 的「恢复备份」未实现（无备份/恢复端点），仅覆盖考勤修订、成绩导入与导出审计。

## 14. B8 管理域页面与备份收尾对照（2026-11-30 交付；H2.10 确认，B8 关闭）

| 条款 / WP | 落地位置 | 验证 | 状态 |
|---|---|---|---|
| WP-P0-32 组织管理页（FR-01/AT-02 页面路径） | `apps/web/src/pages/OrgPage.tsx`（部门/岗位/届次/学期 + 任职与结束任职，`org:read`/`org:write`/`position:assign`） | `tsc --noEmit` 通过；`vite build` 通过（55 modules / 329.41 kB，gzip 94.23 kB） | implemented |
| WP-P0-32 算法目录页（FR-06/37/38，AT-13） | `apps/web/src/pages/CategoryPage.tsx`（三级树、父级仅 stage<3、停用/合并/前置均填原因） | e2e `at-13-category-problem.spec.ts`：三级创建、第四级 400 `CATEGORY_DEPTH_EXCEEDED`、成环 409 `CATEGORY_RELATION_CYCLE` 通过 | verified（H2.10 通过） |
| WP-P0-32 题目与标签页（FR-07/40，AT-13） | `apps/web/src/pages/ProblemsPage.tsx`（分页检索、仅三级叶分类可作主/次算法、标签勾选与标签 CRUD、停用） | e2e 同一 spec：恰一主算法 400 `PRIMARY_ALGORITHM_REQUIRED`、题目列表出现新题，通过 | verified（H2.10 通过） |
| WP-P0-32 系统管理页（FR-01/账号/角色/规则/审计） | `apps/web/src/pages/AdminPage.tsx`（账号停用启用与重置密码、角色授权授予撤销、规则 BLOCK/WARN 中文、审计过滤、备份） | `tsc --noEmit` 通过；e2e 备份段通过 | implemented |
| WP-P0-33 逻辑备份（NFR-06/AT-12） | `apps/api/src/main/resources/db/migration/common/V10__b8_backup.sql`（`backup_snapshot`）、`system/BackupService.java`（50 表白名单、JSON+sha256、表集/行数校验、审计 `system.backup.create|verify`）、`system/BackupController.java`（`GET|POST|POST /{id}/verify`，`system:config`） | `BackupTest` 4 例（创建/校验/仅 SYSADMIN/未知 404）+ e2e `AT-12 备份生成与恢复前校验` | verified（H2.10 通过） |
| AT-12 备份段 | `e2e/tests/at-13-category-problem.spec.ts` 第 2 例：SYSADMIN 登录 → 系统管理 → 新建备份 → 校验 → 断言「校验通过」与「附件 sha256 与记录一致」 | 全量 e2e 12 通过 / 4 skip | verified（覆盖式恢复见 Q-B8-01） |

已知偏差（登记 Q-B8-01/02）：

1. **Q-B8-01**：备份只做「生成 + 恢复前校验」，覆盖式在线恢复不做（需停机窗口），由 `docs/ops` 部署 runbook 人工执行并留审计；恢复演练在 H5 前补。
2. **Q-B8-02**：~~题目批量导入属 P1、前端导入页未建~~ → **已关闭（2026-11-30）**：`ImportService.KINDS` 已含 MEMBER/ATTENDANCE/RESULT/PROBLEM，`apps/web/src/pages/ImportPage.tsx` 提供预检/入账/错误清单下载，e2e 第 3 例通过。
## 15. P1-1 题库与检索条款对照（2026-11-30，H2.11 已确认，BATCH P1-1 关闭）

| 条款 | 落地 | 证据 |
| --- | --- | --- |
| FR-42 未审核不进正式题单 | 非 problem:write 侧检索与导出强制 review_status = 'APPROVED' | ProblemService.search/exportCsv 的 !scopeGuard.has("problem:write") 分支；ProblemSearchTest 读者仅见 APPROVED |
| FR-42 自审被拒 | review 校验 createdBy == actor → 403 SELF_REVIEW_DENIED | ProblemService.review；ProblemReviewTest |
| FR-42 修订留前后快照 | APPROVED 后更新必须带 reason，version_no+1 并写 problem_version.snapshot | ProblemService.update/recordVersion；ProblemReviewTest.approvedRevisionNeedsReasonAndKeepsVersionHistory |
| FR-41 错误行可下载重传 | ImportService 预检产出 import_row_error，GET /imports/{id}/errors.csv | ProblemImportHandler、ProblemImportExportTest |
| FR-41 导入提示条（DOM-32） | 预检分列「成功/重复/错误」，apply 幂等（已存在题目跳过并计 skipped） | ProblemImportExportTest.importIsIdempotentAfterApply |
| FR-44 组合检索 | 分类（含子类）/难度/来源/有题解/完成状态/关键词组合过滤 | ProblemService.search；ProblemSearchTest |
| FR-44 保存视图 | problem_view 个人视图，同名 409、他人删除 403 | ProblemService.saveView/deleteView；ProblemSearchTest |
| FR-43 未评估 | 无 task_assignment → assessed=false、rate=null，前端显示「未评估」 | ProblemService.stats；ProblemStatsTest |
| FR-43 可下钻 | 分类 → 题目明细、人员下钻 personStats（需 report:read 且范围校验） | ProblemService.personStats；ProblemStatsTest |
| FR-39 学习路线 | 递归前置 + 目标 + 直接后继，visited 防环；环路写入 409 CATEGORY_RELATION_CYCLE | CategoryService.route；CategoryRouteTest |
| TECH-09 权限码 | 复用既有 problem:read/problem:write/import:write/report:read，仍 65 码 | 
ode scripts/check-permissions.mjs |

已知偏差与待确认：

- **Q-P1-04**：题解只存 problem.solution_url 链接，题解文本/附件表属 FR-08（P1-4），未在本批建表。
- **Q-P1-05**：export_job 的 PROBLEMS 类型未新增（题目导出走同步 GET /problems/export.csv，>5000 行 400 EXPORT_TOO_LARGE）；是否并入异步导出中心待 P1-2 评审确认。
- **Q-P1-06**：导入模板列固定为 标题,来源,主算法编码,链接,难度,题面，标签与次算法暂不导入（登记 P1-3 题单/标签增强）。

## 16. P1-2 培养与考核条款对照（2026-11-30，H2.12 经 owner 授权确认）

| 条款 | 落地 | 代码 / 迁移 | 测试 | 状态 |
| --- | --- | --- | --- | --- |
| FR-13 能力测评（P1） | 维度=顶层算法分类（`parent_id is null`），题目按主算法归属汇总、比赛取 PUBLISHED 最佳名次，无数据维度为 null 并提示 | `ability/AbilityService.java`、`ability/AbilityController.java`、`V12__p1_assessment.sql` | `AbilityTest` 4 例、e2e `p1-training-assessment` | implemented |
| FR-14 考核评优（P1） | 规则 JSON（权重和=1、阈值递减）+ 版本发布只读；按学期运行生成结果（任务/出勤/比赛），阈值分级，未达标只给建议文本 | `review/AssessmentService.java`、`review/AssessmentController.java` | `AssessmentTest` 4 例 | implemented |
| FR-16 综合评价与师徒（P1） | 潜力等级 HIGH/NORMAL/LOW 一人一学期一条；拔高容量 3（第 4 名 409 `MENTOR_CAPACITY_EXCEEDED`）、普及 5–7 只提示；双向选择 ACCEPT→CONFIRM→指导记录 | `newbie/NewbieProfileService.java`、`mentorship/MentorshipService.java` | `MentorshipTest` 4 例、`NewbieProfileTest` 4 例、e2e AT-05 | implemented（AT-05 verified） |
| FR-17 选拔与潜力档案（P1） | 内部选拔录入名次/分数，确认时按 `AUTO_SELECT=15` 推荐并把前 15 名置 selected；潜力档案 + 非竞赛发展记录（PROJECT/SERVICE/CONTRIBUTION/OTHER） | `newbie/NewbieProfileService.java`、`V12__p1_assessment.sql` | `NewbieProfileTest` 4 例 | implemented |
| BR-08 约 15 名进入拔高 | `AUTO_SELECT=15` 且确认时返回说明；不阻断 | `newbie/NewbieProfileService.confirmSelection` | 同上 | implemented |
| BR-09 拔高 ≤3 / 普及 5–7 | 建组与邀请双重校验容量；普及偏离返回 warnings（不阻断） | `mentorship/MentorshipService.java` | `MentorshipTest`、e2e AT-05 | implemented |
| AT-05 第 4 名徒弟被阻断 | 三态确认后再次校验容量 | `MentorshipService.request/confirm` | `MentorshipTest`、`p1-training-assessment` | verified |
| DOM-23 考核结果留原始数据 | `assessment_result.raw_json` 存任务/出勤/比赛明细 | `V12__p1_assessment.sql` | `AssessmentTest` | implemented |
| DATA-09 规则版本可追溯 | `assessment_rule.version_no` + `POST /rules/{id}/versions` | `review/AssessmentService.java` | `AssessmentTest` | implemented |
| TECH-09 权限码不膨胀 | 复用 `member:assess`/`member:read`/`member:write`/`profile:read:self`/`report:read`，仍 65 码 | `scripts/check-permissions.mjs` | 65 一致 | implemented |
| Q-P1-2-01 维度定义 | 顶层算法分类，不建维度字典（如需维度权重另见 Q-P1-2-03） | `ability/AbilityService.dimensions()` | — | 待确认 |
| Q-P1-2-02 自动分公式 | `min(100, 20*sqrt(题数)) + 比赛奖励 10（名次≤3）`，人工分优先 | `ability/AbilityService.autoScore` | `AbilityTest` | 待确认 |
| Q-P1-2-03 规则 JSON 口径 | `weights{attendance,tasks,contest}` 和=1；`thresholds{excellent,good,qualified}` 递减；`observingBelow` | `review/AssessmentService.validateRule` | `AssessmentTest` | 待确认 |
| Q-P1-2-04 未达标处理 | 只生成建议文本，不改 membership/评审结论 | `AssessmentService.suggestion` | — | 待确认 |
| Q-P1-2-05 BR-08 人数 | 推荐 15 名，超出/不足返回说明，不阻断 | `NewbieProfileService.confirmSelection` | `NewbieProfileTest` | 待确认 |
| Q-P1-2-06 无学期归属成员 | `GET /ability/me` 无 termId 时回退最近学期（`latestTerm`），不报 400 | `ability/AbilityService.report/latestTerm` | e2e `p1-training-assessment` | 待确认 |

## 17. P1-3 报名与备战条款对照（2026-11-30，owner 授权自主推进）

| 条目 | 落地 | 代码 | 测试 |
|---|---|---|---|
| FR-25 补正与版本 | 被拒/待审报名可补正重提，版本号 +1、修订留原因与前后表单 | `contest/ContestService.supplement/revisions`、`V13` `contest_registration_revision` | `SeasonTest.correctionResubmitsAndKeepsRevisionHistory_FR25` |
| FR-25 校内 ≠ 主办方 | 审核通过只到 `PENDING_EXTERNAL`，外部确认后才 `CONFIRMED`（DOM-28） | `ContestService.review/externalConfirm` | `ContestTest.internalApprovalIsPendingExternalNotSuccess_AT08`、e2e AT-08 |
| FR-27 人工排序 | 公式未确认（Q-08），只登记名次/入选/依据；确认后冻结 | `season/SeasonService.createRanking/addEntry/confirmRanking` | `SeasonTest.rankingIsManualAndLocksAfterConfirmation_FR27` |
| FR-27 名额上限 | 分配队伍数超过名额 → 409 `STATION_QUOTA_EXCEEDED`，不超额入库 | `SeasonService.allocate` | `SeasonTest.allocationCannotExceedStationQuota_FR27`、e2e `p1-season` |
| FR-28 每周模拟赛 | 近 7 天模拟赛 <3 只提示（BR-17），模拟赛关联阵容/成绩/复盘 | `SeasonService.preparations/addMock` | `SeasonTest.mockRecordsDriveWeeklyHint_FR28_BR17` |
| FR-28 赛站资料与总结 | 资料按赛站归档、总结按（学期,赛站）唯一 upsert | `SeasonService.addMaterial/materials/upsertSummary/summary` | `SeasonTest.mockRecordsDriveWeeklyHint_FR28_BR17` |
| 权限 | 赛季读 `contest:read`、写 `contest:write`，未新增权限码（65 不变） | `SeasonController` | `SeasonTest.seasonWritesAreRestrictedToContestWriters_ENG07` |
| Q-P1-3-01 排序公式 | 未确认，全部人工登记名次与依据（沿用 Q-08） | `season_ranking.method=MANUAL` | — |
| Q-P1-3-02 名额分配口径 | 教练/负责人手工选定队伍，不自动按排序选（公式未定） | `SeasonService.allocate(teamIds)` | — |
| Q-P1-3-03 模拟赛提示阈值 | 3 次/周为提示项，不阻断、不自动处罚 | `RECOMMENDED_MOCKS_PER_WEEK` | — |
| Q-P1-3-04 补正次数 | 未限制次数，每次留版本与原因；如设上限需确认 | `supplement` | — |

## 18. P1-4 题单与团队协作条款对照（2026-11-30，owner 授权自主推进）

| 条目 | 落地 | 代码 | 测试 |
|---|---|---|---|
| FR-08 题单发布保留版本 | 仅 DRAFT 可改；`publish` 写 `problem_set_version.snapshot` 并置 PUBLISHED，已发布再改 409 `PROBLEM_SET_PUBLISHED` | `problemset/ProblemSetService.create/update/publish/versions`、`V14__p1_teamwork.sql` | `ProblemSetTest` 2 例、e2e `p1-teamwork` |
| FR-08 按对象分配 | 分配目标 PERSON/GROUP/TEAM，重复分配 409 `PROBLEM_SET_ASSIGNMENT_EXISTS`；`GET /problem-sets/mine` 只返回已发布且分给本人/本队 | `ProblemSetService.assign/mine` | `ProblemSetTest`、e2e `p1-teamwork` |
| FR-20 团队分工 | 一人可负责多个知识点，先删后插；非队内成员 400 `TEAM_DIVISION_MEMBER_INVALID` | `teamwork/TeamWorkService.assignDivision` | `TeamWorkTest`、e2e `p1-teamwork` |
| FR-20 团队能力报告 | 按成员统计任务 assigned/completed/rate，未分工或覆盖不足给出 warnings；队长可在 `team:read` 范围读取 | `TeamWorkService.report` | `TeamWorkTest`、e2e `p1-teamwork` |
| FR-22 一场训练赛关联阵容/成绩/复盘 | `team_mock` 记录 formation 快照与 `formationSize`；阵容与当前 roster 不一致只提示不阻断 | `TeamWorkService.createMock`、`V14` `team_mock` 扩展列 | `TeamWorkTest`、e2e `p1-teamwork` |
| FR-22 检查清单与是否完成全程 | `checklist_json` 中 false 项与 `full_match=false` 计入 warnings（不阻断） | `TeamWorkService.createMock` | `TeamWorkTest.mockRecordsRosterChecklistAndMeetingAnalysis` |
| FR-22 赛前会议/赛后分析 | `PUT /team-mock-sessions/{id}/notes` 写 meeting/analysis/review 并审计 | `TeamWorkService.updateNotes` | 同上 |
| 权限 | 题单写 `problem:write`、读 `problem:read`；分工 `team:manage`/`team:read`；模拟赛 `contest:write`/`contest:read`；未新增权限码（65 不变） | `ProblemSetController`、`TeamWorkController` | `ProblemSetTest`/`TeamWorkTest` 403 用例、`check-permissions.mjs` |
| Q-P1-4-01 题解形态 | 题单引用既有题目（`problem_set_item`），题解仍为 `problem.solution_url` 链接（Q-P1-04）；结构化题解表未建 | `V14` | — |
| Q-P1-4-02 分配对象范围 | GROUP 暂以 ID 引用（指导小组模型在 P1-2 `mentor_group`），未做对象选择器校验存在性 | `ProblemSetService.assign` | — |
| Q-P1-4-03 模拟赛提示强度 | 阵容/清单/全程均只提示，不阻断保存，不自动处罚（BR-17 未确认阈值） | `TeamWorkService.createMock` | — |
## 19. P2 扩展域条款对照（2026-11-30，owner 授权自主推进）

| 条目 | 落地 | 代码 | 测试 |
|---|---|---|---|
| FR-31 双审批阈值 | `JOINT_THRESHOLD = 500`：金额 >500 生成 PRESIDENT + ADVISOR 两条待批；≤500 仅 PRESIDENT | `finance/FinanceService.submit`、`V15` `finance_approval` | `FinanceTest`、e2e `p2-governance` |
| FR-31 共同审批与结论 | 任一 REJECT → REJECTED；全部 APPROVE → APPROVED；否则保持 PENDING；每次决定写审计并通知申请人 | `FinanceService.decide` | `FinanceTest` |
| FR-31 不得自批 | `assertNotSelf(created_by)` → 403 `SELF_APPROVAL_DENIED` | `FinanceService.decide` | `FinanceTest`、e2e `p2-governance` |
| FR-31 公示 | `finance_disclosure` 按学期公示收支说明；`summary` 只统计 APPROVED 并按分类汇总 | `FinanceService.disclose/disclosures/summary` | `FinanceTest` |
| FR-32 台账与盘点 | 资产编号唯一；盘亏（MISSING）将资产置 RETIRED；盘点关闭后不可再登记或重复关闭（409） | `asset/AssetService.recordLine/closeInventory` | `P2Test`、e2e `p2-governance` |
| FR-33 校方批准门禁 | 未登记校方批准资料（`schoolApprovalRef` 空）→ 409 `ACTIVITY_SCHOOL_APPROVAL_REQUIRED`，不得标为可开展；登记后才可 APPROVED 并总结 | `activity/ActivityService.approve/finish` | `P2Test`、e2e `p2-governance` |
| FR-34 一人一票与结果 | 仅 PUBLISHED 可投票；重复投票 409 `ELECTION_BALLOT_EXISTS`；关闭时按票数写 `election_result.ranked` | `governance/GovernanceService.vote/close/results` | `P2Test`、e2e `p2-governance` |
| FR-35 自愿与可见范围 | 仅本人可写；SELF 范围他人读取 403 `MBTI_NOT_VISIBLE`；16 型与 SELF/ADVISOR/PUBLIC 校验；代码注释与文档均声明不作为资格/能力依据 | `mbti/MbtiService` | `P2Test`、e2e `p2-governance` |
| FR-36 推荐解释与人工调整 | 按顶层分类完成率取 ≤3 个薄弱项，候选题排除已完成/APPROVED 之外的题；每项 `reason` 含完成率；HIDE 排除、PIN 优先，调整必须写原因 | `recommendation/RecommendationService` | `P2Test`、e2e `p2-governance` |
| 权限 | 财务读 `report:read`、写 `profile:read:self`（自建报销）/`member:write`（公示）；资产/活动/治理写 `member:write`；MBTI `profile:read:self`/`member:read`；推荐 `profile:read:self`/`report:read`/`problem:write`；**未新增权限码（65 不变）**；OFFICE 种子补 `member:write` 以承担办公室职责 | `SeedRunner.rolePermissions`、各控制器 | `FinanceTest`/`P2Test` 403 用例、`check-permissions.mjs` |
| 统计口径 | 财务汇总只计 APPROVED 并单列待批数；盘点按 PRESENT/MISSING/DAMAGED 分列 | `FinanceService.summary`、`AssetService.inventories` | `FinanceTest`、`P2Test` |
| Q-P2-01 凭证形态 | `voucher_file_id` 引用 `file_object`，上传走既有 `file:upload`；不内嵌凭证二进制 | `V15`、`FileService` | — |
| Q-P2-02 盘点修正 | 盘点关闭后不允许改判；如需修正应新开盘点（保留历史），避免改写已备案结果 | `AssetService.closeInventory` | — |
| Q-P2-03 校方批准登记 | 批准编号与时间为人工登记字段，不与校方系统对接（范围外） | `activity/ActivityService.approve` | — |
| Q-P2-04 MBTI 用途 | 仅记录与授权展示，不进入任何选拔、考核、推荐计算，符合「阈值只提示/不作依据」红线 | `mbti/MbtiService` | — |

## 20. P0 缺口页面与 CI e2e 收尾（2026-11-30，owner 授权自主推进）

| 缺口 | 落地 | 代码 / 配置 | 验证 |
|---|---|---|---|
| 暑训日历页（Q-B7-04） | 学期下拉、生成BR-14模板、按日查看、临时变更必填原因、公示（`plan:publish`） | `apps/web/src/pages/SummerPage.tsx`、`Shell.tsx` 导航「暑训日历」 | e2e `p0-gap-pages.spec.ts` 第 1 例 |
| 附件上传与签名下载（TECH-13/Q-B7-05） | multipart 上传、sha256/大小/可见性展示、签名链接打开 | `apps/web/src/upload.ts`（`upload`/`downloadBlob`/`saveBlob`）、`AttachmentsPage.tsx` | e2e 第 2 例（断言 64 位 sha256 与「打开签名下载链接」） |
| 批量导入页（Q-B8-02/FR-41） | 类型 MEMBER/ATTENDANCE/RESULT/PROBLEM，预检→错误行→错误清单下载→入账 | `apps/web/src/pages/ImportPage.tsx` | e2e 第 3 例（`INVALID_STUDENT_NO`、错误清单按钮） |
| 成员端本人报名状态（Q-B7-06） | 「我的报名」卡片：竞赛/对象/状态/版本/提交时间，注明校内审核 ≠ 主办方确认 | `apps/web/src/pages/ContestsPage.tsx` | e2e 第 4 例 |
| CI e2e（Q-B7-01） | Playwright job：pnpm 安装、`apps/web` 构建、后台 API（H2）+ Vite、`npm ci` + chromium、跑全量、失败上传报告与 api.log | `.github/workflows/e2e.yml` | 本地同步骤已验证（e2e 31 通过 4 skip） |

口径与遗留：

1. `GET /registrations/mine` 返回 `PageResponse{items,...}`，前端按 `page.items` 读取（曾误当数组导致白屏，已在 e2e 回归中修正）。
2. 附件上传不能复用 `api()`（它会为有 body 的请求补 `application/json`），统一走 `upload.ts` 的 multipart 助手。
3. 导入预检要求 MEMBER 模板包含 `学号,姓名,邮箱,电话,专业,年级` 六列，缺列返回 400 `IMPORT_HEADER_MISSING`。
4. CI e2e job 与本地一致使用 H2 内存库，不需要 PostgreSQL/Docker；失败产物保留 7 天。

## 21. 发布准备（H3/H5，2026-11-30）

| 交付 | 文件 | 内容 | 状态 |
|---|---|---|---|
| 部署手册 | `docs/ops/DEPLOY.md` | 单机部署（jar + Nginx + PostgreSQL）、生产必填环境变量、首次部署与升级/回滚、最小权限 SQL、安全基线、故障排查、H5 门禁 | implemented（PG 实库执行待试运行环境） |
| 备份与恢复手册 | `docs/ops/BACKUP-RESTORE.md` | 应用级快照（`/system/backups` 生成/列表/校验，50 表 JSON + SHA-256）、`pg_dump` + 附件每日备份、恢复演练步骤与判据、停机恢复流程与禁止项 | implemented（恢复演练待执行） |
| 操作手册 | `docs/ops/MANUAL.md` | 11 角色职责与权限、入会/注册/队伍/任务/考勤/新生/暑训/竞赛/成绩/导出导入/管理域的操作路径、常见问题、AT-01..14 入口映射 | implemented |
| 发布检查单 | `docs/plan/RELEASE-CHECKLIST.md` | 代码构建、迁移、AT/e2e、安全、备份、文档、运维、发布动作、已知限制（9 类 Q 项） | implemented（5 项待试运行/签字） |
| B1/B2 评审包 | `docs/plan/REVIEW-B1B2.md` | B1（WP-P0-06..10/24）与 B2（WP-P0-11..14）门禁条目、测试证据、已知偏差、签字栏 | 待 owner 签字（不代签） |

说明：发布文档不改变任何 FR/WP 状态；B1/B2 的 `implemented`/`review` 保持原样，直到 `REVIEW-B1B2.md` 签字。
