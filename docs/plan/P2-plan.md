# P2 计划（扩展域：财务 / 资产 / 活动 / 治理 / MBTI / 推荐）

- 版本：v1.0（2026-11-30）
- 授权依据：用户（m03028）「直接完成所有任务内容，不需要询问我下一步」——P2 批次按 owner 授权自主推进。
- 需求来源：`ICPC实验室管理系统需求规格说明书.docx`（`.cache/req.txt`）FR-31..36；约束见 `docs/00-开发边界约束.md`。

## 1. 范围与红线

| FR | 内容 | 关键验收 |
|---|---|---|
| FR-31 | 财务账簿、凭证、报销、共同审批、财务公示与换届交接 | 超过 500 元的支出需会长与指导老师共同审批 |
| FR-32 | 资产台账、保管人、维护、盘点和资产交接 | 盘点结果可追溯，盘亏不得被静默改写 |
| FR-33 | 对外活动策划、理事会审核、校方批准记录、执行与总结 | 校方批准资料未登记时不得标为可开展 |
| FR-34 | 会议、换届候选、公示、选举或表决结果与备案 | 一人一票、结果可备案 |
| FR-35 | MBTI 记录及展示 | 自愿填写、可更新、限制可见范围；不作为资格或能力判断依据 |
| FR-36 | 按知识点薄弱项、目标和完成情况推荐训练题 | 解释推荐依据，允许人工调整 |

红线：历史不可改写（审批/投票/盘点只追加或留痕）；阈值与规则只提示不自动处罚；权限服务端校验（申请人不得自批）；不新增权限码（沿用 65 个）；不实现范围外模块。

## 2. 数据模型（`V15__p2_governance.sql`，14 表）

- 财务：`finance_entry`（term_id/occurred_on/category/amount/description/voucher_file_id/status DRAFT·PENDING·APPROVED·REJECTED）、`finance_approval`（`uq_fin_approval(entry_id,required_role)`，required_role PRESIDENT/ADVISOR，decision 可空）、`finance_disclosure`（`uq_fin_disclosure(term_id,title)`）。
- 资产：`asset`（`uq_asset_code(code)`；金额列名为 **`asset_value`**，因 `value` 是 H2/PG 保留字）、`asset_maintenance`（REPAIR/INSPECT/TRANSFER）、`asset_inventory`（`uq_asset_inventory(term_id,name)`）、`asset_inventory_line`（`uq_asset_inventory_line(inventory_id,asset_id)`，state PRESENT/MISSING/DAMAGED）。
- 活动：`external_activity`（DRAFT→SUBMITTED→APPROVED/REJECTED→FINISHED；`school_approval_ref`/`school_approved_at`/`council_approved_at`）。
- 治理：`meeting`、`election`（DRAFT/PUBLISHED/CLOSED）、`election_candidate`（`uq_election_candidate(election_id,person_id)`）、`election_ballot`（`uq_election_ballot(election_id,voter_person_id)` 一人一票）、`election_result`（`uq_election_result(election_id,candidate_id)`，votes/ranked）。
- MBTI：`person_mbti`（`uq_person_mbti(person_id)`，type 4 字符，visible_scope SELF/ADVISOR/PUBLIC）。
- 推荐：`recommendation_adjustment`（action HIDE/PIN，reason 非空）。

## 3. 接口

| 域 | 接口（前缀 `/api/v1`） | 权限 |
|---|---|---|
| 财务 | `GET /finance/entries?termId&status`、`GET /finance/entries/{id}`、`GET /finance/entries/{id}/approvals`、`GET /finance/disclosures?termId`、`GET /finance/summary?termId` | `report:read` |
| 财务 | `POST /finance/entries`、`POST /finance/entries/{id}/submit` | `profile:read:self`（本人报销） |
| 财务 | `POST /finance/entries/{id}/decision`、`POST /finance/disclosures` | `report:read` + 角色匹配 / `member:write` |
| 资产 | `GET /assets`、`GET /assets/{id}`、`GET /assets/{id}/maintenance`、`GET /assets/inventories` | `report:read` |
| 资产 | `POST /assets`、`POST /assets/{id}/transfer`、`POST /assets/{id}/maintenance`、`POST /assets/inventories`、`POST /assets/inventories/{id}/lines`、`POST /assets/inventories/{id}/close` | `member:write` |
| 活动 | `GET /activities`、`GET /activities/{id}` | `report:read` |
| 活动 | `POST /activities`、`/submit`、`/approve`、`/reject`、`/finish` | `member:write` |
| 治理 | `GET /governance/meetings`、`GET /governance/elections`、`GET /governance/elections/{id}/candidates`、`GET /governance/elections/{id}/results` | `report:read` |
| 治理 | `POST /governance/meetings`、`POST /governance/elections`、`/publish`、`/candidates`、`/close` | `member:write` |
| 治理 | `POST /governance/elections/{id}/ballots` | `member:read` |
| MBTI | `GET /mbti/me`、`PUT /mbti/me` | `profile:read:self` |
| MBTI | `GET /mbti/persons/{personId}` | `member:read`（且非 SELF 可见范围） |
| 推荐 | `GET /recommendations/me`、`GET /recommendations/me/adjustments` | `profile:read:self` |
| 推荐 | `GET /recommendations/persons/{personId}`、`GET /recommendations/persons/{personId}/adjustments` | `report:read` / `problem:write` |
| 推荐 | `POST /recommendations/adjustments` | `problem:write` |

