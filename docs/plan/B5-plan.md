# B5 执行计划：WP-P0-26 权限回归与 AT 验收（服务端）

- 版本：v1.0（2026-11-29）
- 依据：`docs/plan/PLAN.md` v1.12（WP-P0-26 `proposed`）、`docs/00-开发边界约束.md` NFR-02/03、DOM-01、TECH-09/TECH-10、AT-01..14
- 前置：B4 已于 2026-11-29 经 H2.4 确认转 `verified`（`docs/plan/REVIEW-B4.md`）；B1/B2 仍待 H2.1/H2.2，不阻断本批服务端回归（只做回归与验收矩阵，不改业务语义）

## 1. 范围

**做**
1. `security/PermissionRegressionTest`：11 角色的权限基线（以 `docs/security/权限矩阵.md` §4 与 `SeedRunner.rolePermissions()` 为基线，覆盖 B4 新增的 `contest:*`/`registration:*`/`result:*`/`export:*`/`report:*` 与核心读写码）；断言 `GET /api/v1/auth/me` 返回的权限集合与基线一致（多一条或少一条都失败）。
2. 负向回归（AT-11 / ENG-07）：普通会员访问全局管理端点 403；SYSADMIN 不得替业务角色审批（`export:approve`、`application:review` 类端点 403）；未认证请求 401。
3. `docs/plan/AT-MATRIX.md`：AT-01..14 逐条写「服务端证据 → 测试类/方法 → 浏览器 e2e 状态」，作为 WP-26 验收矩阵与前端批次的输入。

**不做（登记为 Q-B5-01）**
- 浏览器端 Playwright e2e：`apps/web` 仍只有健康检查页，无页面可驱动；待前端页面批次启动时按 AT-MATRIX 逐条补 `e2e/at-xx.spec.ts`，本批不伪造 e2e 通过。
- 不新增权限码、不改种子映射；如回归发现文档与种子不一致，登记 Q-B5-02 并停下提交变更，不自行取舍。

## 2. 交付物

| 交付 | 位置 |
| --- | --- |
| 权限基线回归测试 | `apps/api/src/test/java/cn/edu/scuec/icpc/lab/security/PermissionRegressionTest.java` |
| AT 验收矩阵 | `docs/plan/AT-MATRIX.md` |
| 回写 | `PLAN.md`（WP-26 → `review`）、`TRACEABILITY.md`（AT-11 服务端证据、§11 B5 对照）、`WORKLOG.md` |

## 3. 权限基线（回归期望，节选自矩阵与种子）

| 角色 | 必须有（示例） | 必须无（示例） |
| --- | --- | --- |
| APPLICANT | `contest:read`、`application:create` | `registration:create`、`plan:read`、`export:request` |
| MEMBER / TEAM_MEMBER | `contest:read`、`registration:create`、`team:create`、`plan:read`、`task:read`、`attendance:read` | `contest:write`、`result:write`、`export:approve`、`plan:publish` |
| CAPTAIN | MEMBER 全部 + `team:manage`、`report:read`、`profile:read:scoped` | `contest:write`、`export:approve` |
| MENTOR | `plan:write`、`task:write`、`registration:review`、`result:write`、`export:request` | `plan:publish`、`contest:write`、`export:approve`、`export:download` |
| MINISTER | MENTOR 全部 + `contest:write`、`result:verify`、`plan:publish`、`member:write` | `export:approve`、`account:read` |
| PRESIDENT | `contest:write`、`result:verify`、`plan:publish`、`export:approve`、`export:download`、`audit:read` | `account:read`、`role:assign`、`system:config`、`job:run` |
| COUNCIL | `member:exit`、`report:read`、`contest:read`（只读） | `contest:write`、`task:write`、`export:approve`、`export:request` |
| ADVISOR | `export:approve`、`export:download`、`result:verify`、`plan:approve` | `task:write`、`plan:write`、`member:write` |
| OFFICE | `export:request`、`export:download`、`application:review` | `export:approve`、`result:write`、`plan:write` |
| SYSADMIN | `account:read`、`role:assign`、`audit:read`、`system:config`、`job:run` | `export:approve`、`application:review`、`result:verify`、`member:exit` |

## 4. 验收

- `mvn -f apps/api/pom.xml -B verify` 全绿（预期 121 + 新增用例数）
- `node scripts/check-permissions.mjs` → 65 一致
- 权限回归用例对「多/少一条权限」敏感（不是空跑）：测试中至少一条断言依赖 B4 新增码（`export:approve`、`registration:review`）
- AT-MATRIX 中 AT-01..08/10..13 每条至少有一个服务端测试方法可点击跳转

## 5. 风险

- 若矩阵文档与种子不一致：停下登记 Q-B5-02，按「文档为准、种子修正走计划变更」处理，不静默改测试迎合实现。
- `/auth/me` 只返回权限码不含 scope：范围（SELF/TEAM/DEPARTMENT）仍由 `ScopeGuard` 与既有负向测试覆盖，本测试只锁权限码基线。