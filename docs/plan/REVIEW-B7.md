# H2.9 评审记录：B7 前端批次（页面 + Playwright e2e）

- 评审对象：master `2eda683`（B7：WP-P0-27 `ad6dbbd`、WP-P0-28 `cea086a`、WP-P0-29 `1535e2e`、WP-P0-30 `0a2b01d`、WP-P0-31 `2eda683`）
- 评审人：Wu Xiaozhan（仓库 owner）
- 评审日期：2026-11-30
- 依据：PLAN v1.21 门禁「H2.9 批评审确认 B7 前端批次」；`docs/00-开发边界约束.md` NFR-02/03（权限服务端校验、越权拒绝）、DOM-28/34/36、DATA-12/13、TECH-11；`docs/plan/AT-MATRIX.md` v1.1
- 基线验证：
  - `mvn -f apps/api/pom.xml -B verify` → BUILD SUCCESS，Tests run: 132, Failures: 0, Errors: 0
  - `node scripts/check-permissions.mjs` → 65 个一致（前端未新增权限码）
  - `cd apps/web; node node_modules/typescript/bin/tsc --noEmit` → 通过；`node node_modules/vite/bin/vite.js build` → 51 modules，295.70 kB（gzip 86.93 kB）
  - `cd e2e; node node_modules/@playwright/test/cli.js test` → **10 passed / 4 skipped**（34.7s）

## 结论（门禁条款逐条）

| 条款 / WP | 结论 | 证据 |
| --- | --- | --- |
| WP-P0-27 前端基座 | 通过 | `apps/web/src/api.ts`（Bearer + 401 静默 `POST /auth/refresh` 重放一次、`ApiError{status,code}`）、`auth.tsx`（启动先试 sessionStorage token 再试 refresh cookie）、`components/Shell.tsx`（`NAV_ITEMS` 按 `me.permissions` 过滤，`RouteKey` 越权回落 `#/home`）；e2e `at-11-permission.spec.ts` |
| WP-P0-28 个人域页面 | 通过 | `ProfilePage`（`/members/me`）、`RegistrationsPage`（`/org/semesters` + `/semester-registrations`，`/decline` 无 body）、`ApplicationsPage`（草稿/提交/撤回/审批/生效）、`ApprovalsPage`（`/approvals/todo` + 节点表）、`NotificationsPage`（未读计数/已读/全部已读）；e2e `at-01`、`at-02`、`at-10` 通过 |
| WP-P0-29 训练域页面 | 通过 | `TeamsPage`（建队/成员/提交/审批/公示，3 人规则）、`TasksPage`（个人/队伍/新生/寒假、完成率口径与寒假模板）、`AttendancePage`（场次、本人签到幂等、代录、汇总、修订留因）；e2e `at-03`、`at-04` 通过 |
| WP-P0-30 竞赛/新生/导出页面 | 通过 | `ContestsPage`（创建、个人/团队报名、校内审核、外部确认、状态分列统计、成绩录入/发布/修订、奖项去重与人次）、`NewbiePage`（计划/课程/签到/反馈/统计）、`ExportsPage`（目录/申请/审批/下载）；e2e `at-06`、`at-07`、`at-08`、`at-12` 通过 |
| WP-P0-31 Playwright e2e | 通过 | `e2e/`（独立包，`@playwright/test 1.56.1` + chromium）、`playwright.config.ts`（串行、失败截图、首重试 trace）、`tests/support/api.ts`（账号/入会审批 bootstrap、UI 登录与导航）；AT-01/02/03/04/06/07/08/10/11/12 通过，AT-05/09/14 属 P1、AT-13 缺目录页（Q-B7-05）显式 skip |
| AT-08 校内通过 ≠ 报名成功（DOM-28） | 通过 | e2e `at-08-external-confirm.spec.ts`：主席点「通过」后显示「已通过校内审核，等待外部确认。」且状态格为「待外部确认」，再点「外部确认」才显示「已确认报名」；服务端 `ContestTest.internalApprovalIsPendingExternalNotSuccess_AT08` |
| DOM-36 报名统计分列 | 通过 | `ContestsPage` 渲染 `GET /contests/{id}/registration-stats`（全状态含 0、total、teamCount、personCount）；服务端 `ContestTest.duplicateWithdrawAndStatusStats_DOM36` |
| DOM-34 获奖去重 + 人次 | 通过 | `ContestsPage` 奖项面板展示 `AwardSummary{lines,totalAwards,teamAwards,personTimes}`；服务端 `ResultTest.awardsDedupeTeamAwardAndCountPersonTimes_DOM34` |
| DATA-12 / DATA-13 导出授权 | 通过 | `ExportsPage` 申请（仅 CSV）、审批（驳回原因必填）、下载（`window.open(downloadUrl)`，服务端惰性生成签名 URL）；e2e `at-12` 走完干事申请→主席审批→下载 N 行；服务端 `ExportTest` 6 例 |
| TECH-11 范围过滤进 SQL | 通过 | 导出与列表同源 SQL 范围子句；`ExportTest.scopedExportOnlyContainsOwnRows_TECH11`；前端不注入 scope（filters 含 `scope/global/personId` 直接 400） |
| NFR-02/03 权限服务端校验 | 通过 | 全部路由 `@PreAuthorize`（`RoutePermissionTest` 扫描）；导航隐藏只是体验层，直连 hash 由 `App.tsx` 拦截；e2e `at-11` 验证越权页面不可见 + 直连回落首页 |
| 越权下载被拒 | 通过 | `ExportTest.onlyRequesterOrGlobalDownloaderMayFetch`（非申请人且无 `export:download` → 403）；`at-12` 仅覆盖本人申请路径 |
| TECH-09 权限码一致 | 通过 | 前端仅消费 `packages/shared` 的 `PERMISSION_CODES`/`PERMISSION_LABELS`，未新增权限码（仍 65）；`check-permissions.mjs` 一致 |

