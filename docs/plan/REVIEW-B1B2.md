# REVIEW-B1B2：H2.1 / H2.2 批次门禁评审包

- **评审对象**：master `095b12e`（2026-11-30）
- **评审范围**：B1（WP-P0-06/07/08/09/10/24）与 B2（WP-P0-11/12/13/14）
- **门禁规则**：`docs/00-开发边界约束.md` 第 7 节——每批交付须经人工评审确认，评审通过前不得把 WP/FR 状态改为 `verified`，也不得以「已实现」宣称验收完成。
- **当前判定**：**待 owner 签字**。本文只汇总证据与偏差，不代签；签署后把 B1/B2 的 WP 改 `verified`、对应 FR 行状态改 `verified`，并把本文标题改为「H2.1/H2.2 通过（日期，owner 确认）」。

## 1. 批次交付物

| 批次 | WP | 迁移 | 代码 | 测试 |
|---|---|---|---|---|
| B1 会员与组织 | WP-P0-06 组织任期、07 会员档案、08 入会申请 7 态、09 学期注册与考核、10 退出告知期、24 审批待办与站内信 | `V3__b1_member.sql` | `org/`、`member/`、`application/`、`registration/`、`approval/`、`notification/` | `OrgAssignmentTest` 2 例、`ApplicationFlowTest` 2 例、`RegistrationTest` 2 例、`ExitFlowTest` 5 例 |
| B2 题库基座 | WP-P0-11 算法目录、12 题目与标签、13 导入框架、14 训练计划 | `V4__b2_problem_plan.sql` | `category/`、`problem/`、`importing/`、`trainingplan/` | `CategoryTest` 8 例、`ProblemTest` 7 例、`ImportTest` 6 例、`TrainingPlanTest` 7 例 |

合计 39 个用例（含后续批次的扩展用例，例如 `ProblemReviewTest` 属 P1-1）。

## 2. 门禁条目与证据

### B1（H2.1）

| 验收点 | 证据 |
|---|---|
| 任职到期即失权 | `OrgAssignmentTest.assigningPositionGrantsRoleAndEndingItRevokesAccess`（结束任职后旧令牌 401，角色回收并递增 token_version） |
| 入会申请 7 态与版本 | `ApplicationFlowTest.joinApplicationRunsThroughFullLifecycle`（草稿→提交→退回→v2 重提→通过→生效） |
| 申请人不得自批 | `ApplicationFlowTest.applicantCannotApproveOwnApplication`（403 `SELF_APPROVAL_DENIED`） |
| 审批通过 ≠ 生效 | 上述用例断言 APPROVED 时 `membership` 为空，`effect` 后才建 PROBATION |
| 学期注册三态与不除名 | `RegistrationTest.semesterRegistrationAndAssessment`（幂等注册、三态校验、同步 membership.assessment） |
| 退出告知期 | `ExitFlowTest.teamMemberMustGiveFifteenWorkdaysNotice`（集训队提前 15 工作日，规则键 `exit.notice_workdays` BLOCK）、`ordinaryMemberExitIsNotBlockedByNoticePeriod` |
| 一人一档留史 | `ExitFlowTest.exitTakesEffectOnlyAfterNoticePeriod` + `IdentityHistory` 只追加 |
| 审批待办与站内信 | `ApplicationFlowTest` 中 `/approvals/todo` 断言 + `NotificationService` 用例 |

已知偏差（B1）：`channel`（COMPETITION/GENERAL）已持久化但分流规则待确认（Q-B1-01）。

### B2（H2.2）

| 验收点 | 证据 |
|---|---|
| 三级目录、同级唯一 | `CategoryTest.categoryTreeAllowsThreeLevelsAndRejectsFourth_DOM18`、`sameSiblingNameRejectedButDifferentParentsAllowed_DOM18` |
| 前置无环 | `CategoryTest.relationGraphRejectsSelfAndCycle_DOM20`（自环 400、成环 409 `CATEGORY_RELATION_CYCLE`） |
| 停用/合并保留历史 | `CategoryTest.deactivateKeepsRowAndBlocksNewChildren_DOM21`、`mergeMovesProblemsAndKeepsAlias_DOM21`、`mergeRejectsNonSiblingTarget_DOM21` |
| 每题恰一主算法 | `ProblemTest.createRequiresExactlyOnePrimaryAlgorithm_DOM19`、`updateMovesPrimaryAlgorithmAndKeepsSinglePrimary_DOM19` |
| 同来源+题号查重 | `ProblemTest.duplicateSourceAndTitleRejected_DOM23`（409 `PROBLEM_DUPLICATE`） |
| 导入两阶段与错误行 | `ImportTest.previewReportsRowErrorsWithoutWritingBodies_DOM24`、`applyRejectedWhenPreviewHasErrors_DOM24`、`guardsFileKindAndHeader_DOM24` |
| 导入幂等 | `ImportTest.applyIsIdempotentForSameFile_DATA11` |
| 训练计划状态机与快照 | `TrainingPlanTest.submitApprovePublishLifecycle_DOM10`、`reviseAfterPublishCreatesNewVersionAndKeepsHistory_DOM10` |
| 计划提交截止从规则读 | `TrainingPlanTest.semesterSubmitDeadlineComesFromRuleConfig_BR05` |
| 禁自批 | `TrainingPlanTest.selfApprovalDenied_AT04` |

已知偏差（B2）：计划内容以 `text` 存 JSON；`ATTENDANCE`/`RESULT` 导入 handler 不在本批（已由 B3/B4 补齐，现 4 类齐备）。

## 3. 与后续批次的关系

- B3–B8、P1 四批、P2 六条均已完成，且已复用到 B1/B2 的表与权限码（65 个不变）。
- B1/B2 的门禁只影响「状态标记」，不影响已交付能力；当前 12 条 P0 FR 保持 `implemented`，不冒充 `verified`。
- H2.1/H2.2 通过后，TRACEABILITY §5 的 `verified` 计数从 10 条升到 22 条（P0 23 条中 22 条；余 FR-29 的 AT 端到端仍依赖浏览器 e2e，已由 `AT-MATRIX.md` 覆盖）。

## 4. 签字栏

| 门禁 | 结论 | 签字 | 日期 |
|---|---|---|---|
| H2.1（B1：WP-P0-06..10/24） | 待确认 | — | — |
| H2.2（B2：WP-P0-11..14） | 待确认 | — | — |

> 说明：本文件由实现方整理，结论栏必须在 owner 明确确认后填写；在此之前 PLAN/TRACEABILITY 中的 `review`/`implemented` 状态保持不变。