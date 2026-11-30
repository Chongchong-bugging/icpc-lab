# 工作日志（WORKLOG）

> 每次会话结束前追加一条；记录"做了什么/为什么/验证结果/下一步"。不写流水账，写决策与证据。

## 2026-11-26（G0）

**完成**

- 解析需求规格 44 FR / 21 BR / 8 NFR / 14 AT / 15 Q，导出 `scripts/extract_spec.py` 与 `.cache/spec_dump.txt`。
- 范式选型：Plan-Execute；产出 `docs/00-开发边界约束.md` v1.1.0（含 PAR/SCOPE/TECH/DOM/DATA/ENG/DENY 条款）。
- 技术栈改 Java：ADR-0001（Spring Boot 3.5.15 + Java 21 + PostgreSQL 16 + React 19）。
- 领域模型：ADR-0002（身份五维、Q-02 分开建模、Q-03 包含关系、状态机、I-01..I-24）。
- 权限矩阵 v1、种子数据规范 v1、TRACEABILITY v1、PLAN v1。
- 脚手架：`apps/api`（Spring Boot）与 `apps/web`（React+Vite）。

**决策**

- Q-02：新会员默认备选，观察是考核状态（D-01）。
- Q-03：集训队队员 ⊂ 实验室成员，类型层级表达；结束子身份不自动结束父身份（D-02）。
- 本地 Maven 仓库固定 `.cache/m2repo`（默认 `.m2` 在 workspace 外，被沙箱拒绝写入）。
- G0 不实现业务功能；只做可构建、可启动、可测试的基线。

**验证**

- 后端：`mvn test` → `Tests run: 2, Failures: 0, Errors: 0`；`mvn package` 成功；`java -jar apps/api/target/lab-api-0.1.0-SNAPSHOT.jar --server.port=18080` 后 `GET /api/v1/health` 返回 200 且带 `X-Request-Id`，`GET /api/v1/members` 返回 401 `UNAUTHENTICATED`。
- 前端：`pnpm install` + `pnpm -r build` 成功（tsc --noEmit 通过，vite 7.3.8 产出 `apps/web/dist`）。
- 治理：`node scripts/check-permissions.mjs` → `权限码一致：62 个（后端枚举 / shared / 权限矩阵）`。
- 环境限制：DSH 沙箱禁止 Node 派生子进程（`spawn EPERM`），pnpm 的 esbuild postinstall 与脚本需在完整权限下执行；CI 或普通终端不受影响。已在 `pnpm-workspace.yaml` 写入 `allowBuilds: esbuild: true`。
- H1 自检：G0 文档齐备；后端可构建/启动/健康检查；前端可构建；权限码一致；CI 工作流已配置（尚未在 GitHub 实际运行）。H1 为人工门禁，待用户确认后才进入 P0。
- 仓库已 `git init`，尚未提交首个 commit（等待 H1 确认后一并提交基线）。

**下一步**

- 开 WP-P0-02：Flyway V1（人员/账号/角色/组织/申请/会员 + 种子），先落 ADR-0002 中的核心表与不变量。
- 待用户确认：Q-01 部门名称、Q-04/Q-05 阈值、审批链默认级数。

## 2026-11-26（G0 基线归档）

- 远端仓库：<https://github.com/Chongchong-bugging/icpc-lab>（public，默认分支 `master`）。
- 首个 commit `1c13601` 已推送；GitHub Actions 首跑通过（backend / frontend / governance 三个 job）。
- 本地 `.cache/`、`.pnpm-store/`、`node_modules/`、构建产物均按 `.gitignore` 排除，不入库。
## 2026-11-26（B0：基础设施）

**完成**

- WP-P0-02：Flyway V1（`apps/api/src/main/resources/db/migration/common/V1__core.sql`，18 张核心表 + 索引 + CHECK/FK）；PostgreSQL 专属 V2 审计触发器（`db/migration/postgresql/V2__audit_append_only.sql`）；H2 空迁移（`db/migration/h2/V2__audit_append_only.sql`）。
- 种子：`seed/SeedRunner.java`，11 角色 + 角色权限、4 部门、7 岗位、1 届次 + 3 学期、5 身份类型、10 算法大类、21 规则键（5 个 MANUAL 空值）、管理员引导；`seed_run` 记录计数。
- WP-P0-03：`auth/AuthService`、`AuthController`、`LoginAttemptService`、`RefreshCookieFactory`、`JwtService`（HS256，15 分钟 access + 7 天 HttpOnly refresh）、Argon2id（`Argon2PasswordEncoder(16,32,1,19456,2)`）、失败锁定、`token_version` 即时失效。
- WP-P0-04：权限码 62→64（`file:upload` / `file:download`，三方一致）；`AccountPrincipal/ScopeGrant/ScopeType/ScopeGuard/PermissionQuery/JwtAuthenticationFilter`；账号与角色管理 API（`identity/AccountService|RoleService|Controller`）。
- WP-P0-05：`audit/AuditService|AuditController`（REQUIRES_NEW、请求号/IP/UA、前后快照、无写改删端点）；`file/FileService|FileTokenService|FileController`（5MB 上限、SHA-256、PRIVATE/SCOPED/INTERNAL、300 秒签名下载 URL）；规则键维护 `rule/RuleService|RuleController`。
- 文档：PLAN v1.2、TRACEABILITY v1.1、ADR-0003（审计快照存储）、权限矩阵 §3/§4 附件与审批行。

**决策**

- 本地无 Docker/PostgreSQL：集成测试使用 H2 2.3.232 PostgreSQL 模式 + Flyway，SQL 限定双库共同语法（`timestamp with time zone`、无部分索引、无 `generated ... stored`）；Testcontainers 验收留到 CI 有 Docker 时补。
- 部分唯一性用应用维护的可空键列模拟：`membership.active_key`（非终态=person_id）、`membership_application.open_type`（未终结=type），配 UNIQUE + CHECK；PG 侧后续可用部分唯一索引替换。
- 审计快照改 `varchar(4000)` JSON 文本（ADR-0003），生产不可变性由 PG 触发器保证。
- 登录失败计数必须 `REQUIRES_NEW` 独立提交：失败后抛 401 会让外层事务回滚，若同事务计数与锁定会丢失（发现于首轮测试，已修复）。
- `SYSADMIN` 不授予 `application:review / approval:act / approval:delegate / plan:approve / plan:publish / result:verify / team:approve / export:approve`（不得业务审批）。
- 生产管理员密码只来自 `BOOTSTRAP_ADMIN_PASSWORD`，缺失即启动失败；本地 dev 回退 `DevOnly!2026`（仅 default profile）。

**验证**

- `mvn -f apps/api/pom.xml verify` → `Tests run: 24, Failures: 0, Errors: 0`，BUILD SUCCESS。
  - AuthFlowTest 7：登录下发 HttpOnly refresh、/me 权限目录 64、刷新轮换与重放整族撤销、登出撤销、停用后旧 token 立即 401 且再登录 403、5 次失败后 423。
  - AuthorizationTest 4：APPLICANT 读账号/审计/角色 403、读规则 200 而写规则 403、未认证 401、SYSADMIN 正向 200。
  - RoutePermissionTest 2：全路由必须有 `@PublicEndpoint` 或 `@PreAuthorize("hasAuthority(...)")` 且权限码在枚举中；公开路由 ≥5、受控路由 ≥12。
  - AuditAndRuleTest 4：规则更新写审计（含前后快照、requestId）、MANUAL 带值 400、审计无 DELETE 路由、5 个 MANUAL 键保持空值。
  - FileAccessTest 3：签名 URL 无认证下载、篡改 token 401、PRIVATE/SCOPED 越权 403、归档后 404。
  - SeedIdempotencyTest 2：重复执行不新增角色/权限/规则/部门；11 角色、21 规则、5 MANUAL。
  - HealthControllerTest 2：健康检查 200 + 请求号，未认证 401。
- 治理：`node scripts/check-permissions.mjs` → `权限码一致：64 个（后端枚举 / shared / 权限矩阵）`。
- 启动日志：Flyway 应用 2 个迁移；`种子完成：inserted=415 updated=0 skipped=0`。

**遗留 / 下一步**

- 待人工 H2.0 批评审确认 B0 gate（登录/停用即时失效、越权 401/403、审计不可改）。
- 前端登录页与路由守卫未做（B0 只交付服务端契约）；`apps/web` 仍为健康检查页。
- Testcontainers/PostgreSQL 实库验证、`audit_log` jsonb 迁移、TEAM 范围判定（B1 队伍模型落地后补）待补。
- 下一步 B1：FR-01 组织任期、FR-02 入会申请、FR-03 会员档案、FR-04 注册考核、FR-05 退出、FR-29 审批通知。
## 2026-11-26（B1：组织/申请/会员/注册/退出/审批通知）

**完成**

