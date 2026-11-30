# 发布门禁检查单（H5 依据）

- **目标版本**：0.1.0（master `095b12e`）
- **使用方式**：发布前逐条勾选并把结果写入 WORKLOG；任何一条「否」都不得发布。
- **状态口径**：`[ ]` 未做 / `[x]` 已完成 / `[-]` 不适用（须写原因）

## 1. 代码与构建

- [x] `mvn -f apps/api/pom.xml -B verify` 全绿：**188 测试**（`.cache/verify-p2.log`）
- [x] `cd apps/web; node node_modules/typescript/bin/tsc --noEmit` 通过
- [x] `node node_modules/vite/bin/vite.js build` 通过：71 modules / 431.89 kB（gzip 116.33 kB）
- [x] `node scripts/check-permissions.mjs` → 65 个一致（后端枚举 / shared / 权限矩阵）
- [x] 无未提交改动；`origin/master == HEAD`

## 2. 数据与迁移

- [x] Flyway V1..V15 在 H2（PostgreSQL 模式）与生产 PG 语法均通过
- [x] 在真实 PostgreSQL 上完整执行一次 V1..V15：本地 Docker `postgres:16`（容器 `icpc-pg`，端口 55432），Flyway `Successfully applied 15 migrations … now at version v15`，二次启动 `inserted=0 updated=70 skipped=357`（2026-11-30）
- [x] 种子幂等：二次启动 `inserted=0`（`SeedIdempotencyTest` 断言规则键 23、权限 65）
- [x] 不变量双保险：唯一键/CHECK 覆盖报名、成绩、任务、考勤、题单、志愿、财务、选举

## 3. 验收（AT）与端到端

- [x] 服务端：`AT-MATRIX.md` 中 AT-01..14 均有类/方法证据（AT-05/09/14 由 P1 批次补齐）
- [x] 浏览器 e2e：`cd e2e; node node_modules/@playwright/test/cli.js test` → **31 通过 / 4 skip**
- [x] CI：`.github/workflows/ci.yml`（后端 verify + 前端 build + 权限检查）、`.github/workflows/e2e.yml`（Playwright job，含失败产物上传）
- [ ] CI 上两条流水线均跑通一次（需要 push 后查看 GitHub Actions 结果）

skip 项说明：`at-p1-deferred.spec.ts` 中的 P1/范围外条目按 `AT-MATRIX.md` 标注；TECH-13 附件已由 `p0-gap-pages.spec.ts` 覆盖。

## 4. 安全与权限

- [x] 权限码 65 个、三方一致；新增路由必须带单权限 `@PreAuthorize`（`RoutePermissionTest` 扫描）
- [x] 越权负向：会员/队长/理事会/系统管理员各 403 用例（`PermissionRegressionTest`、各模块 TECH-11 用例）
- [x] 审批不自批：申请、成绩、导出、财务均有 `SELF_APPROVAL_DENIED`
- [x] 导出三权分离（request/approve/download）且每次写审计
- [x] 敏感数据：密码 Argon2id、refresh 仅 HttpOnly Cookie、错误响应无堆栈
- [x] 审计只增：`audit_log` 由 PG 触发器保护，无改删端点

## 5. 备份与恢复（NFR-06 / AT-12）

- [x] 应用级备份生成 + 校验接口与测试（`BackupTest` 4 例、e2e 备份段）
- [x] 同构恢复演练（本地 Docker `postgres:16`，2026-11-30）：`pg_dump -Fc` 备份 1.6 MB → 新建 `icpc_lab_restore` → `pg_restore` 成功；person/user_account/membership/contest_registration/audit_log 行数逐一相同，`audit_log` 两条触发器保留，`flyway_schema_history` 为 `15|p2 governance|t`；应用级备份 API 生成 19857 行 / 50 表并 `verify` 通过（8 项检查）
- [x] 恢复流程文档化（停机窗口、双人确认、禁止在线覆盖恢复）

## 6. 文档

