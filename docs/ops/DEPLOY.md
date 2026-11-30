# 部署手册（单机部署，H3/H5 门禁依据）

> 适用版本：0.1.0（master `095b12e` 起）。范围为「一台 Linux 主机 + 一个 PostgreSQL 实例 + 一个反向代理」的单机部署；不做多活/容器编排（红线：不引入微服务）。
> 本文件与 `docs/ops/BACKUP-RESTORE.md`、`docs/ops/MANUAL.md`、`docs/plan/RELEASE-CHECKLIST.md` 一起构成发布阶段的交付物。

## 1. 组件

| 组件 | 形态 | 说明 |
|---|---|---|
| 后端 | Spring Boot 3.5 可执行 jar（`apps/api`） | Java 21+（本仓 CI 用 Temurin 21；本地验证过 JDK 25） |
| 前端 | Vite 构建的静态文件（`apps/web/dist`） | 由 Nginx 托管，`/api` 反代到后端 |
| 数据库 | PostgreSQL 15+ | Flyway 迁移 V1..V15（含 `V2__audit_append_only.sql` 触发器） |
| 反向代理 | Nginx | TLS 终止、静态资源、`/api` 与 `/actuator/health` 代理 |

## 2. 环境变量（生产必填）

| 变量 | 必填 | 示例 | 说明 |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | 是 | `prod` | 加载 `application-prod.yml` |
| `DB_URL` | 是 | `jdbc:postgresql://db:5432/icpc_lab` | 生产不得使用 H2 |
| `DB_USERNAME` / `DB_PASSWORD` | 是 | `icpc` / 强口令 | 最小权限账号（仅业务 schema） |
| `APP_JWT_SECRET` | 是 | 32 字节以上随机串 | 缺失即启动失败（fail fast） |
| `BOOTSTRAP_ADMIN_PASSWORD` | 是 | 强口令 | 首启种子用；首启后建议轮换 |
| `BOOTSTRAP_ADMIN_USERNAME` | 否 | `admin` | 缺省 `admin` |
| `APP_VERSION` | 否 | `0.1.0` | 出现在 `/actuator/health` 与审计 |

前端构建时无密钥；所有鉴权在服务端（红线：权限只能服务端校验）。

## 3. 首次部署

```bash
# 1) 数据库与账号
createuser icpc -P
createdb -O icpc icpc_lab
psql -d icpc_lab -f ops/sql/least-privilege.sql   # 见第 6 节
```

```bash
# 2) 构建
mvn -f apps/api/pom.xml -B -ntp clean package -DskipTests
pnpm install --frozen-lockfile
pnpm -C apps/web build          # 产物 apps/web/dist
```

```bash
# 3) 启动后端（示例：systemd 单元）
APP_JWT_SECRET=... DB_URL=... DB_PASSWORD=... \
  java -jar apps/api/target/icpc-lab-api-0.1.0.jar
curl -fsS http://127.0.0.1:8080/actuator/health
```

```nginx
# 4) Nginx
server {
  listen 443 ssl;
  server_name lab.example.edu.cn;
  root /srv/icpc/web;            # apps/web/dist 的内容
  location / { try_files $uri /index.html; }
  location /api/ { proxy_pass http://127.0.0.1:8080; }
  location /actuator/health { proxy_pass http://127.0.0.1:8080; }
}
```

首启后 Flyway 自动应用 V1..V15；日志应出现 `Successfully applied 15 migrations` 与 `Started LabApplication`。种子只在空库执行一次（`seed_run` 记录），重复启动为幂等更新（`SeedIdempotencyTest` 覆盖）。

## 4. 升级部署

1. 备份：调用 `POST /api/v1/system/backups`（SYSADMIN）或执行 `pg_dump`（见备份手册）。
2. 停旧进程 → 放新 jar → 启动；Flyway 校验版本：已应用迁移不可回改（红线：历史不可改写）。
3. 健康检查：`/actuator/health` 为 `UP`；抽查 `/api/v1/auth/me`、`/api/v1/contests`、`/api/v1/exports/catalog`。
4. 前端：替换 `dist` 静态文件即可（不缓存 HTML，见 `nginx` 配置 `expires`）。

**回滚**：应用回滚到上一 jar；数据库不回滚迁移（Flyway 只前滚）。若新版本引入破坏性变更，按备份手册的「恢复」流程在停机窗口内执行。

## 5. 运行检查

| 项 | 命令/路径 | 期望 |
|---|---|---|
| 健康 | `GET /actuator/health` | `{"status":"UP"}` |
| 迁移版本 | 启动日志 / `flyway_schema_history` | 最高 `15` |
| 种子幂等 | 二次启动日志 | `inserted=0`，仅 upsert 计数 |
| 权限一致性 | `node scripts/check-permissions.mjs` | `65 个一致` |
| 审计只增 | `audit_log` 无 UPDATE/DELETE 触发器例外 | PG 触发器 `V2` 生效 |
| 附件目录 | `APP_FILE_STORAGE`（缺省 `apps/api/.data`） | 挂载持久卷、权限 700 |

## 6. 数据库最小权限（示例）

```sql
-- 业务账号只给 DML，不给 DDL；迁移用单独账号执行
grant connect on database icpc_lab to icpc;
grant usage on schema public to icpc;
grant select, insert, update, delete on all tables in schema public to icpc;
grant usage, select on all sequences in schema public to icpc;
alter default privileges in schema public grant select, insert, update, delete on tables to icpc;
```

`audit_log` 建议额外只授予 `select, insert`（触发器已阻止改删）。

## 7. 安全基线

- 全站 HTTPS，`COOKIE_SECURE=true`（prod 配置已强制）。
- refresh token 仅 HttpOnly Cookie，单次轮换；JWT 15 分钟（`AuthFlowTest` 覆盖）。
- 错误响应只含 `code/message/requestId`，不含堆栈（`GlobalExceptionHandler`）。
- 导出单独授权（`export:request/approve/download`）且每次下载写审计；SYSADMIN 不得审批业务（`ENG-07`）。
- 备份文件为 `INTERNAL` 可见性，只能由 SYSADMIN 生成/校验，下载走签名地址。

## 8. 故障排查

| 现象 | 排查 |
|---|---|
| 启动失败，提示 jwt-secret 缺失 | 未设置 `APP_JWT_SECRET`（预期 fail fast） |
| 启动失败，Flyway validate 失败 | 有人手改过已应用迁移；禁止回改，必须新增 V{n} |
| 500 且日志为 FK/约束冲突 | 看 `requestId`，在 `audit_log` / 应用日志中定位；多为漏写必填列或并发重复提交 |
| 登录 401 但密码正确 | 账号被停用（`token_version` 递增即时失效）或锁定（`failed_attempts`） |
| 页面空白的旧缓存 | 前端 hash 路由 + 静态资源指纹；强制刷新或检查 Nginx 缓存头 |

## 9. 发布门禁（H5）

- 备份生成 + 校验通过（`BackupTest` + 实操）。
- 恢复演练一次（见备份手册，记录耗时与校验结果）。
- 权限 65 码一致、e2e 31 通过、`mvn verify` 188 通过。
- 操作手册（`docs/ops/MANUAL.md`）已随版本发布。