- WP-P0-06：`org/` 部门/岗位/届次/学期/任职（`position_assignment`，active_key 唯一防重复任职）；`OrgService.assign/end` 结束任职即回收角色并递增 `token_version`；页面 `OrgService` 提供只读列表。
- WP-P0-08：`application/` 申请 7 态（DRAFT/SUBMITTED/PROCESSING/RETURNED/APPROVED/REJECTED/WITHDRAWN）+ 版本快照（`application_version`）+ 审核轨迹（`application_review` 只追加）+ `channel`（COMPETITION/GENERAL）；退回可改稿重提（生成新版本）；撤回释放 `open_type`；审批通过 ≠ 生效（`effective_at`/`effected_at` 分离）。
- WP-P0-07：`member/` 会员档案与分类查询（关键词/身份/生命周期/部门）、身份变更留史（`identity_history`）、奖惩记录只追加。
- WP-P0-09：`member/RegistrationService` 学期注册（同人同学期唯一、幂等）、考核三态（PENDING/QUALIFIED/OBSERVING）、观察名单不自动除名（MANUAL 阈值）。
- WP-P0-10：退出/转会生效逻辑：JOIN→LAB_MEMBER/PROBATION；TRANSFER→TEAM_MEMBER；EXIT→EXITED+exitedAt+exitReason；集训队在 `submit` 校验 15 个工作日告知期（不足 409）。
- WP-P0-24：`approval/` 审批实例与节点（多级、待办、撤回）、`notification/` 站内信（有人提交/审核结果/生效结果）；`/approvals/todo` 按业务权限过滤，禁自批。
- 迁移：`db/migration/common/V3__b1_member.sql`（7 张新表 + 申请表补列 `channel/form/effective_at/effected_at`）。
- 文档：PLAN v1.4、TRACEABILITY v1.2（§7 B1 条款对照）、B1-plan v1.0。

**决策**

- 退出告知期只提示、不自动除名：集训队在提交时按 `exit.notice_workdays` 阻断不足天数；普通会员不阻断；`effective_at` 到点后仍需人工 `effect`（D-05 审批≠生效）。
- 审批通过时清空 `open_type`、写入 `effective_at`；`effected_at` 为实际生效时间，两者分离以支撑"已批准未生效"。
- 申请详情与生效操作不共用 `application:review`：生效仅需 `member:write`，避免 SYSADMIN 因不授予业务审批权限而无法完成组织确认（同时避免 `detail()` 的 403 回滚整个事务）。
- 考核结论以 `semester_registration.assessment` 为准并同步 `membership.assessment`，避免两处事实源分叉（ADR-0002）。
- 已退出成员回看档案走"最近一条 membership"（DOM-15 历史可查），不依赖 active_key。

**验证**

- `mvn -f apps/api/pom.xml verify` → `Tests run: 34, Failures: 0, Errors: 0`，BUILD SUCCESS。新增 10 例：
  - `ApplicationFlowTest` 2：JOIN 全流程（退回→v2→重提→通过→生效）、自批 403 且状态不变。
  - `ExitFlowTest` 4：退出全流程（15 个工作日告知期→到期生效→EXITED）、集训队不足 15 日 409、普通会员退出不受告知期限制、非会员 409。
  - `RegistrationTest` 2：注册幂等 + 考核三态同步 + 非法值 400、非会员 409。
  - `OrgAssignmentTest` 2：任职授予角色/重复 409/结束任职旧令牌 401、APPLICANT 403。
- 治理：`node scripts/check-permissions.mjs` → 64 个权限码三方一致。
- Flyway：V1+V2+V3 应用成功；种子仍 415 条。

**遗留 / 下一步**

- 待人工 H2.1 批评审确认 B1 gate：AT-01（申请双路径/学号不重复）、AT-02（任职与任期失效）、AT-10（低出勤不除名 + 退出分流）、退回可重提。服务端已覆盖，浏览器 E2E 待 B2。
- 前端登录页与申请/审批页面未做；`apps/web` 仍是健康检查页。
- 待确认（B1-plan §6）：观察会员口径、考核三态枚举是否最终、普通退出是否需审议会、通知渠道是否仅站内信。
- TEAM 数据范围仍未实现（队伍模型随 B2）；`position_assignment` 的权限到期自动失效目前靠"结束任职"显式操作。



## 2026-11-26（B2：算法目录 + 题目与标签 + 导入框架 + 训练计划）

**完成**

- WP-P0-11 算法目录：`V4__b2_problem_plan.sql` 扩展 `algorithm_category`（`name_key` 唯一、`short_name/description/stage/suggested_difficulty/owner_person_id/merged_into_id`），新增 `category_attribute`、`category_relation`；`category/CategoryService` 提供三级目录、属性 upsert、前置无环（DFS）、停用（有启用子节点拒绝）、同级合并（迁移题目、保留 `merged_into_id` 别名）。
- WP-P0-12 题目与标签：`problem`（`(source_key,title_key)` 唯一）、`problem_algorithm`（`is_primary` + 可空唯一 `primary_key` + check，保证恰一主算法）、`tag`（TYPE/SKILL/YEAR/LEVEL）、`problem_tag`；`problem/ProblemService` 动态过滤（分类/标签/来源/关键词）、分页上限 100、逻辑停用。
- WP-P0-13 导入框架：`import_batch`（PREVIEW/APPLIED/FAILED + `file_sha256`）、`import_row_error`（只追加）；手写 RFC4180 `CsvParser`；`importing/ImportService` 预检→确认两阶段、同文件幂等、错误行 CSV 回执；本期 handler 仅 `MEMBER`（姓名/学号/邮箱/电话/专业/年级）。
- WP-P0-14 训练计划：`training_plan`（kind=学期/寒假/暑假、status 五态、`current_version`、内容 JSON 文本）、`training_plan_version`（版本快照只追加）；`trainingplan/TrainingPlanService` 复用 `ApprovalService`（bizType=`TRAINING_PLAN`，`permissionFor`→`plan:approve`），提交按 `plan.submit_deadline_weeks` 校验，发布后不可改只能 `POST /versions`。
- 权限：新增第 65 个权限码 `import:write`（枚举/shared/权限矩阵/种子 MENTOR 列表四方同步）。

**决策**

- 目录读取复用 `problem:read`、标签字典写入复用 `category:write`，不新增 `category:read`/`tag:write`，避免权限矩阵膨胀与"读题库即读目录"的业务一致性割裂。
- 每题恰一主算法用"可空唯一 `primary_key` + check"在 DB 层兜底（`primary_key = problem_id` 当主算法，否则 NULL），服务层先给 400 语义错误，避免依赖 H2/PG 的表达式索引差异。
- 导入幂等键取 `(kind, file_sha256)` 且只认 PREVIEW/APPLIED 批次：同文件重复提交返回原批次（`duplicate=true`），错误行以 `import_row_error` 为准，不落原始文件（减少个人信息副本）。
- 计划批准后允许编辑：APPROVED 编辑回 DRAFT 并递增版本，避免"批准即冻结"导致学期中计划无法修订；PUBLISHED 才按 DOM-15 永久冻结。
- 属性 code 统一大写存储；前置成环用 409（状态冲突）而非 400，自环仍 400。

**验证**

- `mvn -f apps/api/pom.xml verify` → 62 测试、0 失败 0 错误（B2 新增 28：CategoryTest 8 / ProblemTest 7 / ImportTest 6 / TrainingPlanTest 7）。
- `node scripts/check-permissions.mjs` → 65 个权限码三方一致；`AuthFlowTest.permissionCatalogSize` 同步为 65。
- 前端构建回归：新增权限码还须同步 packages/shared/src/labels.ts 的 PERMISSION_LABELS（Record<PermissionCode,string>），否则 `tsc --noEmit` 报 TS2741（首轮 CI 即因此失败，已修复为 d0e5f34）。
- Flyway 在 H2 上应用 V1..V4；`RoutePermissionTest` 覆盖新增 4 个控制器（均有 `@PreAuthorize`）。

**遗留 / 下一步**

- 待 H2.2 批评审确认 B2 gate（AT-13 服务端部分、计划审批发布、导入回执）；E2E `at-13.spec.ts` 待 P1 前端。
- `ATTENDANCE`/`RESULT` 导入 handler 未开放（返回 400 `IMPORT_KIND_NOT_SUPPORTED`），待考勤/成绩模块（WP-P0-16/19）落地后接入。
- FR-39 学习路线、FR-08 题单、FR-41 题目导入仍 deferred；B2 只提供无环校验与目录/题目基础数据。
- `TEAM` 数据范围、前端题库/计划页面仍未实现。

## 2026-11-28（B3：队伍 + 任务 + 考勤 + 寒假）

**完成**

- WP-P0-19 队伍：`V5__b3_team_task_attendance.sql` 建 `team`（赛季内队名唯一、5 态）与 `team_member`（区间 + `active_key` 可空唯一）；`ScopeGuard` 补 `canAccessTeam`/`teamIdsOf`/`hasGlobal`（TEAM 范围 SQL 层过滤，B1 遗留补齐）；`ApprovalService.permissionFor` 加 `TEAM → team:approve`；3 人规则读 `team.xcpc.size`（BLOCK）；建队自动授予队长 CAPTAIN（TEAM 范围）；调队 = 结束旧行 + 插新行；审批 ≠ 公示（publish 独立写 `published_at` + 通知）。
- WP-P0-15 任务：`task`/`task_problem`/`task_assignment`/`task_completion` 四表；原始（`raw_status`）/认定（`verified_status`/`counted`）分离，DB check 保证 counted 仅在 VERIFIED；`(assignment, problem)` 唯一去重；完成率分母 0 → null，WAIVED/逾期口径读新增规则键 `task.count_waived`/`task.count_late`（WARN，种子 21→23）；个人/团队分列统计。
- WP-P0-16 考勤：`attendance_session`/`attendance_record`/`attendance_amendment`；签到幂等（本人 SELF 模式重复返回原记录；工作人员代录重复 409）；修订先写 amendment（reason 必填 + 前后值）再改记录；三时长分列（planned/checked/self_reported）；close 只发 `ATTENDANCE_REVIEW` 通知，`manualPending=true`，绝不改会员状态。
- WP-P0-18 寒假：`task.week_no` + `uq_task_plan_week`；`POST /tasks/winter-template` 按 `winter.weeks`（缺省 4）生成周任务，须绑定 WINTER 计划，重复 409；提交 note 承载答疑并通知核验人；完成率复用任务口径。
- 修复 B2 遗留缺陷：`TrainingPlanService.writeVersion` 无内容计划 snapshot=null 违反 NOT NULL → 409；以 `{}` 兜底（WinterTest 发现，TrainingPlanTest 回归不受影响）。
- 文档：PLAN v1.6、TRACEABILITY v1.4（§9 B3 条款对照）、B3-plan v1.1（§8 执行回写）、HANDOFF-B3 §6 补两条新坑。

