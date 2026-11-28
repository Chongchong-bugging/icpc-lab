package cn.edu.scuec.icpc.lab.task;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.common.PageResponse;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.problem.ProblemRepository;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import cn.edu.scuec.icpc.lab.trainingplan.TrainingPlanRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 训练任务（WP-P0-15 / FR-10 / FR-11 / AT-03 / DOM-16 / DOM-30 / DOM-33）。
 * 原始提交与认定结论分列；待核实不计分；(assignment, problem) 唯一去重；
 * 完成率口径（WAIVED/逾期是否计入）读 rule_config.task.count_waived / task.count_late。
 * 个人与团队分列统计，不互相折算（B3-plan §7.3 默认口径）。
 */
@Service
public class TaskService {

    private static final Set<String> KINDS = Set.of(Task.WEEKLY, Task.PERSONAL, Task.TEAM, Task.NEWBIE, Task.WINTER);
    private static final Set<String> TARGETS = Set.of(Task.TARGET_PERSON, Task.TARGET_TEAM, Task.TARGET_GROUP);

    private final TaskRepository tasks;
    private final TaskProblemRepository taskProblems;
    private final TaskAssignmentRepository assignments;
    private final TaskCompletionRepository completions;
    private final ProblemRepository problems;
    private final TrainingPlanRepository plans;
    private final NotificationService notificationService;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;
    private final JdbcTemplate jdbc;

