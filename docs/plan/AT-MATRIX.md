# AT 验收矩阵（WP-P0-26 产出）

- 版本：v1.0（2026-11-29）
- 用途：把 `docs/plan/TRACEABILITY.md` §3 的 AT-01..14 逐条落到可执行证据；服务端一列可在本仓库直接打开，浏览器列在 `apps/web` 页面批次启动后逐条补 `e2e/at-xx.spec.ts`。
- 说明：浏览器 e2e 未执行不等于 AT 通过；本表只记录「服务端已验证 / 待前端」的真实状态。

| AT | 场景 | 服务端证据 | 浏览器 e2e |
| --- | --- | --- | --- |
| AT-01 | 竞赛类/综合管理类入会申请分别处理，学号不重复 | `application/ApplicationFlowTest`（双路径、7 态、重复学号 409） | 待前端批次（`e2e/at-01.spec.ts`） |
| AT-02 | 会员+任职+队长，任期结束权限调整、历史保留 | `org/OrgAssignmentTest`（结束任职回收角色、轨迹保留） | 待前端批次（`e2e/at-02.spec.ts`） |
| AT-03 | 多算法周任务 + 重复/待核实成绩；三级下钻 | `task/TaskTest`（待核实不计分、去重、口径可配） | 待前端批次（`e2e/at-03.spec.ts`） |
| AT-04 | 新生培训 + 寒假任务；次数/时长/周数/反馈分别检查 | `task/WinterTest`（寒假 4 周模板、周任务、完成率）+ `newbie/NewbieTest`（BR-06 次数/单次时长/周数分别统计、BR-07 反馈 3 个工作日与逾期） | 待前端批次（`e2e/at-04.spec.ts`） |
| AT-05 | 第 4 名同期徒弟被阻断 | 未实现（FR-16 随计划变更 01 移入 P1） | 未开始（P1） |
| AT-06 | 未满 3 人只能草稿；补齐后确认；历史阵容不变 | `team/TeamTest`（不满员 DRAFT、确认）+ `contest/XcpcSeasonTest.roundSnapshotIsFrozenAfterRosterChange_DOM15`（调队不改写快照） | 待前端批次（`e2e/at-06.spec.ts`） |
| AT-07 | 暑训报名与训练安排；年级/日历分别校验 | `summer/SummerCalendarTest.templateFollowsBr14MondayToSaturdayTrainingSundayRest`（12 训练/2 休息/周六下午活动）、`SummerCalendarTest` 年级分档用例（NEWBIE/HIGH 拒收） | 待前端批次（`e2e/at-07.spec.ts`） |
| AT-08 | 校内通过但无外部回执：显示「待外部确认」 | `contest/ContestTest.internalApprovalIsPendingExternalNotSuccess_AT08`（APPROVE → `PENDING_EXTERNAL`，`CONFIRMED` 仅由外部确认产生） | 待前端批次（`e2e/at-08.spec.ts`） |
| AT-09 | 名额分配不超额；排序依据与调整可追溯 | P1 未启动（Q-08 排序公式待确认） | 未开始 |
| AT-10 | 低出勤提醒不除名；普通/集训队退出分别处理 | `application/ExitFlowTest`、`member/RegistrationTest`（提醒只提示、15 个工作日告知期） | 待前端批次（`e2e/at-10.spec.ts`） |
| AT-11 | 普通会员/队长/离任部长越权读取与下载被拒 | `security/PermissionRegressionTest`（角色基线 + `memberCannotReachGlobalAdminEndpoints_AT11` + `captainAndCouncilCannotReadAdminResources_AT11` + `unauthenticatedRequestsAreRejected_AT11`）、`security/AuthorizationTest`、`file/FileAccessTest`、`export/ExportTest.onlyRequesterOrGlobalDownloaderMayFetch` | 待前端批次（`e2e/at-11.spec.ts`） |
| AT-12 | 考勤修订/成绩导入/导出/恢复备份；日志回执完整 | `attendance/AttendanceTest`（修订留因）、`contest/ResultTest.importIsValidatedFirstThenIdempotent`（先校验后写）、`export/ExportTest`（申请/审批/下载审计）、`audit/AuditAndRuleTest`（只追加） | 待前端批次（`e2e/at-12.spec.ts`） |
| AT-13 | 三级目录+前置无环+导入重复/错误；每题一主算法 | `category/CategoryTest`、`problem/ProblemTest`、`importing/ImportTest` | 待前端批次（`e2e/at-13.spec.ts`） |
| AT-14 | 多维检索与算法覆盖统计，可下钻到有效完成 | P1 未启动 | 未开始 |

## 结论

- 服务端可验证的 AT：01/02/03/04（寒假部分）/06/07/08/10/11/12/13 均有测试证据；05/09/14 属 P1 或 WP-17，未启动。
- 浏览器端：0 条执行（`apps/web` 只有健康检查页），因此 AT 状态仍保留 `in_progress`/`deferred`，不得因本表存在而宣称 AT 通过。
- 前端页面批次启动时：按本表逐条建 `e2e/at-xx.spec.ts`，跑通后才把 TRACEABILITY 的 AT 行改为 `verified`。