**决策**

- 本批不做 WP-P0-17（FR-16 在 TRACEABILITY 为 P1 deferred，做会越界）；FR-15 移出 B3 批次表，待计划变更单独成批。
- 已确认队伍调队后人数不符 → 回 DRAFT 重新确认（安全默认）；REJECT→REJECTED、RETURN→DRAFT 均可再提交。
- 未新增权限码（保持 65）；新增 2 个规则键属 DOM-33 可配口径，`SeedIdempotencyTest` 计数 21→23 同步。
- 环境：本机为 zip 导出工作区（无 .git），`git init` + fetch origin/master（7d5fe1c）恢复，工作树与远端一致；JDK 21 用 IDEA JBR 21.0.8、Maven 3.9.4（E:\IDEA）、本地仓库 `.cache/m2repo`（交接简报的 C:/Users/23627 路径本机不存在）。
- 沙箱会把上一后台 job 的构建产物标记只读 → 每次 verify 前清理 `apps/api/target`。

**验证**

- 基线：`mvn -f apps/api/pom.xml verify` → 62 测试全绿（V1..V4）；`node scripts/check-permissions.mjs` → 65 个一致。
- WP-19 后：71 测试全绿（TeamTest 9：3 人校验/审批公示/阵容留史/退回重提/禁自批/TEAM 范围/重名/队长校验/管理越权）。
- WP-15 后：80 测试全绿（TaskTest 9：差异化下发/待核实不计分/去重/WAIVED 口径/逾期口径/分母 0/个人团队分列/越权/核验状态机）。首轮 4 例 500：H2 `queryForList` 对 timestamptz 返回 OffsetDateTime 强转 Timestamp 失败 → 改类型化 RowMapper（新坑已录 HANDOFF §6.10）。
- WP-16/18 后：`mvn verify` → 92 测试全绿（AttendanceTest 7 + WinterTest 5）；权限码仍 65 一致；Flyway H2 应用 V1..V5。
- 命令环境：`$env:JAVA_HOME='E:\IDEA\IntelliJ IDEA 2025.3\jbr'`；`$env:MAVEN_ARGS='-Dmaven.repo.local=<workspace>/.cache/m2repo'`。

**遗留 / 下一步**

- 待 H2.3 批评审确认 B3 gate：AT-03（待核实不计分/去重）、AT-04 寒假部分（周数/完成率）、AT-06 组队部分（3 人确认/阵容留史）、BR-03（低出勤只提醒）。
- 前端页面未做（apps/web 仍健康检查页）；E2E at-03/04/06 待前端批次。
- WP-P0-17 新生培养需先提计划变更（FR-15 与 FR-16 拆分）；`ATTENDANCE`/`RESULT` 导入 handler 仍未开放。
- 队伍沟通（FR-19 的沟通记录）本期以通知承载，未建独立沟通表；公示范围（全校可见 vs 队内）待评审确认。

**远端交付记录（2026-11-28）**

- 本机 GCM 无上游凭据，设备码登录授权账号为 `lincx7`，对 `Chongchong-bugging/icpc-lab` 无写权限（push 403）。
- 已按用户要求向上游发起权限请求：issue <https://github.com/Chongchong-bugging/icpc-lab/issues/7>（请求给 lincx7 加 collaborator write）。
- 分支已推送至 fork `lincx7/icpc-lab`，跨仓库 PR：<https://github.com/Chongchong-bugging/icpc-lab/pull/8>（head `9d385d0`，base master）。
- PR 的 CI 处于 `action_required`（首次 fork 贡献者需仓库所有者批准运行）；合并 master 与删除已合并分支待所有者授权或直接在 PR 合并。
- 提交哈希：`2b4d669`（team）→ `1d9622c`（task+winter）→ `8ccc377`（attendance）→ `9d385d0`（docs）。
## 2026-11-29（H2.3 评审 + B4 WP-22：竞赛共享核心与非 XCPC 报名）

**目标（用户 m00050/m00052）**：按 B3 的 H2.3 五条评审要点写下一步计划，并开始下一步（B4）。

**计划（Plan）**

- 新增 `docs/plan/REVIEW-H2.3.md`：五条要点逐条给证据与结论，全部通过；B3 由 `review` 转 `verified`；待确认 Q-B3-01（寒假公示范围）不阻断。
- 新增 \docs/plan/B4-plan.md\ v1.0：B4 五个 WP（20 暑训 / 21 校赛 / 22 非 XCPC / 23 XCPC / 25 报表导出）；策略为「先共享核心后差异化」，V6 建竞赛共享核心（类型/赛事/报名/阵容快照/成绩/成绩修订），V7 暑训日历，V8 导出任务；先落 WP-P0-22 的竞赛核心，其余 WP 复用。
- `docs/plan/PLAN.md` → v1.7：B3 → verified；B4 执行中；WP-P0-22 → `review`。

**执行（WP-P0-22）**

- `apps/api/src/main/resources/db/migration/common/V6__b4_contest.sql`：`contest_type`、`contest`、`contest_registration`、`contest_registration_member`、`contest_result`、`contest_result_revision` 六表 + 索引 + CHECK/UNIQUE。
- \seed/SeedRunner.java\：新增 \seedContestTypes()\（7 种赛事类型幂等 upsert，run() 内调用）。
- 新增 \contest/ContestService.java\（JdbcTemplate）：类型/赛事 CRUD、报名（窗口/模式/资格/队长/代报/重复报名版本递增）、审核（APPROVE→PENDING_EXTERNAL）、外部确认（仅 PENDING_EXTERNAL→CONFIRMED）、撤回、\mine\/\listRegistrations\（SQL 层数据范围）、\detail\/\snapshot\、\stats\（DOM-36 状态分列 + 队数/人数去重）；审计 6 类动作 + 通知。
- 新增 \contest/ContestController.java\：13 个路由，全部带 \@PreAuthorize\（contest:read/write、registration:create/review），权限码沿用 65 个。
- 新增 \ContestTest\ 8 例：DATA-04 可配置类型、模式/窗口/资格、AT-08 待外部确认、DOM-15 阵容快照、队长校验、重复报名/撤回/统计、I-07 禁自批、权限 403。

**验证**

- \mvn -f apps/api/pom.xml -B verify\ → **100 测试全绿**（新增 ContestTest 8 例；TeamTest/TaskTest/… 既有 92 例回归通过），\SeedIdempotencyTest\ 规则键仍 23。
- \
ode scripts/check-permissions.mjs\ → \权限码一致：65 个\。
- Flyway 在 H2 上应用 V1..V6；种子首次 \inserted=428\，二次 \inserted=0 updated=70\（幂等）。

**缺陷与教训（本轮 4 处）**

1. V6 约束名与 V3 冲突：H2 约束名全库唯一，\ck_registration_status\ 已存在于 \V3__b1_member.sql\ → 改名 \ck_creg_*\。教训：新迁移建约束前先全量比对既有 \ck_/uq_/fk_\ 名。
2. \ContestService.listRegistrations\ 内部重载重复追加 contestId 参数 → count SQL 绑定参数错位，H2 \parameterIndex\ 错误被统一映射成 409，表现为「GET 列表 409」。教训：范围参数与主键参数分离传入。
3. \ContestTest.fullTeam\ 重复提交队伍导致 409，提交职责归 \submitAndApprove\。
4. 缺 \GET /registrations/{id}\：补控制器路由 + \ContestService.detail\ 范围校验，\snapshot\ 复用。

**遗留 / 下一步**

- TRACEABILITY 已补 FR-24/AT-08 与 §10 B4 对照；H2.4 评审前剩余 WP：20（暑训 V7）、21（校赛成绩/修订/导出名单）、23（XCPC 赛季/预选/证据）、25（报表导出 V8 + DATA-12 异步审计）。
- Q-B3-01（寒假公示范围）、Q-B4-01..05（报名批次/补正/撤回/外部确认/类型自定义口径）待业务与评审确认。

## 2026-11-29（B4 WP-20：暑训日历 + 年级分档名单）

**计划**：按 B4-plan v1.1 第 2 个 WP 执行；名单复用竞赛报名域（contest.batch=SUMMER），日历独立建 V7。

**执行**