- [x] 部署手册 `docs/ops/DEPLOY.md`
- [x] 备份恢复手册 `docs/ops/BACKUP-RESTORE.md`
- [x] 操作手册 `docs/ops/MANUAL.md`
- [x] 计划/追溯/验收矩阵/WORKLOG 同步（PLAN v1.33、TRACEABILITY §20、AT-MATRIX v1.6）
- [ ] B1/B2 门禁 H2.1/H2.2 签字（`docs/plan/REVIEW-B1B2.md` 待 owner 确认）
- [ ] P2 复核（H2.13）

## 7. 运维准备

- [ ] 生产环境变量清单核对（`APP_JWT_SECRET`、`DB_*`、`BOOTSTRAP_ADMIN_PASSWORD` 均为强随机）
- [ ] 反向代理与 TLS 配置评审
- [ ] 附件存储目录持久卷与备份策略落地
- [ ] 值班与联系人名单、故障上报路径

## 8. 发布动作

1. 打 tag：`git tag -a v0.1.0 -m "初版发布：P0+P1+P2 服务端与前端页面"`，推送 `--tags`
2. 构建产物归档（jar + dist + 构建日志）
3. 执行第 5/7 节未完成项后，再按 `DEPLOY.md` 第 4 节升级部署
4. 发布后 24 小时观察 `/actuator/health`、错误率、审计异常（`data integrity violation`、`FORBIDDEN` 突增）

## 9. 已知限制（发布说明需引用）

| 限制 | 原因 / 登记 |
|---|---|
| 逻辑备份只做生成与校验，不做在线覆盖恢复 | 需停机窗口，Q-B8-01 |
| 仅 CSV 导出，无 XLSX | 本地仓库无 POI，Q-B4-14 |
| 导出为审批后惰性生成，无后台 worker | 语义保留异步状态，Q-B4-13 |
| 部分阈值（连续不合格、三次缺勤、出勤率 50%、能力评分、排序公式）未确认 → 只提示 | 红线 3，Q-08 等 |
| 赛季排序/赛站分配为人工登记 | 公式未确认，Q-P1-3-01/02 |
| 混合年级暑训报名档位未定义 | BR-15 待确认，Q-B4-07 |
| 考核/能力分公式为默认口径 | Q-P1-2-02 待评审 |
| MBTI 仅记录展示，不参与任何计算 | FR-35 红线 |
| 生产 PG 上的迁移与恢复演练未执行 | 本地无 Docker，`RELEASE-CHECKLIST.md` 待办 |
## 10. 真实 PostgreSQL 验证记录（2026-11-30）

- 环境：Docker 29.8.0 → `postgres:16`，数据库 `icpc_lab`（端口 55432），API 以 `SPRING_DATASOURCE_DRIVER_CLASS_NAME=org.postgresql.Driver` 启动（H2 配置默认驱动，需显式覆盖）。
- 迁移与种子：V1..V15 全部应用，V2 审计触发器来自 `db/migration/postgresql/`；种子首启 `inserted=429`，二启 `inserted=0 updated=70`。
- e2e：全量 `31 通过 / 4 skip`（与 H2 结果一致）；`mvn verify` 仍 188 全绿。
- 本轮修复的跨库缺陷（H2 隐式转换掩盖，PG 暴露）：
  1. `membership.active_key` 为 `uuid` 列而实体字段是 `String` → `operator does not exist: uuid = character varying`；改 `Membership.activeKey`/`findByActiveKey` 为 `UUID`。
  2. JDBC 直接绑定 `java.time.Instant` → `Can't infer the SQL type ... java.time.Instant`；统一改绑 `java.sql.Timestamp.from(...)`（`TeamWorkService`、`NewbieService`）。
  3. PG 驱动对 `timestamptz` 返回 `java.sql.Timestamp` 而非 `OffsetDateTime`，原有强转 500；`ProblemSetService` 增加兼容 `Timestamp/OffsetDateTime` 的 `toInstant`/`toOffsetDateTime` 辅助。
  4. 备份快照在大库超过附件上限（`FILE_TOO_LARGE`）→ `FileService.storeGenerated` 与上传上限分离（生成文件上限 256MB）。