    public TaskService(TaskRepository tasks, TaskProblemRepository taskProblems, TaskAssignmentRepository assignments,
                       TaskCompletionRepository completions, ProblemRepository problems, TrainingPlanRepository plans,
                       NotificationService notificationService, ScopeGuard scopeGuard, CurrentUser currentUser,
                       AuditService auditService, JdbcTemplate jdbc) {
        this.tasks = tasks;
        this.taskProblems = taskProblems;
        this.assignments = assignments;
        this.completions = completions;
        this.problems = problems;
        this.plans = plans;
        this.notificationService = notificationService;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ 查询

    @Transactional(readOnly = true)
    public PageResponse<TaskView> list(String kind, UUID planId, Integer weekNo, int page, int size) {
        scopeGuard.requireAnyScope("task:read");
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        StringBuilder where = new StringBuilder(" where active = true");
        List<Object> args = new ArrayList<>();
        if (kind != null && !kind.isBlank()) {
            String normalized = kind.trim().toUpperCase();
            if (!KINDS.contains(normalized)) {
                throw ApiException.badRequest("TASK_KIND_INVALID", "任务类型取值不合法");
            }
            where.append(" and kind = ?");
            args.add(normalized);
        }
        if (planId != null) {
            where.append(" and plan_id = ?");
            args.add(planId);
        }
        if (weekNo != null) {
            where.append(" and week_no = ?");
            args.add(weekNo);
        }
        if (!scopeGuard.hasGlobal("task:read")) {
            // TECH-11 / DOM-04：非 GLOBAL 只返回下发给本人或本人所在队伍的任务，SQL 层过滤。
            where.append(" and id in (select a.task_id from task_assignment a"
                    + " where (a.assignee_type = 'PERSON' and a.assignee_id = ?)"
                    + " or (a.assignee_type = 'TEAM' and a.assignee_id in"
                    + " (select tm.team_id from team_member tm where tm.person_id = ? and tm.left_at is null)))");
            UUID personId = currentUser.principal().personId();
            args.add(personId);
            args.add(personId);
        }
        Long total = jdbc.queryForObject("select count(*) from task" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add((long) safePage * safeSize);
        List<TaskRow> rows = jdbc.query("select id, plan_id, kind, title, description, target_type, due_at, week_no,"
                        + " required, created_by, updated_by, created_at, updated_at from task" + where
                        + " order by created_at desc, id limit ? offset ?",
                (rs, rowNum) -> new TaskRow(rs.getObject("id", UUID.class), rs.getObject("plan_id", UUID.class),
                        rs.getString("kind"), rs.getString("title"), rs.getString("description"),
                        rs.getString("target_type"),
                        rs.getTimestamp("due_at") == null ? null : rs.getTimestamp("due_at").toInstant(),
                        (Integer) rs.getObject("week_no"),
                        rs.getBoolean("required"), rs.getObject("created_by", UUID.class),
                        rs.getObject("updated_by", UUID.class),
                        rs.getTimestamp("created_at") == null ? null : rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at") == null ? null : rs.getTimestamp("updated_at").toInstant()),
                pageArgs.toArray());
        // 批量取题目关联，避免逐行查询（DATA-09 / DENY-13）。
        Map<UUID, List<UUID>> problemsByTask = problemIdsByTask(rows.stream().map(TaskRow::id).toList());
        List<TaskView> items = rows.stream()
                .map(row -> new TaskView(row.id(), row.planId(), row.kind(), row.title(), row.description(),
                        row.targetType(), row.dueAt(), row.weekNo(), row.required(),
                        problemsByTask.getOrDefault(row.id(), List.of()), row.createdBy(), row.updatedBy(),
                        row.createdAt(), row.updatedAt()))
                .toList();
        return new PageResponse<>(items, safePage, safeSize, total == null ? 0 : total);
    }

    private Map<UUID, List<UUID>> problemIdsByTask(List<UUID> taskIds) {
        if (taskIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(taskIds.size(), "?"));
        Map<UUID, List<UUID>> result = new java.util.HashMap<>();
        jdbc.query("select task_id, problem_id from task_problem where task_id in (" + placeholders + ")",
                rs -> {
                    result.computeIfAbsent(rs.getObject("task_id", UUID.class), key -> new ArrayList<>())
                            .add(rs.getObject("problem_id", UUID.class));
                }, taskIds.toArray());
        return result;
    }

    private record TaskRow(UUID id, UUID planId, String kind, String title, String description, String targetType,
                           Instant dueAt, Integer weekNo, boolean required, UUID createdBy, UUID updatedBy,
                           Instant createdAt, Instant updatedAt) {
    }

    private record RateRow(String status, Instant submittedAt, Instant dueAt) {
    }

    @Transactional(readOnly = true)
    public TaskView get(UUID id) {
        scopeGuard.requireAnyScope("task:read");
        assertCanAccessTask(id);
        return view(require(id));
    }

    @Transactional(readOnly = true)
    public List<AssignmentView> assignments(UUID taskId) {
        scopeGuard.requireAnyScope("task:read");
        assertCanAccessTask(taskId);
        require(taskId);
        StringBuilder where = new StringBuilder(" where task_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(taskId);
        if (!scopeGuard.hasGlobal("task:read")) {
            // TECH-11：非 GLOBAL 只看本人/本队的下发记录，范围条件注入 SQL。
            UUID personId = currentUser.principal().personId();
            where.append(" and ((assignee_type = 'PERSON' and assignee_id = ?)"
                    + " or (assignee_type = 'TEAM' and assignee_id in"
                    + " (select tm.team_id from team_member tm where tm.person_id = ? and tm.left_at is null)))");
            args.add(personId);
            args.add(personId);
        }
        return jdbc.query("select id, task_id, assignee_type, assignee_id, status, submitted_at, verified_at,"
                        + " verified_by, note from task_assignment" + where + " order by created_at, id",
                (rs, rowNum) -> new AssignmentView(rs.getObject("id", UUID.class), rs.getObject("task_id", UUID.class),
                        rs.getString("assignee_type"), rs.getObject("assignee_id", UUID.class), rs.getString("status"),
                        rs.getTimestamp("submitted_at") == null ? null : rs.getTimestamp("submitted_at").toInstant(),
                        rs.getTimestamp("verified_at") == null ? null : rs.getTimestamp("verified_at").toInstant(),
                        rs.getObject("verified_by", UUID.class), rs.getString("note")),
                args.toArray());
    }

    @Transactional(readOnly = true)
    public AssignmentDetail assignmentDetail(UUID assignmentId) {
        scopeGuard.requireAnyScope("task:read");
        TaskAssignment assignment = requireAssignment(assignmentId);
        assertCanAccessTask(assignment.getTaskId());
        return new AssignmentDetail(assignmentView(assignment),
                completions.findByAssignmentIdOrderByCreatedAtAsc(assignmentId).stream()
                        .map(TaskService::completionView).toList());
    }

    // ------------------------------------------------------------------ 写入

    @Transactional
    public TaskView create(CreateCommand command) {
        scopeGuard.requireGlobal("task:write");
        String kind = command.kind() == null || command.kind().isBlank()
                ? Task.WEEKLY : command.kind().trim().toUpperCase();
        if (!KINDS.contains(kind)) {
            throw ApiException.badRequest("TASK_KIND_INVALID", "任务类型只能是 WEEKLY/PERSONAL/TEAM/NEWBIE/WINTER");
        }
        String targetType = command.targetType() == null ? null : command.targetType().trim().toUpperCase();
        if (targetType == null || !TARGETS.contains(targetType)) {
            throw ApiException.badRequest("TASK_TARGET_INVALID", "对象类型只能是 PERSON/TEAM/GROUP");
        }
        if (command.title() == null || command.title().isBlank()) {
            throw ApiException.badRequest("TASK_TITLE_REQUIRED", "任务标题不能为空");
        }
        if (command.planId() != null && !plans.existsById(command.planId())) {
            throw ApiException.badRequest("PLAN_NOT_FOUND", "训练计划不存在");
        }
        if (command.weekNo() != null && command.weekNo() < 1) {
            throw ApiException.badRequest("TASK_WEEK_INVALID", "周序号必须为正整数");
        }
        if (command.planId() != null && command.weekNo() != null) {
            assertWeekFree(command.planId(), command.weekNo());
        }
        List<UUID> problemIds = normalizeProblemIds(command.problemIds());
        UUID actor = currentUser.principal().personId();
        Task task = new Task();
        task.setPlanId(command.planId());
        task.setKind(kind);
        task.setTitle(command.title().trim());
        task.setDescription(command.description());
        task.setTargetType(targetType);
        task.setDueAt(command.dueAt());
        task.setWeekNo(command.weekNo());
        task.setRequired(command.required() == null || command.required());
        task.setCreatedBy(actor);
        task.setUpdatedBy(actor);
        tasks.saveAndFlush(task);
        for (UUID problemId : problemIds) {
            TaskProblem link = new TaskProblem();
            link.setTaskId(task.getId());
            link.setProblemId(problemId);
            taskProblems.saveAndFlush(link);
        }
        auditService.record("task.create", "task", task.getId(), null,
                Map.of("title", task.getTitle(), "kind", kind, "targetType", targetType), command.reason());
        return view(task);
    }

    // ------------------------------------------------------------------ 寒假周模板（WP-P0-18 / FR-18 / BR-06）

    /**
     * 按 rule_config.winter.weeks（默认 4）为寒假计划生成周任务模板；人工触发，不自动定时生成。
     * 周序号 (plan_id, week_no) 唯一；重复生成拒绝。可选同时下发给新生名单。
     */
    @Transactional
    public List<TaskView> winterTemplate(WinterTemplateCommand command) {
        scopeGuard.requireGlobal("task:write");
        if (command.planId() == null) {
            throw ApiException.badRequest("WINTER_PLAN_REQUIRED", "寒假周模板必须绑定寒假计划");
        }
        var plan = plans.findById(command.planId())
                .orElseThrow(() -> ApiException.badRequest("PLAN_NOT_FOUND", "训练计划不存在"));
        if (!"WINTER".equals(plan.getKind())) {
            throw ApiException.badRequest("WINTER_PLAN_REQUIRED", "只能为寒假（WINTER）计划生成周模板");
        }
        int weeks = winterWeeks();
        String prefix = command.titlePrefix() == null || command.titlePrefix().isBlank()
                ? "寒假第" : command.titlePrefix().trim();
        UUID actor = currentUser.principal().personId();
        List<TaskView> created = new ArrayList<>();
        for (int week = 1; week <= weeks; week++) {
            assertWeekFree(command.planId(), week);
            Task task = new Task();
            task.setPlanId(command.planId());
            task.setKind(Task.WINTER);
            task.setTitle(prefix + week + "周任务");
            task.setDescription("寒假第 " + week + " 周训练任务（模板生成，内容可由负责人修订）");
            task.setTargetType(Task.TARGET_PERSON);
            task.setWeekNo(week);
            task.setRequired(true);
            task.setCreatedBy(actor);
            task.setUpdatedBy(actor);
            tasks.saveAndFlush(task);
            created.add(view(task));
        }
        if (command.assigneeIds() != null && !command.assigneeIds().isEmpty()) {
            for (TaskView task : created) {
                assign(task.id(), new AssignCommand(TaskAssignment.PERSON, command.assigneeIds(), "寒假周模板下发"));
            }
        }
        auditService.record("task.winter_template", "training_plan", command.planId(), null,
                Map.of("weeks", weeks, "tasks", created.size()), command.reason());
        return created;
    }

    private void assertWeekFree(UUID planId, int weekNo) {
        Integer count = jdbc.queryForObject("select count(*) from task where plan_id = ? and week_no = ?",
                Integer.class, planId, weekNo);
        if (count != null && count > 0) {
            throw ApiException.conflict("WINTER_WEEK_EXISTS", "该计划第 " + weekNo + " 周任务已存在");
        }
    }

    /** 周数取 rule_config.winter.weeks（WARN 可配）；缺失/非法回退 4（BR-06 默认新生 4 周）。 */
    private int winterWeeks() {
        List<String> values = jdbc.queryForList("select rule_value from rule_config where rule_key = 'winter.weeks'",
                String.class);
        if (values.isEmpty() || values.get(0) == null || values.get(0).isBlank()) {
            return 4;
        }
        try {
            int weeks = Integer.parseInt(values.get(0).trim());
            return weeks >= 1 && weeks <= 52 ? weeks : 4;
        } catch (NumberFormatException ex) {
            return 4;
        }
    }

    @Transactional
    public List<AssignmentView> assign(UUID taskId, AssignCommand command) {
        scopeGuard.requireGlobal("task:assign");
        Task task = require(taskId);
        if (!task.isActive()) {
            throw ApiException.conflict("TASK_INACTIVE", "任务已停用");
        }
        String assigneeType = command.assigneeType() == null ? null : command.assigneeType().trim().toUpperCase();
        String expected = Task.TARGET_TEAM.equals(task.getTargetType()) ? TaskAssignment.TEAM : TaskAssignment.PERSON;
        if (!expected.equals(assigneeType)) {
            throw ApiException.badRequest("TASK_ASSIGNEE_INVALID",
                    "该任务对象类型为 " + task.getTargetType() + "，只能下发给 " + expected);
        }
        if (command.assigneeIds() == null || command.assigneeIds().isEmpty()) {
            throw ApiException.badRequest("TASK_ASSIGNEE_INVALID", "必须指定下发对象");
        }
        UUID actor = currentUser.principal().personId();
        List<AssignmentView> created = new ArrayList<>();
        for (UUID assigneeId : new LinkedHashSet<>(command.assigneeIds())) {
            if (assigneeId == null || !assigneeExists(assigneeType, assigneeId)) {
                throw ApiException.badRequest("TASK_ASSIGNEE_INVALID", "下发对象不存在：" + assigneeId);
            }
            if (assignments.findByTaskIdAndAssigneeTypeAndAssigneeId(taskId, assigneeType, assigneeId).isPresent()) {
                throw ApiException.conflict("TASK_ASSIGNMENT_EXISTS", "该对象已下发过此任务");
            }
            TaskAssignment assignment = new TaskAssignment();
            assignment.setTaskId(taskId);
            assignment.setAssigneeType(assigneeType);
            assignment.setAssigneeId(assigneeId);
            assignment.setStatus(TaskAssignment.ASSIGNED);
            assignment.setCreatedBy(actor);
            assignments.saveAndFlush(assignment);
            notifyAssignee(assigneeType, assigneeId, "TASK_ASSIGNED", "新任务：" + task.getTitle(),
                    "你有一份新任务待完成。", taskId);
            created.add(assignmentView(assignment));
        }
        auditService.record("task.assign", "task", taskId, null,
                Map.of("assigneeType", assigneeType, "count", created.size()), command.reason());
        return created;
    }

    /** 提交完成事实（原始层）：待核实不计分；同一题重复提交不重复计数（DOM-16 / DOM-30）。 */
    @Transactional
    public AssignmentDetail submit(UUID assignmentId, SubmitCommand command) {
        scopeGuard.requireAnyScope("task:read");
        TaskAssignment assignment = requireAssignment(assignmentId);
        assertAssigneeOrStaff(assignment);
        if (TaskAssignment.VERIFIED.equals(assignment.getStatus())) {
            throw ApiException.conflict("ASSIGNMENT_ALREADY_VERIFIED", "该任务已认定完成");
        }
        if (!TaskAssignment.ASSIGNED.equals(assignment.getStatus())
                && !TaskAssignment.SUBMITTED.equals(assignment.getStatus())) {
            throw ApiException.conflict("ASSIGNMENT_STATUS_INVALID", "当前状态不可提交");
        }
        Task task = require(assignment.getTaskId());
        List<UUID> problemIds = command.problemIds() == null ? List.of() : command.problemIds();
        Instant now = Instant.now();
        boolean late = task.getDueAt() != null && now.isAfter(task.getDueAt());
        int added = 0;
        for (UUID problemId : new LinkedHashSet<>(problemIds)) {
            if (!taskProblems.existsByTaskIdAndProblemId(task.getId(), problemId)) {
                throw ApiException.badRequest("TASK_PROBLEM_INVALID", "题目不属于该任务：" + problemId);
            }
            TaskCompletion existing = completions.findByAssignmentIdAndProblemId(assignmentId, problemId).orElse(null);
            if (existing != null) {
                if (TaskCompletion.REJECTED.equals(existing.getVerifiedStatus())) {
                    // 被退回后补做：保留原行，重置认定为待核实（DOM-13 补交保留原截止时间）。
                    existing.setVerifiedStatus(null);
                    existing.setCounted(false);
                    existing.setRawStatus(late ? TaskCompletion.RAW_LATE : TaskCompletion.RAW_SUBMITTED);
                    existing.setSubmittedAt(now);
                    completions.saveAndFlush(existing);
                }
                // 重复提交同一题：不新增行、不重复计数（DOM-30）。
                continue;
            }
            TaskCompletion completion = new TaskCompletion();
            completion.setAssignmentId(assignmentId);
            completion.setProblemId(problemId);
            completion.setSource(TaskCompletion.SOURCE_SELF);
            completion.setRawStatus(late ? TaskCompletion.RAW_LATE : TaskCompletion.RAW_SUBMITTED);
            completion.setCounted(false);
            completion.setSubmittedAt(now);
            completions.saveAndFlush(completion);
            added++;
        }
        assignment.setStatus(TaskAssignment.SUBMITTED);
        assignment.setSubmittedAt(now);
        if (command.note() != null && !command.note().isBlank()) {
            assignment.setNote(command.note().trim());
        }
        assignments.saveAndFlush(assignment);
        // 提交即通知核验人；note 承载答疑请求（FR-18）。
        notificationService.notifyPermissionHolders("task:verify", "TASK_SUBMITTED",
                "任务待核验：" + task.getTitle(),
                "对象：" + assignment.getAssigneeType() + "/" + assignment.getAssigneeId()
                        + (assignment.getNote() == null ? "" : "；说明：" + assignment.getNote()),
                "TASK", task.getId());
        auditService.record("task.submit", "task_assignment", assignmentId, null,
                Map.of("addedProblems", added, "late", late), command.note());
        return assignmentDetail(assignmentId);
    }

    /** 核验（认定层）：VERIFY 才 counted；REJECT 退回补做；待核实始终不计分（DOM-16）。 */
    @Transactional
    public AssignmentDetail verify(UUID assignmentId, VerifyCommand command) {
        scopeGuard.requireGlobal("task:verify");
        TaskAssignment assignment = requireAssignment(assignmentId);
        if (!TaskAssignment.SUBMITTED.equals(assignment.getStatus())) {
            throw ApiException.conflict("ASSIGNMENT_NOT_SUBMITTED", "只有已提交的任务可以核验");
        }
        String decision = command.decision() == null ? null : command.decision().trim().toUpperCase();
        if (!"VERIFY".equals(decision) && !"REJECT".equals(decision)) {
            throw ApiException.badRequest("INVALID_DECISION", "核验动作只能是 VERIFY/REJECT");
        }
        List<TaskCompletion> rows = completions.findByAssignmentIdOrderByCreatedAtAsc(assignmentId);
        Set<UUID> selected = command.problemIds() == null ? null : new LinkedHashSet<>(command.problemIds());
        Instant now = Instant.now();
        int affected = 0;
        for (TaskCompletion row : rows) {
            if (selected != null && !selected.contains(row.getProblemId())) {
                continue;
            }
            if (row.getVerifiedStatus() != null) {
                continue;
            }
            row.setVerifiedStatus("VERIFY".equals(decision) ? TaskCompletion.VERIFIED : TaskCompletion.REJECTED);
            row.setCounted("VERIFY".equals(decision));
            row.setVerifiedAt(now);
            completions.saveAndFlush(row);
            affected++;
        }
        List<TaskCompletion> after = completions.findByAssignmentIdOrderByCreatedAtAsc(assignmentId);
        boolean pending = after.stream().anyMatch(c -> c.getVerifiedStatus() == null);
        boolean rejected = after.stream().anyMatch(c -> TaskCompletion.REJECTED.equals(c.getVerifiedStatus()));
        String status;
        if (rejected) {
            status = TaskAssignment.ASSIGNED;
        } else if (!pending) {
            status = TaskAssignment.VERIFIED;
        } else {
            status = TaskAssignment.SUBMITTED;
        }
        assignment.setStatus(status);
        if (TaskAssignment.VERIFIED.equals(status)) {
            assignment.setVerifiedAt(now);
            assignment.setVerifiedBy(currentUser.principal().personId());
        }
        assignments.saveAndFlush(assignment);
        notifyAssignee(assignment.getAssigneeType(), assignment.getAssigneeId(), "TASK_VERIFIED",
                "任务核验结果：" + status, "核验动作：" + decision + (command.comment() == null ? "" : "；意见：" + command.comment()),
                assignment.getTaskId());
        auditService.record("task.verify", "task_assignment", assignmentId,
                Map.of("status", TaskAssignment.SUBMITTED),
                Map.of("decision", decision, "affected", affected, "status", status), command.comment());
        return assignmentDetail(assignmentId);
    }

    @Transactional
    public AssignmentView waive(UUID assignmentId, String reason) {
        scopeGuard.requireGlobal("task:assign");
        TaskAssignment assignment = requireAssignment(assignmentId);
        if (!TaskAssignment.ASSIGNED.equals(assignment.getStatus())
                && !TaskAssignment.SUBMITTED.equals(assignment.getStatus())) {
            throw ApiException.conflict("ASSIGNMENT_STATUS_INVALID", "只有未认定/未免做的任务可以免做");
        }
        Map<String, Object> before = Map.of("status", assignment.getStatus());
        assignment.setStatus(TaskAssignment.WAIVED);
        if (reason != null && !reason.isBlank()) {
            assignment.setNote(reason.trim());
        }
        assignments.saveAndFlush(assignment);
        auditService.record("task.waive", "task_assignment", assignmentId, before,
                Map.of("status", TaskAssignment.WAIVED), reason);
        return assignmentView(assignment);
    }

    // ------------------------------------------------------------------ 完成率（DOM-33）

    /**
     * 完成率 = 已完成必做 / 应完成必做。
     * WAIVED 是否计入读 task.count_waived；逾期补做（submitted_at > due_at）是否计入读 task.count_late；
     * CANCELLED 一律不计；分母为 0 返回 rate=null（展示"不适用"）。个人/团队分列，不互相折算。
     */
    @Transactional(readOnly = true)
    public CompletionRateView completionRate(String assigneeType, UUID assigneeId, Instant from, Instant to) {
        scopeGuard.requireAnyScope("task:read");
        String type = assigneeType == null ? null : assigneeType.trim().toUpperCase();
        if (!TaskAssignment.PERSON.equals(type) && !TaskAssignment.TEAM.equals(type)) {
            throw ApiException.badRequest("TASK_ASSIGNEE_INVALID", "对象类型只能是 PERSON/TEAM");
        }
        if (assigneeId == null) {
            throw ApiException.badRequest("TASK_ASSIGNEE_INVALID", "必须指定统计对象");
        }
        if (!scopeGuard.hasGlobal("task:read")) {
            UUID personId = currentUser.principal().personId();
            boolean allowed = TaskAssignment.PERSON.equals(type) ? personId.equals(assigneeId)
                    : scopeGuard.teamIdsOf(personId).contains(assigneeId);
            if (!allowed) {
                throw ApiException.forbidden("FORBIDDEN", "超出数据范围");
            }
        }
        boolean countWaived = ruleBool("task.count_waived", true);
        boolean countLate = ruleBool("task.count_late", true);
        StringBuilder where = new StringBuilder(" where a.assignee_type = ? and a.assignee_id = ?"
                + " and t.active = true and t.required = true and a.status <> 'CANCELLED'");
        List<Object> args = new ArrayList<>(List.of(type, assigneeId));
        if (from != null || to != null) {
            where.append(" and t.due_at is not null");
            if (from != null) {
                where.append(" and t.due_at >= ?");
                args.add(java.sql.Timestamp.from(from));
            }
            if (to != null) {
                where.append(" and t.due_at <= ?");
                args.add(java.sql.Timestamp.from(to));
            }
        }
        List<RateRow> rows = jdbc.query("select a.status, a.submitted_at, t.due_at"
                + " from task_assignment a join task t on t.id = a.task_id" + where,
                (rs, rowNum) -> new RateRow(rs.getString("status"),
                        rs.getObject("submitted_at", java.time.OffsetDateTime.class) == null ? null
                                : rs.getObject("submitted_at", java.time.OffsetDateTime.class).toInstant(),
                        rs.getObject("due_at", java.time.OffsetDateTime.class) == null ? null
                                : rs.getObject("due_at", java.time.OffsetDateTime.class).toInstant()),
                args.toArray());
        long denominator = 0;
        long numerator = 0;
        for (RateRow row : rows) {
            String status = row.status();
            boolean late = row.submittedAt() != null && row.dueAt() != null
                    && row.submittedAt().isAfter(row.dueAt());
            if (TaskAssignment.WAIVED.equals(status)) {
                if (countWaived) {
                    denominator++;
                    numerator++;
                }
                continue;
            }
            if (late && !countLate) {
                continue;
            }
            denominator++;
            if (TaskAssignment.VERIFIED.equals(status)) {
                numerator++;
            }
        }
        Double rate = denominator == 0 ? null : Math.round(numerator * 10000.0 / denominator) / 10000.0;
        Long verifiedProblems = jdbc.queryForObject("select count(distinct tc.problem_id) from task_completion tc"
                + " join task_assignment a on a.id = tc.assignment_id join task t on t.id = a.task_id"
                + " where tc.counted = true and a.assignee_type = ? and a.assignee_id = ?", Long.class, type, assigneeId);
        Long pendingVerify = jdbc.queryForObject("select count(*) from task_completion tc"
                + " join task_assignment a on a.id = tc.assignment_id"
                + " where tc.verified_status is null and a.assignee_type = ? and a.assignee_id = ?",
                Long.class, type, assigneeId);
        return new CompletionRateView(type, assigneeId, denominator, numerator, rate, countWaived, countLate,
                verifiedProblems == null ? 0 : verifiedProblems, pendingVerify == null ? 0 : pendingVerify);
    }

    // ------------------------------------------------------------------ 内部

    private boolean ruleBool(String key, boolean fallback) {
        List<String> values = jdbc.queryForList("select rule_value from rule_config where rule_key = ?",
                String.class, key);
        if (values.isEmpty() || values.get(0) == null || values.get(0).isBlank()) {
            return fallback;
        }
        return Boolean.parseBoolean(values.get(0).trim());
    }

    private boolean assigneeExists(String assigneeType, UUID assigneeId) {
        String table = TaskAssignment.TEAM.equals(assigneeType) ? "team" : "person";
        Integer count = jdbc.queryForObject("select count(*) from " + table + " where id = ?",
                Integer.class, assigneeId);
        return count != null && count > 0;
    }

    private void assertCanAccessTask(UUID taskId) {
        if (scopeGuard.hasGlobal("task:read")) {
            return;
        }
        UUID personId = currentUser.principal().personId();
        Integer count = jdbc.queryForObject("select count(*) from task_assignment a"
                + " where a.task_id = ? and ((a.assignee_type = 'PERSON' and a.assignee_id = ?)"
                + " or (a.assignee_type = 'TEAM' and a.assignee_id in"
                + " (select tm.team_id from team_member tm where tm.person_id = ? and tm.left_at is null)))",
                Integer.class, taskId, personId, personId);
        if (count == null || count == 0) {
            throw ApiException.forbidden("FORBIDDEN", "超出数据范围");
        }
    }

    /** 提交人必须是对象本人（PERSON）/在队成员（TEAM），或持有 GLOBAL task:write 的工作人员。 */
    private void assertAssigneeOrStaff(TaskAssignment assignment) {
        if (scopeGuard.hasGlobal("task:write")) {
            return;
        }
        UUID personId = currentUser.principal().personId();
        boolean allowed = TaskAssignment.PERSON.equals(assignment.getAssigneeType())
                ? personId.equals(assignment.getAssigneeId())
                : scopeGuard.teamIdsOf(personId).contains(assignment.getAssigneeId());
        if (!allowed) {
            throw ApiException.forbidden("FORBIDDEN", "只能提交本人/本队的任务");
        }
    }

    private void notifyAssignee(String assigneeType, UUID assigneeId, String type, String title, String body,
                                UUID taskId) {
        if (TaskAssignment.TEAM.equals(assigneeType)) {
            List<UUID> captains = jdbc.queryForList("select captain_person_id from team where id = ?",
                    UUID.class, assigneeId);
            captains.forEach(captain -> notificationService.notify(captain, type, title, body, "TASK", taskId));
        } else {
            notificationService.notify(assigneeId, type, title, body, "TASK", taskId);
        }
    }

    private List<UUID> normalizeProblemIds(List<UUID> problemIds) {
        if (problemIds == null || problemIds.isEmpty()) {
            return List.of();
        }
        List<UUID> unique = new ArrayList<>(new LinkedHashSet<>(problemIds));
        for (UUID problemId : unique) {
            if (problemId == null || !problems.existsById(problemId)) {
                throw ApiException.badRequest("TASK_PROBLEM_INVALID", "题目不存在：" + problemId);
            }
        }
        return unique;
    }

    private List<UUID> problemIdsOf(UUID taskId) {
        return taskProblems.findByTaskId(taskId).stream().map(TaskProblem::getProblemId).toList();
    }

    private Task require(UUID id) {
        return tasks.findById(id).orElseThrow(() -> ApiException.notFound("任务不存在"));
    }

    private TaskAssignment requireAssignment(UUID id) {
        return assignments.findById(id).orElseThrow(() -> ApiException.notFound("任务下发不存在"));
    }

    private TaskView view(Task task) {
        return new TaskView(task.getId(), task.getPlanId(), task.getKind(), task.getTitle(), task.getDescription(),
                task.getTargetType(), task.getDueAt(), task.getWeekNo(), task.isRequired(), problemIdsOf(task.getId()),
                task.getCreatedBy(), task.getUpdatedBy(), task.getCreatedAt(), task.getUpdatedAt());
    }

    private AssignmentView assignmentView(TaskAssignment assignment) {
        return new AssignmentView(assignment.getId(), assignment.getTaskId(), assignment.getAssigneeType(),
                assignment.getAssigneeId(), assignment.getStatus(), assignment.getSubmittedAt(),
                assignment.getVerifiedAt(), assignment.getVerifiedBy(), assignment.getNote());
    }

    private static CompletionView completionView(TaskCompletion completion) {
        return new CompletionView(completion.getId(), completion.getProblemId(), completion.getSource(),
                completion.getRawStatus(), completion.getVerifiedStatus(), completion.isCounted(),
                completion.getSubmittedAt(), completion.getVerifiedAt());
    }

    // ------------------------------------------------------------------ 请求与视图

    public record CreateCommand(UUID planId, String kind, String title, String description, String targetType,
                                Instant dueAt, Integer weekNo, Boolean required, List<UUID> problemIds, String reason) {
    }

    public record WinterTemplateCommand(UUID planId, String titlePrefix, List<UUID> assigneeIds, String reason) {
    }

    public record AssignCommand(String assigneeType, List<UUID> assigneeIds, String reason) {
    }

    public record SubmitCommand(List<UUID> problemIds, String note) {
    }

    public record VerifyCommand(String decision, List<UUID> problemIds, String comment) {
    }

    public record TaskView(UUID id, UUID planId, String kind, String title, String description, String targetType,
                           Instant dueAt, Integer weekNo, boolean required, List<UUID> problemIds, UUID createdBy,
                           UUID updatedBy, Instant createdAt, Instant updatedAt) {
    }

    public record AssignmentView(UUID id, UUID taskId, String assigneeType, UUID assigneeId, String status,
                                 Instant submittedAt, Instant verifiedAt, UUID verifiedBy, String note) {
    }

    public record CompletionView(UUID id, UUID problemId, String source, String rawStatus, String verifiedStatus,
                                 boolean counted, Instant submittedAt, Instant verifiedAt) {
    }

    public record AssignmentDetail(AssignmentView assignment, List<CompletionView> completions) {
    }

    public record CompletionRateView(String assigneeType, UUID assigneeId, long requiredTotal, long completedTotal,
                                     Double rate, boolean waivedIncluded, boolean lateIncluded,
                                     long verifiedProblemCount, long pendingVerifyCount) {
    }
}