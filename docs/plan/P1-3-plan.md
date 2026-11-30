# P1-3 计划：报名与备战（FR-25 / FR-27 / FR-28）

- 版本：1.0（2026-11-30）
- 前置：P1-2 已由 owner 授权确认（H2.12）；沿用「不新增权限码」约束。
- 范围：FR-25 报名补正与版本留史；FR-27 内部排序、赛站名额与分配上限；FR-28 备战、每周模拟赛提示、赛站资料与总结。

## 1. 口径与红线

| 编号 | 决策 | 依据 |
|---|---|---|
| Q-P1-3-01 | 排序公式未确认（Q-08），只支持**人工登记**名次、入选与依据；确认后冻结 | FR-27「自动计算须有已确认公式；否则人工登记排序及依据」 |
| Q-P1-3-02 | 名额分配由负责人手工选队，不按排序自动选（公式未定前不自动选拔） | 红线 3：未确认公式只能人工 |
| Q-P1-3-03 | 每周 3 次模拟赛为**提示项**（warnings），不阻断、不处罚 | BR-17、红线 3 |
| Q-P1-3-04 | 补正次数不限，但每次必须填原因并保留版本快照 | FR-25「逾期或重复报名给出明确原因」 |
| DOM-28 | 校内审核通过只到 `PENDING_EXTERNAL`，外部确认后才 `CONFIRMED` | 需求 DOM-28、AT-08 |
| 权限 | 读 `contest:read`、写 `contest:write`，不新增权限码（仍 65） | TECH-09 |

## 2. 数据模型（`V13__p1_season.sql`，8 表）

| 表 | 关键列 | 说明 |
|---|---|---|
| `contest_registration_revision` | registration_id, version_no, form_json, note, reason, created_by, created_at | 补正留史（只追加） |
| `season_ranking` | term_id, name, method(MANUAL/AUTO), rule_note, status(DRAFT/CONFIRMED/ARCHIVED), confirmed_by/at | 内部排序版本 |
| `season_ranking_entry` | ranking_id, team_id, rank_no, points, selected, note | 人工名次与入选 |
| `station_quota` | term_id, station, quota, note | 赛站名额 |
| `season_preparation` | term_id, team_id, station, status(PREPARING/READY/FINISHED), note | 备战分配 |
| `team_mock` | term_id, team_id, name, held_at, completed, formation_note, score_summary, review_note | 模拟赛 + 复盘 |
| `station_material` | term_id, station, title, url, note | 赛站资料 |
| `season_summary` | term_id, station, content（唯一） | 赛后总结 |

## 3. 接口

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| POST | `/api/v1/registrations/{id}/supplement` | registration:create | 补正重提（reason 必填，version+1，回 SUBMITTED） |
| GET | `/api/v1/registrations/{id}/revisions` | registration:create | 历史版本（本人/本队或审核人） |
| GET/POST | `/api/v1/season-rankings` | contest:read / contest:write | 列表 / 新建排序 |
| GET | `/api/v1/season-rankings/{id}` | contest:read | 详情含 entries |
| POST | `/api/v1/season-rankings/{id}/entries` | contest:write | 登记名次（确认后 409） |
| POST | `/api/v1/season-rankings/{id}/confirm` | contest:write | 确认冻结 |
| GET/POST | `/api/v1/station-quotas` | contest:read / contest:write | 名额查询 / 设置 |
| POST | `/api/v1/station-quotas/allocate` | contest:write | 分配队伍（超额 409） |
| GET | `/api/v1/season-preparations` | contest:read | 备战列表 + 近 7 天模拟赛提示 |
| PUT | `/api/v1/season-preparations/{id}` | contest:write | 更新状态 |
| GET/POST | `/api/v1/team-mocks` | contest:read / contest:write | 模拟赛记录 |
| GET/POST | `/api/v1/station-materials` | contest:read / contest:write | 赛站资料 |
| POST | `/api/v1/season-summaries` | contest:write | 赛后总结（upsert） |

## 4. 错误码

`REGISTRATION_REASON_REQUIRED`(400)、`SEASON_RANKING_INVALID`(400)、`SEASON_RANKING_EXISTS`(409)、`SEASON_RANKING_CONFIRMED`(409)、`SEASON_RANKING_ENTRY_EXISTS`(409)、`STATION_QUOTA_INVALID`(400)、`STATION_QUOTA_EXCEEDED`(409)、`SEASON_PREPARATION_INVALID`(400)、`TEAM_MOCK_INVALID`(400)、`STATION_MATERIAL_INVALID`(400)、`SEASON_SUMMARY_INVALID`(400)、`TERM_REQUIRED`(400)。

## 5. WP 拆分与验收

| WP | 内容 | 验收 |
|---|---|---|
| WP-P1-12 | 补正与版本留史 | FR-25：`SeasonTest`、e2e `p1-season` 第 1 例 |
| WP-P1-13 | 排序/名额/备战/资料/总结后端 | FR-27/28：`SeasonTest` 5 例、AT-09 |
| WP-P1-14 | 前端「赛季备战」页 + 报名补正入口 | `SeasonPage`、`ContestsPage`；tsc + vite build |

## 6. 交付记录（2026-11-30）

- 后端：`V13__p1_season.sql`、`contest/ContestService`（supplement/revisions）、`season/SeasonService` + `SeasonController`（12 路由）、`SeasonTest` 5 例；全量 **176 测试全绿**。
- 前端：`SeasonPage.tsx`（排序/名额/备战/资料/总结）、`ContestsPage` 补正入口；`tsc --noEmit` + `vite build` 通过（60 modules / 379.22 kB，gzip 104.86 kB）。
- e2e：`e2e/tests/p1-season.spec.ts` 2 例；全量 **20 passed / 4 skipped**（32.6s）。
- 权限码仍 65（未新增）；Q-P1-3-01..04 待 owner 确认（不影响演示）。