- V7__b4_summer.sql：summer_calendar（term/name/start_date/end_date/status/published_at）、summer_calendar_day（kind TRAINING/SHARING/MAKEUP/ACTIVITY/REST + afternoon_kind）、summer_calendar_change（只追加，before/after + reason NOT NULL）。
- summer/SummerCalendarService.java：create（起止日期必填、顺序与 6 个月上限、同学期同名 409）、BR-14 模板生成（周一至周六训练、周六下午活动、周日休息）、changeDay（无原因 400，写变更历史 + 审计）、publish（plan:publish，DRAFT→PUBLISHED，通知 plan:read）。
- summer/SummerCalendarController.java：6 路由（list/get/days/create/changeDay/publish），权限 plan:read/write/publish。
- contest/ContestService.java：checkPersonEligibility 增 gradeBand（NEWBIE=grade≤1、HIGH=grade≥2，未知档 400）。
- SummerCalendarTest 5 例：BR-14 模板、BR-16 日期必填、变更留因且历史不覆盖、发布与生成分离、AT-07 年级分档。

**验证**

- mvn -f apps/api/pom.xml -B verify → **105 测试全绿**（SummerCalendarTest 5 + ContestTest 8 回归）。
- 
ode scripts/check-permissions.mjs → 65 个一致（未新增权限码）。

**缺陷 / 决策**

- 首轮无失败；沿用 WP-22 的「约束名全库唯一」教训，V7 约束统一 ck_summer_* / uq_summer_* / fk_summer_*。
- 决策：不建独立 summer_list 表，名单复用报名域；gradeBand 只支持单档，混合年级（Q-B4-07）待确认；模板固定周日休息（Q-B4-06）。

**遗留 / 下一步**

- WP-P0-21 校赛（FR-23）：成绩录入/导入、排名、奖项去重（DOM-34）、名单导出（依赖 WP-25 的 export_job）、成绩修订留因（DOM-14）。
- WP-P0-23 XCPC 赛季/预选（FR-26）；WP-P0-25 报表导出 V8 与 DATA-12 异步审计。

## 2026-11-29（B4 WP-21：校赛成绩、修订留痕与奖项统计）

**计划**：按 B4-plan v1.2 第 3 个 WP 执行；V6 已建 contest_result / contest_result_revision 两表，本 WP 只补服务、路由与测试，不再新增迁移。

**执行**

- contest/ContestResultService.java（JdbcTemplate）：entry（只允许 `PENDING_EXTERNAL/CONFIRMED` 报名；DRAFT 可直接改、已发布改必须给原因）、importRows（逐行校验，有错误整批不写；相同内容 unchanged、变更 updated 并留修订）、publish（result:verify，只发 DRAFT，无待发 409）、awards（DOM-34：团队奖计 1 项、获奖人次按快照成员数累加）、revisions（历史前值/后值/原因）。
- contest/ContestResultController.java：6 路由（list/entry/import/publish/awards/revisions），权限 contest:read、result:write、result:verify。
- ResultTest 5 例：成绩只登记已通过报名（409/403）、正式成绩修订必须留因（DOM-14）、导入先校验后写且幂等、团队奖项去重 + 3 人次（DOM-34）、按名次排序与发布需 result:verify。

**验证**

- mvn -f apps/api/pom.xml -B test -Dtest=ResultTest → 5/5 通过。
- mvn -f apps/api/pom.xml -B verify → **110 测试全绿**（ResultTest 5 + 既有 105 回归）。
- node scripts/check-permissions.mjs → 65 个一致（未新增权限码）。

**缺陷 / 决策**

- 编译期两处：`ApiException` 的访问器是 `code()` 不是 `getCode()`；`int draft = queryForObject(...)` 与 `draft == null` 拆箱错误 → 改 `Integer`。
- 决策：导入只接受 JSON 行，不解析 Excel/CSV（Q-B4-10）；校赛总结不建独立表（Q-B4-09）；名次人工登记，不做自动排序（Q-08）。

**遗留 / 下一步**

- WP-P0-23 XCPC 赛季/预选（FR-26）：同赛季多场、当场成员快照、成绩证据、修订留史。
- WP-P0-25 报表导出（FR-30 / DATA-12/13 / AT-12）：V8 export_job、导出申请审批异步、与页面同权限同 SQL 过滤；同时补名单导出与 CSV/Excel 模板。

## 2026-11-29（B4 WP-23：XCPC 赛季与网络预选赛）

- **计划**：B4-plan §WP-P0-23（FR-26 / BR-13 / DOM-15 / AT-06 服务端）；Q-08 未定，只做人工名次与证据，不做自动出线。
- **执行**：
  - `contest/ContestService.java`：新增 `season(termId)`（按 `contest.season_term_id` 汇总场次、状态、报名数、待外部确认数、成绩数、`xcpcRoundCount`、`teamSize`）与 `xcpcRequiredSize()`（读 `rule_config.team.xcpc.size`，BLOCK 默认 3，非 BLOCK 不阻断）；`checkTeamEligibility` 对 `XCPC_NETWORK` 套用该人数。
  - `contest/ContestController.java`：`GET /api/v1/contest-seasons/{termId}`（`contest:read`）。
  - `contest/ContestResultService.java`：新增 `assertEvidence`，成绩登记/导入前校验 `evidence_file_id` 必须是已上传的 `file_object`（400 `EVIDENCE_FILE_NOT_FOUND`，避免 FK 500）。
  - 测试 `apps/api/src/test/java/cn/edu/scuec/icpc/lab/contest/XcpcSeasonTest.java` 5 例：赛季汇总、三人规则、快照冻结、证据校验 + 修订、同赛季按场独立计分。
- **验证**：全量 `mvn -f apps/api/pom.xml -B verify` → 115 测试全绿；`node scripts/check-permissions.mjs` → 65 个一致（无新增权限码）；二次种子幂等不变。
- **缺陷与决策**：①测试初版未显式 `{"teamConfirmed":false}`，先命中「队伍尚未确认」而非人数校验 → 在测试中显式声明；②快照成员 JSON 字段是 `personName`（非 `name`），断言按实际字段；③赛季中调整人数规则不重算旧快照（Q-B4-11）；④Q-08 出线/交叉排序未确认（Q-B4-12），不做自动计算。
- **遗留**：H2.4 评审确认 Q-B4-11/12；AT-06 前端展示待前端批次；报表导出 WP-P0-25 待做。
## 2026-11-29（B4 WP-25：报表导出申请/审批/下载）

- **计划**：B4-plan §WP-P0-25（FR-30 / AT-12 / DATA-12 / DATA-13 / TECH-11）；沿用 `export:request/approve/download` 三权分离，申请人不得自批；导出与页面同源同权限同 SQL 过滤（TECH-11）。
- **执行**：
  - `V8__b4_export.sql`：`export_job`（`job_type/format/filters_json/scope_json/status/requested_by/approved_by/reject_reason/row_count/file_id/error_message/finished_at` + 状态/格式/驳回原因/行数 CHECK + 请求人/审批人/文件 FK + 两个索引）。
  - `file/FileService.storeGenerated(...)`：生成时落盘（SHA-256 摘要）并写 `file_object`（`saveAndFlush`，保证同一事务内后续 FK 可见）。
  - `export/ExportService.java`：`request`（`report:read`，冻结 `scope_json`：GLOBAL 或 personId）、`approve`/`reject`（`export:approve` + 禁自批）、`download`（`export:download`，非申请人且非全局下载 403；APPROVED 时惰性 `generate`）、`generate`（CSV：BOM/CRLF/转义，按 `scope_json` 追加 `scopeClause()`，ATTENDANCE 支持 `from/to`）、`catalog/mine/list/view`；审计 `export.request/approve/generate/download/fail`。
  - `export/ExportController.java`：`/api/v1/exports` 8 路由，每方法 `@PreAuthorize`。
  - 测试 `ExportTest` 6 例：目录与参数校验（DATA-13）、禁自批（I-07）、未批不可下载 + 签名 CSV（DATA-12）、SELF 范围只含本人行（TECH-11）、驳回需原因、仅申请人/全局下载者可取。
- **验证**：全量 `mvn -f apps/api/pom.xml -B verify` → 121 测试全绿；`node scripts/check-permissions.mjs` → 65 个一致（无新增权限码）。
- **缺陷与决策**：①`becomeMember` 创建的账号 scope=SELF，`requireGlobal` 接口不可用 → 申请/下载用 OFFICE 成员，自批判定改用 PRESIDENT 自请求；②`List.of(...)` 对 `department/grade` 为 null 的行抛 NPE → 改 `Arrays.asList`；③`fileService.storeGenerated` 的 JPA `save` 未 flush，随后 JDBC `update export_job set file_id=?` 触发 `fk_export_job_file` 违反 → 改 `saveAndFlush`；④本地无 POI，仅 CSV（Q-B4-14）；⑤惰性生成而非后台线程（Q-B4-13）。
- **遗留**：H2.4 评审确认 Q-B4-13/14；AT-12 前端 e2e 待前端批次；B4 全部交付后进入批次验收。
## 2026-11-29（B5 WP-26：权限回归与 AT 验收矩阵）