## 验收矩阵落点（AT-MATRIX v1.1）

- `verified`：AT-01/02/03/04/06/07/08/10/11/12（页面 + e2e）
- `in_progress`：AT-13（服务端已交付；缺目录/附件页，e2e skip）
- `deferred`：AT-05/09（P1）、AT-14（P1）

## 待确认项（不阻断 H2.9 收口，登记于 TRACEABILITY §13）

1. **Q-B7-04** 暑训日历（V7）只有接口没有页面，AT-07 以接口级 e2e 覆盖；页面留待后续批次。
2. **Q-B7-05** 附件上传/签名下载与题目目录页未建，AT-13 的 e2e 标记 skip。
3. **Q-B7-06** 成员端看不到本人报名状态与「待外部确认」（`/contests/{id}/registrations` 需 `registration:review`）；AT-08 改由主席视角验证，需补 `GET /registrations/mine?contestId=`。
4. **Q-B7-07** 退出告知期只对 `TEAM_MEMBER` 生效（JOIN 生效后是 `LAB_MEMBER`），e2e 先走「转入集训队」；普通会员退出不阻断属预期。
5. **Q-B7-08** AT-12 的「恢复备份」未实现（无备份/恢复端点），当前仅覆盖考勤修订、成绩导入与导出审计。
6. **Q-B7-01** Playwright 与 chromium 需联网安装，CI 尚未加 install 步骤。

## 判定

**H2.9 通过（2026-11-30，owner 人工确认）**：WP-P0-30、WP-P0-31 由 `review` 转 `verified`，B7 批次关闭；P0 的 23 条 FR 服务端全部交付，验收矩阵中 10 条 AT 已 `verified`。

B1/B2 的服务端实现与测试仍然齐备，但其批次门禁 **H2.1 / H2.2 尚未人工确认**，因此 FR-01..07/09/29/37/38/40 与 WP-P0-06..14/24 保持 `implemented`/`review`，不得在文档中提前标记 `verified`。