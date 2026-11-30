# B7 前端批次计划：页面基座与 P0 页面（AT 浏览器 e2e 前置）

- 版本：1.0（2026-11-29）
- 前置：P0 全部 23 条 FR 服务端完成（B6 已 verified）；`apps/web` 仍只有健康检查页
- 目标：补齐浏览器端页面，使 `AT-MATRIX.md` 中 01..14 具备真实页面路径，再以 Playwright 逐条落地
- 约束：不新增后端权限码；页面只做展示与调用既有 API；阈值类规则仍由服务端提示；导出、审批等动作必须走既有接口

## 1. 工作包

| WP | 范围 | 验收 |
| --- | --- | --- |
| WP-P0-27 | 前端基座：API 客户端（Bearer + 401 静默 refresh）、AuthProvider、登录页、Shell（按权限过滤导航）、hash 路由、错误/加载态、权限门禁组件 | `pnpm -C apps/web build` 通过；登录成功进入 Shell；无权限的导航不出现 |
| WP-P0-28 | 个人域页面：我的档案、学期注册、入会申请（提交/退回重提）、审批待办、通知 | AT-01/AT-02/AT-10 有页面路径 |
| WP-P0-29 | 训练域页面：队伍、训练计划、任务与完成率、考勤（本人签到/代录）、寒假任务 | AT-03/AT-04（寒假）有页面路径 |
| WP-P0-30 | 竞赛与导出页面：赛事列表与报名、审核、成绩与奖项、新生培养、导出中心（申请→审批→下载） | AT-06/AT-07/AT-08/AT-12 有页面路径 |
| WP-P0-31 | Playwright e2e：`e2e/at-01..14.spec.ts`（按 `AT-MATRIX.md` 逐条），CI 运行；本机无依赖时 `test:e2e` 跳过 | `AT-MATRIX.md` 对应行改 `verified` |

## 2. 技术与约定

- 不引入路由/状态库（离线环境无新增依赖）：hash 路由 + React Context；样式复用 `styles.css`，新样式按页面段落追加。
- 访问令牌存 `sessionStorage`（刷新页面用 `/auth/refresh` 的 HttpOnly Cookie 静默续期）；`fetch` 一律 `credentials: "include"`。
- 导航项声明 `permission`，Shell 依 `me.permissions` 过滤；页面内动作按钮同理，服务端仍二次校验（前端不代替鉴权）。
- 错误展示统一 `{code, message}`；409 冲突显示业务码，不吞错。
- 数字口径：报名统计按状态分列（DOM-36）、奖项团队计 1 项（DOM-34）、成绩修订显示前后值（DOM-14）。

## 3. 待确认（不阻断）

- Q-B7-01：Playwright 与浏览器二进制需联网安装，本地未装；e2e 在 CI（GitHub Actions）安装并运行，本地 `test:e2e` 检测缺依赖时跳过。
- Q-B7-02：页面视觉规范（配色、密度）以现有 `styles.css` 为基础，未做设计稿评审；如需 UI 评审另立事项。
- Q-B7-03：前端不缓存业务数据，刷新即回源；离线草稿不做。
## 4. 交付记录

- 2026-11-29 WP-P0-27：`api.ts`、`auth.tsx`、`Shell.tsx`、`LoginPage/HomePage/PermissionsPage/ModulePlaceholder`、hash 路由；`tsc --noEmit` 与 `vite build` 通过；→ `review`。
- 2026-11-29 WP-P0-28：`ProfilePage`、`RegistrationsPage`、`ApplicationsPage`（草稿/提交/撤回/审批/生效）、`ApprovalsPage`、`NotificationsPage`；导航权限键修正；`tsc --noEmit` 与 `vite build` 通过；→ `review`（H2.7 审查通过，`verified`）。
- 2026-11-29 WP-P0-29：`TeamsPage`、`TasksPage`、`AttendancePage`（含寒假模板与考勤修订）；`tsc --noEmit` 与 `vite build` 通过；→ `review`。
**4.1 WP-P0-30 交付明细（2026-11-29）**

- ContestsPage.tsx：GET /contest-types、GET /contests、POST /contests（contest:write）、POST /contests/{id}/registrations（个人自报；团队需 teamId）、GET /contests/{id}/registrations + GET /contests/{id}/registration-stats（registration:review，按状态分列 DOM-36）、POST /registrations/{id}/review（APPROVE→待外部确认）、POST /registrations/{id}/external-confirm（confirmed=true 才显示已确认 DOM-28）、成绩列表/录入（result:write）、POST /contests/{id}/results/publish（result:verify）、GET /contests/{id}/results/awards（团队奖计 1 项 + 人次 DOM-34）。
- NewbiePage.tsx：GET /org/terms、GET/POST /newbie-plans、submit、approve、GET/POST /newbie-plans/{id}/sessions、POST /newbie-sessions/{id}/attendance/self、POST /newbie-sessions/{id}/feedback、GET /newbie-plans/{id}/stats（次数/总时长/单次区间/周数/材料/反馈逾期分列，符合 BR-06 不折算学时）。
- ExportsPage.tsx：GET /exports/catalog、POST /exports（filtersJson 可空）、GET /exports、GET /exports/all?status=PENDING（export:approve）、POST /exports/{id}/approve|reject（驳回原因必填）、GET /exports/{id}/download（服务端惰性生成后返回签名 URL，DATA-12）。
- 路由与导航：Shell.tsx 的 contests/
ewbie/exports 三项接入真实页面，App.tsx 挂载并从占位集合移除。
- 验证：tsc --noEmit 通过；vite build 通过（51 modules，295.70 kB / gzip 86.93 kB）。未做浏览器联调（Q-B7-01）。r

**4.2 WP-P0-31 交付明细（2026-11-29）**

- 包：`e2e/`（独立 npm 包，`package.json` 仅 `@playwright/test`），不进入 `apps/web`，避免 pnpm `workspace:*` 与 npm 的协议冲突。
- 配置：`playwright.config.ts`（串行、baseURL 5173、失败截图、trace 首重试）；辅助 `tests/support/api.ts`（账号/审批 bootstrap、UI 登录、导航）。
- 用例与 AT 映射：AT-01 `at-01-membership-application`、AT-02 `at-02-approval-todo`、AT-03 `at-03-team`、AT-04 `at-04-newbie`、AT-06 `at-06-lineup-snapshot`、AT-07 `at-07-summer-calendar`、AT-08 `at-08-external-confirm`、AT-10 `at-10-exit-notice`、AT-11 `at-11-permission`、AT-12 `at-12-export-audit`；AT-05/09/13/14 在 `at-p1-deferred` 中 skip。
- 结果：10 passed / 4 skipped（34.7s）；细节与缺口见 `docs/plan/AT-MATRIX.md` v1.1（Q-B7-04..08）。
- 运行：后端 `mvn -f apps/api/pom.xml -B spring-boot:run`（H2 内存库）+ 前端 `node node_modules/vite/bin/vite.js --port 5173 --strictPort`，然后 `cd e2e; node node_modules/@playwright/test/cli.js test`。