- **计划**：B5-plan v1.0——服务端权限基线回归 + AT-01..14 证据矩阵；浏览器 e2e 因 `apps/web` 只有健康检查页，登记 Q-B5-01 延后到前端批次，不伪造通过。
- **执行**：
  - `apps/api/src/test/java/cn/edu/scuec/icpc/lab/security/PermissionRegressionTest.java` 5 例：
    - `rolePermissionBaselineMatchesMatrix`：APPLICANT/MEMBER/TEAM_MEMBER/CAPTAIN/MENTOR/MINISTER/PRESIDENT/COUNCIL/ADVISOR/OFFICE/SYSADMIN 11 角色的 `GET /api/v1/auth/me` 权限集合按矩阵 §4 断言 mustHave + mustNotHave（覆盖 B4 新增 `contest:*`、`registration:*`、`result:*`、`export:*`、`report:*`）。
    - `memberCannotReachGlobalAdminEndpoints_AT11`：`/roles`、`/accounts`、`/exports/all`、导出审批均 403。
    - `captainAndCouncilCannotReadAdminResources_AT11`：队长/理事会读账号与角色 403。
    - `sysadminCannotApproveBusinessActions_ENG07`：SYSADMIN 对导出审批、申请审核、成绩发布均 403。
    - `unauthenticatedRequestsAreRejected_AT11`：未认证 401 且错误码 `UNAUTHENTICATED`。
  - `docs/plan/AT-MATRIX.md`：AT-01..14 逐条映射服务端测试方法与浏览器 e2e 状态；AT-05/09/14 标未启动（P1/WP-17）。
- **验证**：全量 `mvn -f apps/api/pom.xml -B verify` → **126 测试全绿**（121 + 5）；`node scripts/check-permissions.mjs` → 65 一致（未新增权限码）。
- **缺陷与决策**：①未认证响应码是 `UNAUTHENTICATED`（非 `UNAUTHORIZED`），按实际修正断言；②SYSADMIN 基线里写的是 `role:write`，实际权限码是 `role:assign`（枚举/shared/矩阵一致）→ 修正测试与 B5-plan 文本；③不新增权限码基线改用角色→码集合断言，避免与种子同源导致空转。
- **遗留**：H2.5 确认后 WP-26 转 `verified`；浏览器 e2e 全量待前端页面批次；WP-17（FR-15/16）需先走计划变更。
## 2026-11-29（B6 WP-17：新生培养 FR-15）

**计划**：按计划变更 01（`PLAN-CHANGE-01.md`）把 WP-P0-17 收敛为 FR-15，执行计划见 `B6-plan.md`（V9 五表、13 路由、BR-05/06/07 提示口径、6 个测试）。

**执行**：
- `V9__b6_newbie.sql`：`newbie_plan`、`newbie_session`、`newbie_attendance`、`newbie_feedback`、`newbie_summary`；约束名统一 `ck_newbie_*`/`uq_newbie_*`。
- `newbie/NewbieService.java`：计划 create/submit/approve（`plan:write`/`plan:approve`，通过写 `filed_at` 并通知审批人办理备案）、课程新增/修改（时间与时长校验、场次号唯一、课件存在性）、签到双模式（代录 `MANUAL` 可覆盖并写审计；本人签到 `SELF` 幂等）、反馈/总结（一课一人一次）、统计（次数/总时长/最短/最长/周数/材料缺失/反馈应有·已交·逾期/总结缺失 + `warnings`）。
- `newbie/NewbieController.java`：13 路由，全部 `@PreAuthorize`；权限复用 `plan:read/plan:write/plan:approve`，权限码仍 65。
- `NewbieTest` 6 例：审批权限与状态机、BR-06 三项分别统计、签到幂等与越权、BR-07 逾期判定、总结一次性与材料缺失、401/403。

**验证**：`mvn -f apps/api/pom.xml -B verify` → `Tests run: 132, Failures: 0, Errors: 0`，BUILD SUCCESS；`node scripts/check-permissions.mjs` → 65 个一致。

**缺陷与决策**：
- 500 根因：`person` 表姓名列是 `name`（不是 `display_name`），课程/签到视图 SQL 已按实际列名改正。
- 测试用例重复场次号误用新场次号（4），导致断言不成立；改为重复已存在场次号 2，符合唯一键语义。
- BR-05/06/07 一律只提示不阻断（红线 3），不引入定时调度器，逾期在读取时计算（Q-B6-02）。

**遗留**：Q-B6-01 备案载体与抄送部门名称；Q-B6-02 工作日未接校历；Q-B6-03 阈值提示口径待 H2.6。
## 2026-11-29（H2.6 确认：WP-P0-17 → verified）

- owner 人工确认 H2.6；PLAN → v1.16（WP-P0-17 `verified`，B6 关闭）；TRACEABILITY FR-15 → `verified`（AT-04 保持 `in_progress`，浏览器 e2e 待前端批次，遵循 Q-B5-01）。
- 结论：P0 全部 23 条 FR 服务端实现完成；剩余工作为前端页面批次 + AT 浏览器 e2e（`AT-MATRIX.md` 05/09/14 属 P1 尚未开始）。
## 2026-11-29（B7 WP-27：前端基座）

**计划**：`docs/plan/B7-plan.md` v1.0，WP-27 基座需要「登录 + 会话续期 + 权限导航」，不引入新依赖（离线环境）。

**执行**：
- `src/api.ts`：`api<T>()` 统一 Bearer、`credentials: "include"`、401 时 `/auth/refresh` 静默续期并重放一次；`ApiError{status,code}`。
- `src/auth.tsx`：AuthProvider 恢复会话（token 或 HttpOnly refresh cookie）、`login/logout/reload/can`。
- `src/components/Shell.tsx`：导航项声明权限，按 `me.permissions` 过滤；`src/App.tsx` hash 路由 + 越权访问回落首页。
- 页面：登录、首页（服务状态 + 动作可用性）、权限与角色（65 码授权表）、模块占位页（登记计划接口）。
- `styles.css`：Shell/表格/表单样式，窄屏折叠为单列。

**验证**：`tsc --noEmit` 通过；`vite build` 通过；未跑浏览器联调（Q-B7-01）。

**遗留**：WP-28/29/30 页面与 WP-31 Playwright。
## 2026-11-29（B7 WP-28：个人域页面）

**计划**：`docs/plan/B7-plan.md` WP-28，覆盖档案、学期注册、入会申请、审批待办、通知；权限以 `auth/me` 返回为准，页面级导航过滤，接口仍由服务端二次校验。

**执行**：
- `ProfilePage`：`GET /members/me`，只读展示基本信息、成员身份（生命周期中文映射）与在任职务。
- `RegistrationsPage`：`GET /org/semesters` → `GET /semester-registrations?semesterId=`，`POST` 注册、`POST /{id}/decline` 不注册。
- `ApplicationsPage`：`GET /applications/mine` 列表 + 新建草稿、提交、撤回、生效（`member:write`）；`application:review` 时展示 `GET /applications/pending` 并通过 `POST /{id}/review` 以 APPROVE/RETURN/REJECT 决定。申请人与审批人分离由服务端 `SELF_APPROVAL_DENIED` 保证。
- `ApprovalsPage`：`GET /approvals/todo` + `GET /approvals/{id}` 查看节点与决定；说明各业务决定入口。
- `NotificationsPage`：`GET /notifications`、`unread-count`、`/{id}/read`、`read-all`。
- 导航：新增 `profile`、`registrations`，修正 applications/approvals/notifications 的权限键与端点；`styles.css` 增加 select/textarea 样式。

**验证**：`tsc --noEmit` 通过；`vite build` 通过（255.42 kB / gzip 78.88 kB）。未做浏览器联调（Q-B7-01）。

**遗留**：WP-29 训练域、WP-30 竞赛与导出、WP-31 Playwright。
## 2026-11-29（B7 WP-28 审查通过 + WP-29 训练域页面）

**计划**：用户（m01226）「已经审查继续下一步」→ WP-P0-28 转 `verified`，进入 WP-P0-29。

**H2.7 回写**：PLAN → v1.19，WP-P0-27/28 `verified`。

**执行（WP-29）**：
- `TeamsPage`：`GET /teams`、`GET /teams/{id}/members`、`POST /teams`、加/移成员、`submit`、`approve`、`publish`；状态中文映射（DRAFT/SUBMITTED/CONFIRMED/PUBLISHED）。
- `TasksPage`：`GET /tasks?kind=`、`POST /tasks`（WEEKLY/PERSONAL/TEAM/NEWBIE/WINTER）、`POST /tasks/{id}/assign`、`GET /tasks/{id}/assignments`、`GET /tasks/completion-rate`（展示 waived/late 口径与「不适用」）、`POST /tasks/winter-template`（必须绑定 WINTER 计划）。
- `AttendancePage`：`GET/POST /attendance-sessions`、`GET/POST /attendance-sessions/{id}/records`（本人签到不带 personId，服务端识别 SELF；代录带 personId + source=MANUAL）、`close`、`summary`（出勤率/人工待确认提示）、`POST /attendance-records/{id}/amend`（原因必填）。

**验证**：`tsc --noEmit` 通过；`vite build` 通过（274.82 kB / gzip 82.69 kB）。未做浏览器联调（Q-B7-01）。

**遗留**：WP-30 竞赛与导出页面、WP-31 Playwright。
## 2026-11-29（B7 WP-30：竞赛、新生培养与导出页面）

- **计划**：用户（m01274）「已确认 下一步」→ WP-P0-29 转 `verified`（H2.8），进入 WP-P0-30。

**H2.8 回写**：PLAN → v1.20，WP-P0-29 `verified`、WP-P0-30 `review`。

