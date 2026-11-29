# H2.3 评审记录：B3 队伍 / 任务 / 考勤（PR #8）

- 评审对象：master `a10676f`（PR #8 合并提交，含 `2b4d669` 队伍、`1d9622c` 任务+寒假、`8ccc377` 考勤、`9d385d0` 文档回写）
- 评审人：Wu Xiaozhan（仓库 owner，issue #7 请求的 collaborator 权限申请人）
- 评审日期：2026-11-29
- 基线验证：`mvn -f apps/api/pom.xml -B verify` → BUILD SUCCESS，Tests run: 92, Failures: 0, Errors: 0
- 依据：PLAN v1.6 门禁「H2.3 批评审确认 B3 后开 B4」；`docs/00-开发边界约束.md` BR-13/BR-14、DOM-15、DOM-16、DOM-33、AT-06

## 结论

| 评审要点 | 结论 | 证据 |
| --- | --- | --- |
| ① 调队后人数不符 → 回 DRAFT 重新确认 | 通过 | `team/TeamService.java:355-372` `reopenIfSizeBroken`：`CONFIRMED` 且当前人数 ≠ 规则值时回 `DRAFT` 并写 `team.reopen` 审计；`TeamTest.memberAdjustmentEndsOldRowAndKeepsHistory_DOM15` 断言返回 `DRAFT` |
| ② 完成率周期按 `task.due_at` 过滤、WAIVED 计入时视为完成 | 通过 | `task/TaskService.java:521-531` 周期条件追加 `and t.due_at is not null` 且区间按 `due_at`；`:546-552` WAIVED 且 `countWaived` 时 `denominator++/numerator++`；`:561` 分母 0 → `rate=null`（不适用）；`TaskTest` 覆盖 |
| ③ 考勤双模式与 summary 权限 | 通过 | `attendance/AttendanceService.java:104/139` 人工录入 `requireGlobal("attendance:write")`；`:187-216` 本人=SELF 仅 PRESENT/LATE 幂等、他人=GLOBAL 代录且重复 409 `ATTENDANCE_RECORD_EXISTS`，source 限 SELF/MANUAL/IMPORT；`:317-342` `summary` 需 GLOBAL `attendance:read`；`AttendanceTest` 覆盖双模式与越权 |
| ④ 寒假模板必须绑定 WINTER 计划 | 通过（公示范围待确认，见 Q-B3-01） | `task/TaskService.java:253-260` planId 空或 `plan.kind != WINTER` → 400 `WINTER_PLAN_REQUIRED`；`:291-297` 同周重复 → 409 `WINTER_WEEK_EXISTS`；`:299-312` `winter.weeks` 非法/越界回退 4 周；`WinterTest` 5 用例 |
| ⑤ 规则键 21→23 与种子幂等测试同步 | 通过 | `seed/SeedRunner.java:366-367` 新增 `task.count_waived`、`task.count_late`（WARN，只提示不阻断）；`SeedIdempotencyTest.java:30-43` 断言 `rules == 23` 且二次运行不变；`mvn verify` 实测 92 全绿 |

## 待确认项（不阻断 B4 立项）

- **Q-B3-01**：寒假任务公示范围。当前实现是「队内通知」（`TaskService` 下发时按 target 发 `NotificationService.notify`），未定义「是否向全实验室公示」。需业务确认；确认前维持队内通知，不新增公示动作。
- **观测项**：`V5` 在 B3 分支内增量编写后合并，Flyway 校验和以 master 当前文件为准；B4 新建 `V6`，不得修改 `V1..V5`（DATA-07）。

## 判定

B3 五条评审要点通过，B3 由 `review` 转 `verified`（PLAN v1.7 / TRACEABILITY v1.5 同步回写）。B4 进入执行：按 `docs/plan/B4-plan.md` 先落 V6 竞赛共享核心与报名域（WP-P0-22），再依次暑训（WP-20）、校赛（WP-21）、XCPC（WP-23）、导出（WP-25）。