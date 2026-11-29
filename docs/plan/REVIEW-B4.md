# H2.4 评审记录：B4 竞赛 / 暑训 / 成绩 / 导出

- 评审对象：master `7b47296`（B4 五个工作包：`54901b0` WP-22、`d0b17c5` WP-20、`2023e1d` WP-21、`e26c434` WP-23、`7b47296` WP-25）
- 评审人：Wu Xiaozhan（仓库 owner）
- 评审日期：2026-11-29
- 基线验证：`mvn -f apps/api/pom.xml -B verify` → BUILD SUCCESS，Tests run: 121, Failures: 0, Errors: 0；`node scripts/check-permissions.mjs` → 65 个一致
- 依据：PLAN v1.11 门禁「H2.4 批评审确认 B4」；`docs/00-开发边界约束.md` DOM-14/15/28/34/36、BR-13/14/15/16、DATA-04/12/13、TECH-11

## 结论（门禁条款逐条）

| 条款 | 结论 | 证据 |
| --- | --- | --- |
| AT-06 阵容快照（服务端） | 通过 | `contest/ContestService.register` 按 `version_no` 写 `contest_registration_member`（`person_name/grade/role/snapshot_at`），调队不改写旧版本；`XcpcSeasonTest.roundSnapshotIsFrozenAfterRosterChange_DOM15`：3 人队报名后加第 4 人，旧快照仍 3 人且姓名不变；`GET /registrations/{id}/members` 返回当版快照 |
| AT-07 暑训报名与训练日历分档 | 通过（前端 e2e 待前端批次） | `summer/SummerCalendarService.create` 生成 BR-14 模板（周一至周六 TRAINING、周六 `afternoon_kind=ACTIVITY`、周日 REST，可临时变更并强制留因）；`SummerCalendarTest` 断言 12 TRAINING / 2 REST / 2 个周六活动；年级分档在 `ContestService.checkPersonEligibility`（`gradeBand=NEWBIE` → grade≤1，`HIGH` → grade≥2，越档 409 `REGISTRATION_ELIGIBILITY_FAILED`），`SummerCalendarTest` 用 NEWBIE/HIGH 两档分别验证 |
| AT-08 校内通过 ≠ 报名成功 | 通过 | `ContestService.review(APPROVE)` 置 `PENDING_EXTERNAL`（非 `CONFIRMED`），仅 `externalConfirm` 才 `CONFIRMED`；`ContestTest.internalApprovalIsPendingExternalNotSuccess_AT08` 断言批准后状态与提示文案 |
| AT-12 考勤修订 / 成绩导入 / 导出 | 通过（前端 e2e 待前端批次） | 成绩：`ContestResultService.importRows` 先整批校验后写（无效行 400 且零写入），正式成绩变更必须 `reason` 且写 `contest_result_revision` 前后值（`ResultTest.officialResultRevisionKeepsBeforeAndAfter_DOM14`、`importIsValidatedFirstThenIdempotent`）；导出：`export.request/approve/generate/download/fail` 五类审计含筛选、行数（`ExportTest`）；考勤修订沿用 B3 `attendance_amendment` |
| AT-11 越权读取/下载被拒 | 通过（服务端） | `ExportTest.onlyRequesterOrGlobalDownloaderMayFetch`（他人下载 403）、`scopedExportOnlyContainsOwnRows_TECH11`（SELF 导出仅本人 1 行）；报名/成绩列表非 GLOBAL 时在 SQL 层注入 `person_id`/队伍子查询（TECH-11） |
| DOM-28 校内审核与主办方成功分状态 | 通过 | `contest_registration.status` 枚举 `SUBMITTED/PENDING_EXTERNAL/CONFIRMED/REJECTED/WITHDRAWN`，审核与外部确认两个动作分离，撤回单独动作 |
| DOM-36 报名统计按状态分列 | 通过 | `GET /contests/{id}/registration-stats` 返回全状态计数（缺失补 0）、`total`、`teamCount`，`personCount` 为个人报名 ∪ 队伍当版快照去重；`ContestTest.duplicateWithdrawAndStatusStats_DOM36` |
| DOM-34 获奖去重 + 人次 | 通过 | `ContestResultService.awards` 按 `award|award_level` 聚合，团队奖计 1 项并单列 `teamAwards`，`personTimes` 按当版成员数累计；`ResultTest.awardsDedupeTeamAwardAndCountPersonTimes_DOM34` |
| DOM-14 成绩修订留痕 | 通过 | `contest_result_revision` 存 `before_json/after_json/reason/changed_by`，`revision` 自增；无因修订正式成绩 400 `RESULT_REVISION_REASON_REQUIRED` |
| BR-13 / DOM-12 XCPC 三人 | 通过 | `ContestService.checkTeamEligibility` 对 `XCPC_NETWORK` 取 `rule_config.team.xcpc.size`（BLOCK 默认 3，非 BLOCK 不阻断）；`XcpcSeasonTest.xcpcTeamRegistrationRequiresThreeMembers_BR13` |
| DATA-04 赛事类型字典 | 通过 | `SeedRunner.seedContestTypes()` 幂等写入 7 类（SCHOOL/XCPC_NETWORK/LANQIAO/MATI/TIANTI/BAIDU/WUHAN_OTHER），`GET /contest-types` 可读、可停用 |
| DATA-12 / DATA-13 导出授权 | 通过 | 三权分离 `export:request` / `export:approve`（禁自批，`ExportTest.requesterCannotApproveOwnExport_I07`）/ `export:download`；`scope_json` 服务端冻结，客户端 filters 含 `scope/global/personId` 直接 400；导出与分页同 SQL 范围子句 |
| TECH-11 范围过滤进 SQL | 通过 | `ExportService` 四个数据集均 SQL 追加范围条件，非内存过滤；`ExportTest.scopedExportOnlyContainsOwnRows_TECH11` |
| TECH-09 权限一致 | 通过 | 未新增权限码（仍 65），路由全部 `@PreAuthorize`；`RoutePermissionTest` 扫描通过 |