**执行（WP-30）**：
- ContestsPage：赛事类型/列表/创建；个人或团队报名（团队按 teamId）；校内审核后显示「待外部确认」，收到回执再 external-confirm 才显示「已确认报名」（DOM-28）；报名统计按状态分列（DOM-36）；成绩录入、发布（result:verify）、修订版本展示、奖项统计（团队奖计 1 项、人员另计人次，DOM-34）。
- NewbiePage：培训计划创建/提交/批准；课程场次添加（默认 90 分钟）；本人签到、反馈提交；统计展示次数、总时长、单次区间、覆盖周数、材料缺失、反馈逾期，仅提示不阻断（BR-06/07）。
- ExportsPage：报表目录、导出申请（仅 CSV，Q-B4-14）、我的导出与下载、审批列表（驳回原因必填）；下载由服务端惰性生成并返回签名 URL（DATA-12/13）。

**验证**：cd apps/web; node node_modules/typescript/bin/tsc --noEmit 通过；
ode node_modules/vite/bin/vite.js build 通过（51 modules / 295.70 kB，gzip 86.93 kB）。

**遗留**：WP-31 Playwright e2e（AT-01..14，Q-B7-01 需联网安装）。

## 2026-11-29（B7 WP-31：Playwright 浏览器 e2e）

**计划**：按 `docs/plan/AT-MATRIX.md` 与 B7-plan WP-P0-31，为 AT-01..14 建浏览器端 e2e；P1/范围外用例显式 skip 并登记原因。对应条款：AT-01/02/03/04/06/07/08/10/11/12，NFR-02/03（越权拒绝）。

**执行**：
- 新增独立包 `e2e/`（`@playwright/test 1.56.1`，`npm install` 不能放进 `apps/web`，因为其依赖用 pnpm 的 `workspace:*` 协议会触发 EUNSUPPORTEDPROTOCOL）；`npx playwright install chromium` 装好 chromium-1194。
- `e2e/playwright.config.ts`：串行（workers=1）、baseURL `http://localhost:5173`，截图仅失败、trace 首重试。
- `e2e/tests/support/api.ts`：登录/建号/申请审批生效 bootstrap（等价的 `ApiTestSupport.becomeMember`）、建学期、UI 登录与导航辅助。
- 用例：`at-01`（入会申请全流程）、`at-02`（审批待办节点）、`at-03`（队伍 3 人提交→审批→确认）、`at-04`（新生培训计划/课程/签到/反馈/统计）、`at-06`（XCPC 报名快照不变）、`at-07`（暑训模板 12 训练/2 休息 + 周六下午活动，SUMMER 报名）、`at-08`（校内通过显示待外部确认，不冒充成功）、`at-10`（转入集训队后退出不足 15 个工作日被拒）、`at-11`（越权导航不可见、直连 hash 回落）、`at-12`（成绩导入修订留因 + 导出申请审批与 CSV 下载）；`at-p1-deferred` 对 AT-05/09/13/14 显式 skip。

**验证**：`cd e2e; node node_modules/@playwright/test/cli.js test --reporter=list` → **10 passed / 4 skipped**（34.7s）。服务端基线不受影响：全量 `mvn -f apps/api/pom.xml -B verify` 仍 132 测试全绿；`node scripts/check-permissions.mjs` 仍 65 一致。

**缺陷与决策**：
- 成员端无报名列表权限（`/contests/{id}/registrations` 需 `registration:review`），AT-08 改由主席视角验证，登记 Q-B7-06。
- 退出告知期只对 `TEAM_MEMBER` 生效（JOIN 生效后是 `LAB_MEMBER`），AT-10 先走「转入集训队」，登记 Q-B7-07。
- 队伍提交后状态是 `PENDING` 而非 `SUBMITTED`；AT-03 按实际状态断言。
- 无暑训日历页、无附件/目录页：AT-07 走接口级、AT-13 skip（Q-B7-04/05）。

**遗留**：AT-12 的「恢复备份」未实现（Q-B7-08）；Q-B7-01 Playwright 依赖需联网安装（本机已装，CI 需在流水线加 install 步骤）。
## 2026-11-30（H2.9：B7 前端批次评审确认）

**计划**：按 PLAN v1.21 门禁，对 WP-P0-30（竞赛/新生/导出页面）与 WP-P0-31（Playwright e2e）做人工评审并收口 B7；对应 NFR-02/03、DOM-28/34/36、DATA-12/13、TECH-11 与 AT-01..14。

**执行**：
- 新建 `docs/plan/REVIEW-B7.md`：14 条门禁逐条证据（前端基座、个人域/训练域/竞赛页面、e2e 包、AT-08 待外部确认、DOM-36 统计分列、DOM-34 奖项去重与人次、导出三权与审计、TECH-11 SQL 过滤、越权拒绝、权限码一致）。
- 基线复核：`mvn -f apps/api/pom.xml -B verify` → 132 测试全绿；`node scripts/check-permissions.mjs` → 65 一致；`tsc --noEmit` 与 `vite build` 通过（51 modules / 295.70 kB）；`cd e2e; node node_modules/@playwright/test/cli.js test` → 10 passed / 4 skipped。

**回写**：PLAN → v1.22（WP-P0-30/31 → `verified`，B7 关闭，当前阶段列明剩余缺口）；TRACEABILITY §13 标题与 e2e 行标注 H2.9 通过。

**决策**：B1/B2 的 H2.1/H2.2 门禁仍未人工确认，FR-01..07/09/29/37/38/40 与 WP-P0-06..14/24 保持 `implemented`/`review`，不随本次评审升级（评审记录末尾已声明）。

**遗留**：Q-B7-04/05/06/08（日历页、附件/目录页、成员报名状态、备份恢复）；P1/P2 未启动；CI 未接 e2e。

## 2026-11-30（B8 WP-32/33：管理域页面 + 逻辑备份与恢复前校验）

**计划**：按 owner「已确认下一步」补齐 P0 可演示收尾——管理域四类页面（组织、算法目录、题目与标签、账号/角色/规则/审计/备份）与 NFR-06 备份能力；不做覆盖式在线恢复（Q-B8-01），不做题目导入页（P1/FR-41，Q-B8-02）。

**执行**
1. 后端：`V10__b8_backup.sql`（`backup_snapshot`，状态/计数/外键约束与索引）；`system/BackupService.java`（50 表白名单 JSON 快照、SHA-256、`create`/`verify`/`list`、审计 `system.backup.create|verify`）；`system/BackupController.java`（`/api/v1/system/backups`，全部 `system:config`）。
2. 前端：`OrgPage`（部门/岗位/届次/学期 + 任职）、`CategoryPage`（三级树、父级仅 stage<3、停用/合并/前置留因）、`ProblemsPage`（分页检索、仅叶分类作主/次算法、标签 CRUD）、`AdminPage`（账号/角色/规则/审计/备份五页签）。
3. e2e：新增 `at-13-category-problem.spec.ts`（三级目录、第四级 400、成环 409、恰一主算法 400、题目落表）+ AT-12 备份段（SYSADMIN 生成 → 校验 → 断言 checks）；修正 `at-p1-deferred` 的 AT-13 命名（原误标附件上传）、`at-11` 断言（会员可见组织只读页但写接口 403）。

**验证**：`mvn -f apps/api/pom.xml -B verify` → **136 测试全绿**；`node scripts/check-permissions.mjs` → 65 一致；`tsc --noEmit` 通过；`vite build` 55 modules / 329.41 kB（gzip 94.23 kB）；`cd e2e; node node_modules/@playwright/test/cli.js test` → **12 通过 / 4 skip**。

**缺陷与决策**
- 白名单首版写了 `account`/`position`，实际表名 `user_account`/`org_position` → `Table not found`；已按真实表名并按外键依赖排序。
- 分类编码只允许字母/数字/下划线（`VALIDATION_ERROR`），e2e 编码改为 `E2EGRAPH<ts>` 形式。
- `selectOption` 不接受正则 label → 改为按 `id` 选项值选择。
- 备份接口在旧进程上 404 → 重启后端加载 V10 后 200；e2e 前需确认后端已含本次迁移。

**遗留**：Q-B8-01（覆盖式恢复 runbook，H5 前演练）、Q-B8-02（题目导入 P1）、Q-B7-04/05/06 仍开放；B1/B2 门禁 H2.1/H2.2 待确认。

## 2026-11-30（H2.10 确认：B8 关闭，P0 结束）

- owner 确认 H2.10：WP-P0-32（管理域页面）、WP-P0-33（逻辑备份与恢复前校验）→ `verified`；NFR-06 → `verified`；PLAN → v1.24，B8 关闭、**P0 阶段（23 条 P0 FR）全部关闭**。
- 证据基线：后端 136 测试、65 权限码、`tsc --noEmit`、`vite build`（55 modules / 329.41 kB）、e2e 12 通过 / 4 skip。
- 下一步：启动 P1，首批「题库与检索」（FR-39/41/42/43/44），计划见 `docs/plan/P1-plan.md`。
## 2026-11-30（P1-1 题库与检索：状态机、导入导出、检索视图、统计与路线）

**计划**：按 docs/plan/P1-plan.md v1.0 拆 WP-P1-01..06，先状态机与版本（FR-42）再导入导出（FR-41）、检索视图（FR-44）、统计（FR-43）、路线（FR-39），最后前端与 e2e。

