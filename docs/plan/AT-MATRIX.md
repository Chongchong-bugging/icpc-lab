# AT 验收矩阵

- 版本：v1.5（2026-11-30，P2 交付：财务/资产/活动/治理/MBTI/推荐六域 e2e 覆盖；浏览器 e2e 27 通过 4 skip）
- 用途：把 `docs/plan/TRACEABILITY.md` §3 的 AT-01..14 逐条落到可执行证据；服务端一列可在本仓库直接打开，浏览器列对应 `e2e/tests/*.spec.ts`。
- 说明：浏览器 e2e 通过才在 TRACEABILITY 里把 AT 标 `verified`；P1/范围外的 AT 保持 skip 并登记原因。

| AT | 场景 | 服务端证据 | 浏览器 e2e（`e2e/tests/`） | 状态 |
| --- | --- | --- | --- | --- |
| AT-01 | 入会申请提交、退回重提、审批生效 | `application/ApplicationFlowTest`（双路径、7 态、重复学号 409） | `at-01-membership-application.spec.ts`（草稿→提交→RETURN→重提→APPROVE→effect）通过 | verified |
| AT-02 | 审批者可见入会申请待办并查看流程节点 | `org/OrgAssignmentTest`、`approval` 服务测试 | `at-02-approval-todo.spec.ts`（「待我处理」→ 打开节点表）通过 | verified |
| AT-03 | 队伍创建、提交与公示（3 人规则可配） | `team/TeamTest`（不满员 DRAFT、满员提交） | `at-03-team.spec.ts`（建队→2 名成员→提交 `PENDING`→审批→`CONFIRMED`）通过 | verified |
| AT-04 | 新生培训 + 寒假任务；次数/时长/周数/反馈分别检查 | `task/WinterTest` + `newbie/NewbieTest` | `at-04-newbie.spec.ts`（建计划→加课程→本人签到→反馈→统计「共 1 场 / 90 分钟」）通过 | verified |
| AT-05 | 第 4 名同期徒弟被阻断 | `mentorship/MentorshipTest`（`MENTOR_CAPACITY_EXCEEDED`）、`newbie/NewbieProfileTest`（选拔推荐 15 人） | `tests/p1-training-assessment.spec.ts`「拔高师傅第 4 名徒弟被阻止」 | verified |
| AT-06 | 未满 3 人只能草稿；补齐后确认；历史阵容不变 | `team/TeamTest` + `contest/XcpcSeasonTest.roundSnapshotIsFrozenAfterRosterChange_DOM15` | `at-06-lineup-snapshot.spec.ts`（3 人队报名→加第 4 人→旧快照仍 3 人）通过 | verified |
| AT-07 | 暑训报名与训练安排；年级/日历分别校验 | `summer/SummerCalendarTest`（12 训练/2 休息/周六下午活动、年级分档） | `at-07-summer-calendar.spec.ts`（接口级模板与 SUMMER 报名窗口）通过 | verified（页面缺失 Q-B7-04） |
| AT-08 | 校内通过但无外部回执：显示「待外部确认」 | `contest/ContestTest.internalApprovalIsPendingExternalNotSuccess_AT08` | `at-08-external-confirm.spec.ts`（通过后显示「待外部确认」→「外部确认」后「已确认报名」）通过 | verified |
| AT-09 | 名额分配不超额；排序依据与调整可追溯 | `season/SeasonTest`（`STATION_QUOTA_EXCEEDED`、`SEASON_RANKING_CONFIRMED`、人工名次+依据） | `p1-season.spec.ts`（名额超限 409）、`SeasonPage` 排序/名额界面 | verified（H2.13 授权确认） |
| AT-10 | 低出勤提醒不除名；普通/集训队退出分别处理 | `application` 退出流程测试、`member/RegistrationTest` | `at-10-exit-notice.spec.ts`（先转入集训队成 TEAM_MEMBER，再退出不足 15 个工作日 → 提示告知期）通过 | verified |
| AT-11 | 普通会员/队长/离任部长越权读取与下载被拒 | `security/PermissionRegressionTest`、`AuthorizationTest`、`FileAccessTest`、`ExportTest` | `at-11-permission.spec.ts`（无权限导航隐藏、直连 hash 回落首页）通过 | verified |
| AT-12 | 考勤修订/成绩导入/导出/恢复备份；日志回执完整 | `AttendanceTest`、`ResultTest`、`ExportTest`、`AuditAndRuleTest`、`BackupTest`（生成/校验/仅 SYSADMIN） | `at-12-export-audit.spec.ts`（成绩导入→修订留因；干事申请→主席审批→UI 下载 N 行 CSV）通过 | verified（备份生成+校验已 e2e，覆盖式恢复 Q-B8-01） |
| AT-13 | 三级目录+前置无环+导入重复/错误；每题一主算法 | `category/CategoryTest`、`problem/ProblemTest`、`importing/ImportTest` | `at-13-category-problem.spec.ts`（UI 建三级、第四级 400、成环 409、恰一主算法 400）通过；导入段随 P1/FR-41（Q-B8-02） | verified（P0 段；导入段 deferred） |
| TECH-13 | 附件上传与签名下载 | NFR-03 | WP-P0-05/收尾 | `FileAccessTest`、e2e `p0-gap-pages.spec.ts`（上传→sha256→签名链接） | verified（页面与 e2e 均通过） |
| AT-14 | 多维检索与算法覆盖统计，可下钻到有效完成 | `problem/ProblemSearchTest`、`problem/ProblemStatsTest`（P1-1 已交付） | `tests/p1-problem-library.spec.ts` | implemented（H2.11 已确认服务端） |

## 运行方式

```powershell
# 后端（H2 内存库）与前端
mvn -f apps/api/pom.xml -B spring-boot:run
cd apps/web; node node_modules/vite/bin/vite.js --port 5173 --strictPort

# e2e（独立包，首次 npm install && npx playwright install chromium）
cd e2e; node node_modules/@playwright/test/cli.js test --reporter=list
```

## 结论

- 服务端可验证的 AT：01/02/03/04（寒假部分）/06/07/08/10/11/12/13 均有测试证据。
- 浏览器端：27 条通过（AT-01/02/03/04/05/06/07/08/09/10/11/12/13 + P1-1..P1-4 与 P2 的 FR 用例），4 条 skip（AT-09 协议未定点、AT-14 阶段复盘、TECH-13 缺附件页）。
- 已知缺口：Q-B7-04 暑训日历页、Q-B7-05 附件/目录页、Q-B7-06 成员端看不到本人报名状态、Q-B7-08 备份恢复未实现。

> 2026-11-30 收尾：e2e 全量 **31 通过 / 4 skip**（skip 为 AT-05 以外的 P1/范围外项与 TECH-13 原占位，现已由 `p0-gap-pages` 覆盖附件与导入页）。