## 待确认项（不阻断 H2.4 收口）

- **Q-B3-01** 寒假任务公示范围（沿用队内通知）。
- **Q-B4-02** 暑训名单是否对外公示：当前仅名单/队内可见。
- **Q-B4-03** 校赛同分排名与成绩小数位：人工录入 `rank_no`，同分并列，不自动折算。
- **Q-B4-04** 导出载体：本地 `export-dir` + 数据库状态。
- **Q-B4-05** XCPC 报名资格是否要求在册满一学期：当前仅会员在册 + 三人规则。
- **Q-B4-06 / 07** 暑训模板休息日是否按学期配置；混合年级队伍档位（当前只支持 NEWBIE/HIGH 单档）。
- **Q-B4-09** 校赛总结/公告未建表。
- **Q-B4-10 / 14** 成绩导入目前接受 JSON 行；导出仅 CSV（本地无 POI，`format=XLSX` 返回 400 `EXPORT_FORMAT_UNSUPPORTED`）。
- **Q-B4-11 / 12** 赛季中调整人数规则不重算旧快照；Q-08 出线/交叉排序未确认，不做自动计算。
- **Q-B4-13** 导出为「审批后首次下载惰性生成」，状态机保留异步语义，可替换为后台 worker。

## 判定

B4 门禁条款（AT-06 服务端 / AT-07 / AT-08 / AT-12 / AT-11）与 FR-21/23/24/26/30、DOM-14/15/28/34/36、DATA-04/12/13、TECH-11 均有代码与测试证据，B4 五个 WP 由 `review` 转 `verified`（H2.4 于 2026-11-29 由 owner 人工确认）。前端页面（`apps/web`）仍未启动，AT 的浏览器端 e2e 与页面级验收留待前端批次（PLAN P0 收尾阶段）。