**执行**
- V11__p1_problem.sql：problem 增审核/版本/题解列；新建 problem_version、problem_view；重建 ck_import_kind 纳入 PROBLEM。
- ProblemService：submit/review/versions/recordVersion、search/savedViews/saveView/deleteView、stats/personStats、exportCsv；ProblemController 增 submit/review/versions/search/views/stats/stats-persons/export.csv；CategoryService.route + GET /algorithm-categories/{id}/route。
- ProblemImportHandler 接入 ImportService（预检/幂等/错误行）。
- 前端 ProblemsPage 重写（检索、视图、审核、统计下钻、题解链接）、CategoryPage 增学习路线面板。
- e2e 新增 p1-problem-library.spec.ts（FR-42 独立审核、FR-44 检索+视图+FR-43 未评估+FR-39 路线）。

- **验证**：mvn -f apps/api/pom.xml -B verify → 155 测试全绿；check-permissions → 65；`tsc --noEmit`、`vite build`（55 modules / 337.40 kB，gzip 96.06 kB）通过；e2e 全量 14 通过 / 4 skip。

**缺陷与决策**
- 迁移漏了 problem.solution_url 列导致录入 500 → V11 补列（迁移文件可改，因尚未发布）。
- CategoryTest 与 CategoryRouteTest 同 JVM 共享 H2，固定分类名「目标分类」撞 CATEGORY_NAME_EXISTS → 测试分类名加随机后缀、断言用 startsWith。
- 统计 SQL 里 unknown 是 H2 保留字 → 别名改 unlabeled；无训练数据时覆盖率为 null，前端显示「未评估」。
- at-13 因页面新增「组合检索」出现两个同 placeholder 输入框 → locator 限定到「新增题目」卡片；录入成功文案改为「题目已创建（草稿，待独立审核）。」。
- 读者侧检索与导出统一以 
eview_status='APPROVED' 为闸门；编辑者可见全部（FR-42 未审核不进正式题单）。

**遗留**：Q-P1-04（题解仅链接，题解表属 FR-08）、Q-P1-05（题目导出未并入 export_job）、Q-P1-06（导入模板不含标签/次算法）；H2.11 评审待 owner 确认。
## 2026-11-30（H2.11 确认：P1-1 关闭，P1-2 启动）

- owner 确认 H2.11：WP-P1-01..06（题目状态机/版本、导入导出、检索与保存视图、统计下钻、学习路线、前端题库页与 e2e）→ `verified`，P1-1「题库与检索」（FR-39/41/42/43/44）关闭。
- PLAN → v1.26：P1-1 六行 `verified`；当前阶段改为 P1-2「培养与考核」（FR-13/14/16/17）。
- TRACEABILITY：FR-39/41/42/43/44 行尾 `implemented` → `verified`；§15 标题标注 H2.11 已确认、BATCH P1-1 关闭。
- P1-plan → v1.2：P1-1 交付记录保留，P1-2 计划见 `docs/plan/P1-2-plan.md`。
- 证据基线：后端 155 测试、权限码 65、e2e 14 通过 / 4 skip、`tsc --noEmit` + `vite build` 通过。

## 2026-11-30（P1-2 培养与考核：能力测评、考核运行、师徒互选与新生档案）

**计划**：`docs/plan/P1-2-plan.md` v1.0（WP-P1-07..11）；红线：阈值只提示、正式考核须确认、历史不可改写、权限服务端、不新增权限码。

**执行**：
- 迁移 `V12__p1_assessment.sql`（12 表：ability_assessment/score、assessment_rule/run/result、newbie_evaluation/selection(_entry)、mentor_group/assignment/log、development_record）。
- `ability/AbilityService`：维度=顶层算法分类；题目按主算法与子分类归属、比赛取 PUBLISHED 最佳名次；AUTO `min(100, 20*sqrt(题数)) + (名次≤3 ? 10 : 0)`，人工分优先（MIXED）；无数据为 null 并提示；确认冻结（二次确认/改分 409）。
- `review/AssessmentService`：规则 JSON（weights 和=1、thresholds 递减、observingBelow）校验；发布后只读，改则新版本；运行按月/学期生成结果（任务完成、出勤率、比赛积分 10/8/6），阈值分级并给建议文本；确认后 409。
- `mentorship/MentorshipService`：拔高容量 3（第 4 名 409 `MENTOR_CAPACITY_EXCEEDED`，AT-05）、普及 5–7 仅 warnings；双向选择 ACCEPT→CONFIRM 再次校验；指导记录仅 CONFIRMED 后可写、只追加。
- `newbie/NewbieProfileService`：潜力评价（HIGH/NORMAL/LOW，一人一学期一条）、内部选拔（录入名次/分数，确认时按 `AUTO_SELECT=15` 推荐）、非竞赛发展记录。
- 前端：`AbilityPage`（能力维度表 + 人工分 + 确认）、`AssessmentPage`（规则/发布/运行/确认/结果）、`MentorshipPage`（分组 warnings/邀请/确认/记录）、`NewbieProfilePage`（评价/选拔/发展记录）；Shell 导航 + App 路由接入。

**验证**：`mvn -f apps/api/pom.xml -B verify` → 171 测试全绿；e2e 全量 18 passed / 4 skipped；`check-permissions` 65 一致；`tsc --noEmit` 通过、`vite build` 59 modules / 370.20 kB。

**缺陷与决策**：①`GET /ability/me` 首次 500（termId 必填）→ `@RequestParam(required=false)`；无 membership 的账号 400 → `latestTerm()` 回退最近学期；②`membership` 无 term_id 列导致考核成员查询 500 → 改按 `active_key is not null`；③文档中残留 366 处行尾 `r`（早前 here-string 转义事故）已批量清除；④Q-P1-2-01..06 待 H2.12 确认。

**遗留**：能力雷达 SVG 多边形；H2.12 评审；P1-3 报名与备战（FR-25/27/28）、P1-4 团队与资料（FR-08/20/22）。
## 2026-11-30（P1-3：报名补正、内部排序、赛站名额与备战）

- 计划：`docs/plan/P1-3-plan.md` v1.0（FR-25/27/28；Q-P1-3-01..04；不新增权限码）。
- 回写：PLAN 新增 `### 2.2 P1-3 WP`（WP-P1-12..14）→ v1.29；TRACEABILITY FR-25/27/28 行 → implemented、AT-09 → verified、新增 §17；AT-MATRIX AT-09 行更新。
- 执行：
  - `V13__p1_season.sql` 8 表（补正留史、排序与条目、赛站名额、备战、模拟赛、赛站资料、赛后总结）。
  - `contest/ContestService.supplement/revisions`（reason 必填、版本 +1、状态回 SUBMITTED、通知审核人）。
  - `season/SeasonService` + `SeasonController`（12 路由）：排序人工登记并确认冻结；名额分配超额 409；备战列表按近 7 天模拟赛生成「少于建议的每周 3 次」提示；资料/总结归档。
  - 前端 `SeasonPage.tsx`（排序/名额/备战/资料/总结）、`ContestsPage` 增加「补正重提」；导航新增「赛季备战」。
  - `SeasonTest` 5 例、`e2e/tests/p1-season.spec.ts` 2 例。
- 验证：`mvn -f apps/api/pom.xml -B verify` → 176 测试全绿；`node scripts/check-permissions.mjs` → 65；`tsc --noEmit` + `vite build` → 60 modules / 379.22 kB（gzip 104.86 kB）；e2e 全量 20 passed / 4 skipped。
- 缺陷与决策：①排序与名额自动计算受 Q-08 阻塞，全部人工登记，确认后冻结；②模拟赛不足仅 warnings（红线 3）；③补正不限次数但必须填原因。
- 遗留：Q-P1-3-01..04 待 owner 确认；P1-4（FR-08/20/22）与 P2（FR-31..36）未启动。

## 2026-11-30（P1-4 题单与团队协作：FR-08 / FR-20 / FR-22）

**计划**：`docs/plan/P1-4-plan.md` v1.0——题单发布冻结与按对象分配、团队知识点分工与能力报告、模拟赛阵容/清单/会议/复盘，阈值类（每周 3 次模拟赛）只提示。

**执行**：
- `V14__p1_teamwork.sql`：`problem_set`/`problem_set_item`/`problem_set_assignment`/`problem_set_version`/`team_division`；`team_mock` 增 `meeting_note`/`analysis_note`/`checklist_json`/`formation_snapshot`/`full_match`。
- `problemset/ProblemSetService|Controller`（9 路由，`problem:read|write`）；`teamwork/TeamWorkService|Controller`（6 路由，`team:read|manage`、`contest:read|write`）。
- 前端：`ProblemSetsPage.tsx`、`TeamWorkPage.tsx`；Shell 导航 + App 路由。

**验证**：`mvn -f apps/api/pom.xml -B verify` → 180 测试全绿；`e2e` 全量 22 通过 / 4 skip（新增 `p1-teamwork.spec.ts` 2 例，覆盖 3 人队规则与题单可见性）；`tsc --noEmit` + `vite build`（62 modules / 391.83 kB gzip 107.29 kB）；`check-permissions` 65。