## 4. 错误码

`FINANCE_*`：`VOUCHER_NOT_FOUND`、`SELF_APPROVAL_DENIED`、`FINANCE_APPROVAL_ROLE_INVALID`、`FINANCE_DISCLOSURE_EXISTS`。
`ASSET_*`：`ASSET_INVALID`、`ASSET_CODE_EXISTS`、`ASSET_HOLDER_INVALID`、`ASSET_MAINTENANCE_INVALID`、`ASSET_INVENTORY_INVALID`、`ASSET_INVENTORY_EXISTS`、`ASSET_INVENTORY_CLOSED`、`ASSET_INVENTORY_LINE_INVALID`。
`ACTIVITY_*`：`ACTIVITY_INVALID`、`ACTIVITY_SCHOOL_APPROVAL_REQUIRED`、`ACTIVITY_STATE_INVALID`。
`ELECTION_*`：`ELECTION_STATE_INVALID`、`ELECTION_CANDIDATE_INVALID`、`ELECTION_CANDIDATE_EXISTS`、`ELECTION_VOTE_CLOSED`、`ELECTION_VOTE_INVALID`、`ELECTION_BALLOT_EXISTS`。
`MBTI_*`：`MBTI_TYPE_INVALID`、`MBTI_SCOPE_INVALID`、`MBTI_NOT_VISIBLE`、`MBTI_FORBIDDEN`。
`RECOMMENDATION_*`：`RECOMMENDATION_ACTION_INVALID`、`RECOMMENDATION_REASON_REQUIRED`。

## 5. 落地口径与待确认

- Q-P2-01 凭证：`voucher_file_id` 引用 `file_object`，上传复用 `file:upload`，不内嵌二进制。
- Q-P2-02 盘点修正：盘点关闭后不允许改判；需修正时新开盘点（保留历史结果）。
- Q-P2-03 校方批准：批准编号/时间人工登记，不与校方系统对接（范围外）。
- Q-P2-04 MBTI 用途：仅记录与授权展示，不进入选拔/考核/推荐计算，符合「不作资格或能力依据」红线。
- 合并审批：`>500` 生成 PRESIDENT + ADVISOR 两条待批；任一 REJECT 即 REJECTED，全部 APPROVE 才 APPROVED。
- 推荐解释：`reason` 形如「薄弱知识点「图论」完成率 0%（0/12）」；只取完成率 <60% 的 ≤3 个顶层分类；HIDE 排除、PIN 优先。

## 6. 验收与交付记录（2026-11-30）

- 后端：`mvn -f apps/api/pom.xml -B verify` → **188 测试全绿**（`FinanceTest` 3 例、`P2Test` 5 例）；`node scripts/check-permissions.mjs` → 65 一致。
- 前端：`FinancePage`/`AssetsPage`/`ActivitiesPage`/`GovernancePage`/`MbtiPage`（含 `RecommendationsPage`）+ `Shell` 六项导航；`tsc --noEmit` 通过，`vite build` 67 modules / 417.40 kB（gzip 112.59 kB）。
- e2e：新增 `e2e/tests/p2-governance.spec.ts` 5 例（财务双审批与自批 403、资产盘亏退役、活动校方批准门禁、换届投票与结果、MBTI 可见范围与推荐解释）；全量 **27 通过 / 4 skip**。
- 数据迁移：`V15__p2_governance.sql` 在 H2 PostgreSQL 模式下应用成功（`asset` 金额列改名 `asset_value`；H2 不支持 `on conflict`，四处 upsert 改为「先 update 再按 0 行 insert」）。
- 未完成/后续：`docs/plan/PLAN.md` WP-P2-01..07 均为 `review`，待 owner 复核（H2.13）；导入页（Q-B8-02）、附件页（Q-B7-05）、CI 接 e2e（Q-B7-01）仍待处理。