**缺陷与决策**：
- 题单 `mine` 需要「已发布 + 分配给本人/本队」，PERSON 与 TEAM 两条路径都在 SQL 层过滤。
- 团队报告按 `task_assignment(PERSON)` + `task_completion.counted` 统计，未设任务时完成率为 null 并给出提示。
- 模拟赛阵容与当前 roster 不一致、清单含未勾选项、`full_match=false` 只进 warnings，不阻断保存。
- 建队 API 需 `seasonTermId` + `captainPersonId`，e2e 与单测均按真实契约补齐；`algorithm-categories` 返回扁平列表（`parentId` 为 null 时字段被 Jackson 省略），前端不再按 `parentId` 过滤根节点。

**遗留**：Q-P1-4-01 题解仍为链接；Q-P1-4-02 GROUP 分配未校验小组存在性；Q-P1-4-03 提示强度待 H2.13。
## 2026-11-30（P2 扩展域：FR-31..36）

- 计划：`docs/plan/P2-plan.md` v1.0（六域范围、V15 数据模型、接口与权限、错误码、Q-P2-01..04）。
- 回写：PLAN v1.31（新增 `### 2.4 P2 WP`，WP-P2-01..07 → `review`）、TRACEABILITY §1 FR-31..36 → `implemented` + §19 对照、AT-MATRIX v1.5（e2e 27 通过 4 skip）。
- 执行：`V15__p2_governance.sql`（14 表）；`finance/`（>500 双审批、禁自批、公示与汇总）、`asset/`（台账/维护/盘点盘亏退役）、`activity/`（校方批准门禁）、`governance/`（会议/换届/一人一票/结果）、`mbti/`（自愿与可见范围）、`recommendation/`（薄弱项解释与 HIDE/PIN）；六个前端页面与导航。
- 验证：后端 188 测试全绿（`FinanceTest` 3、`P2Test` 5）；`check-permissions.mjs` 65；`tsc --noEmit` + `vite build`（67 modules / 417.40 kB gzip 112.59 kB）；e2e `p2-governance.spec.ts` 5 例通过，全量 27 通过 4 skip。
- 缺陷与决策：①`asset.value` 触发 H2 保留字 → 列名改 `asset_value`（Java record 仍 `value`）；②H2 不支持 `on conflict do update` → MBTI/盘点行/选举结果三处 upsert 改为「先 update，0 行再 insert」；③财务创建走 `profile:read:self`、返回视图用无权限的 `load()`，避免内部调用 `get()` 造成 403；④换届 `elections/candidates` 拆 `load*` 私有方法，修复投票 403；⑤OFFICE 种子补 `member:write`（办公室承担财务/资产/活动/会议）。
- 遗留：P2 待 owner 复核（H2.13）；导入页（Q-B8-02）、附件页（Q-B7-05）、CI 接 e2e（Q-B7-01）。

## 2026-11-30（P0 缺口页面与 CI e2e 收尾）

**计划**：按 owner 授权（m03028）与 PLAN v1.31「未完成②④」，补齐暑训日历页、附件页、导入页、成员端我的报名，并把 Playwright 接入 CI。

**执行**
- `apps/web/src/upload.ts`：multipart `upload()`（不能走 `api()`）、`downloadBlob()`、`saveBlob()`、`SessionStorage` 取 token。
- `SummerPage.tsx`：学期下拉 + 生成模板（BR-14）+ 按日查看/变更（必填原因）+ 公示。
- `AttachmentsPage.tsx`：上传后展示 sha256、大小、可见性、签名下载链接。
- `ImportPage.tsx`：MEMBER/ATTENDANCE/RESULT/PROBLEM 预检 → 错误行 → `errors.csv` 下载 → 入账。
- `ContestsPage.tsx`：「我的报名」（`GET /registrations/mine` 的 `items`），注明校内审核 ≠ 主办方确认。
- `Shell.tsx`/`App.tsx`：三条导航与路由、占位排除集合。
- `.github/workflows/e2e.yml`：pnpm + Temurin 21 + 后台 API/Vite + `npm ci` + chromium + 全量 e2e + 失败产物。
- `e2e/tests/p0-gap-pages.spec.ts`：4 例（暑训页、附件、导入、我的报名）。

**验证**
- `tsc --noEmit` 通过；`vite build` 71 modules / 431.89 kB（gzip 116.33 kB）。
- e2e 全量 31 通过 / 4 skip（39.0s）；新 spec 4/4。
- 后端未改动：全量 188 测试仍绿；`node scripts/check-permissions.mjs` → 65。

**缺陷与决策**
- 白屏根因：`GET /registrations/mine` 返回 `PageResponse` 而非数组，`myRegs.map` 抛错被 React 吞掉 → 改按 `items` 读取；e2e 第 4 例防回归。
- 导入预检必须六列齐全（后端 `MemberImportHandler.requiredColumns`），测试 CSV 首次缺列 400 `IMPORT_HEADER_MISSING` → 补齐列。
- 导航文案是「竞赛与报名」而非「竞赛与成绩」；标题匹配需 `exact: true` 避免 h1/h2 冲突。

**遗留**：B1/B2 的 H2.1/H2.2 仍待人工确认（17 条 FR 保持 `implemented`）；P2 待 H2.13；H3 回归与发布准备（runbook/恢复演练/操作手册）。

## 2026-11-30（H3/H5 发布准备：部署/备份恢复/操作手册/发布检查单）

**计划**：PLAN v1.32 的「H3 回归与发布准备」三步——部署 runbook、恢复演练方案、操作手册；同时为 B1/B2 门禁准备人工评审包（不代签）。

**执行**
- `docs/ops/DEPLOY.md`：组件与环境变量、首次部署（建库/构建/启动/Nginx）、升级与回滚（Flyway 只前滚）、运行检查表、最小权限 SQL、安全基线、排障表、H5 门禁。
- `docs/ops/BACKUP-RESTORE.md`：应用级快照接口与 JSON 结构、每日 `pg_dump` + 附件打包、恢复演练（临时库、抽样 SQL、冒烟）、停机恢复流程与禁止项、代码对应。
- `docs/ops/MANUAL.md`：11 角色权限表、各业务域操作步骤（入会/注册/队伍/任务/考勤/新生/暑训/竞赛/成绩/导出导入/管理域）、常见问题、AT-01..14 入口映射。
- `docs/plan/RELEASE-CHECKLIST.md`：九节门禁（构建/迁移/验收/安全/备份/文档/运维/发布动作/已知限制），逐条标注已完成与待办。
- `docs/plan/REVIEW-B1B2.md`：B1/B2 门禁证据包（测试方法名逐条引用）、已知偏差、签字栏；明确「不代签、状态不改」。

**验证**
- 文档不触碰代码：后端 188 测试、e2e 31 通过 4 skip、权限码 65 的既有结论继续有效。
- 检查单中「真实 PostgreSQL 迁移」「恢复演练」「CI 实跑」「生产环境变量/TLS 评审」标记为待办，未伪称完成。

**缺陷与决策**
- 发布门禁无法本地闭环的两项（PG 实库迁移、恢复演练）明确登记为试运行环境待办，而不是以 H2 内存库结果充当生产验证。
- B1/B2 门禁：owner 的自主推进授权不延伸到「代签人工评审」，故只提交证据包。

**遗留**：PG 试运行迁移与恢复演练、GitHub Actions 首跑结果确认、H2.1/H2.2 签字、H2.13 复核。

## 2026-11-30（真 PostgreSQL 验证与恢复演练）

- 计划：把发布门禁里「真实 PostgreSQL 迁移」「同构恢复演练」两项在本地闭环，避免 H2 隐式转换掩盖跨库缺陷。
- 执行：Docker 29.8.0 启 `postgres:16`（`icpc-pg`，55432）；API 用 PG 数据源启动（`SPRING_DATASOURCE_DRIVER_CLASS_NAME=org.postgresql.Driver` 覆盖 dev 默认 H2 驱动）；Flyway 应用 V1..V15；全量 e2e；应用级备份 + 校验；`pg_dump -Fc` → `icpc_lab_restore` → `pg_restore` → 行数与触发器核对。
- 验证：`mvn verify` 188 全绿；e2e 31 通过 4 skip；备份 19857 行 / 50 表 `verify` 通过（8 项检查）；恢复库 person/user_account/membership/contest_registration/audit_log 行数一致、`audit_log` 触发器保留、`flyway_schema_history` 停在 `15|p2 governance`。
- 缺陷与决策：
  1. `membership.active_key` 是 `uuid`，实体字段却是 `String` → PG 报 `operator does not exist: uuid = character varying`（H2 隐式转换未暴露）。改 `Membership.activeKey`、`MembershipRepository.findByActiveKey` 及相关调用为 `UUID`，保持 NOT NULL 语义不变。
  2. JdbcTemplate 直接绑定 `Instant` 在 PG 驱动不被接受 → 统一 `java.sql.Timestamp.from(...)`（`TeamWorkService.createMock`、`NewbieService.addSession`）。
  3. PG 对 `timestamptz` 返回 `java.sql.Timestamp`，原 `(OffsetDateTime) row.get(...)` 强转 500 → `ProblemSetService` 增加 `toInstant`/`toOffsetDateTime` 兼容辅助。
  4. 备份快照在真实数据量下超过附件上限 → `FileService.storeGenerated` 的生成文件上限与上传上限分离（256MB），上传仍按原限制。
- 遗留：CI 两条流水线需 push 后实跑确认；生产环境变量/TLS 评审与备份异地留存仍待 owner；P2 复核（H2.13）与 B1/B2 签字未变。
