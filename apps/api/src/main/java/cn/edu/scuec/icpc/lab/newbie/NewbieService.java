package cn.edu.scuec.icpc.lab.newbie;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.security.AccountPrincipal;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 新生培养（FR-15）：课程计划、课程、签到、反馈、总结与统计；BR-06/07 只作提示不阻断。 */
@Service
public class NewbieService {

    static final Set<String> STATUSES = Set.of("DRAFT", "SUBMITTED", "APPROVED", "ARCHIVED");
    static final Set<String> ATTENDANCE_STATUSES = Set.of("PRESENT", "LATE", "LEAVE", "ABSENT");

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;

    public NewbieService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                         AuditService auditService, NotificationService notificationService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    // ---------------------------------------------------------------- 计划

    public List<PlanView> list(UUID termId) {
        scopeGuard.requireAnyScope("plan:read");
        StringBuilder sql = new StringBuilder("""
                select p.id, p.term_id, t.code as term_code, p.name, p.start_date, p.status,
                       p.submitted_at, p.approved_by, p.approved_at, p.filed_at, p.note,
                       (select count(*) from newbie_session s where s.plan_id = p.id) as session_count,
                       (select coalesce(sum(s.duration_minutes), 0) from newbie_session s where s.plan_id = p.id) as planned_minutes
                from newbie_plan p join term t on t.id = p.term_id
                """);
        List<Object> args = new ArrayList<>();
        if (termId != null) {
            sql.append(" where p.term_id = ?");
            args.add(termId);
        }
        sql.append(" order by p.start_date desc, p.name");
        return jdbc.query(sql.toString(), (rs, i) -> plan(rs), args.toArray());
    }

    public PlanView get(UUID id) {
        scopeGuard.requireAnyScope("plan:read");
        return findPlan(id);
    }

    @Transactional
    public PlanView create(CreateCommand command) {
        scopeGuard.requireGlobal("plan:write");
        if (command == null || command.termId() == null || command.startDate() == null
                || command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("PLAN_INVALID", "学期、计划名称与开始日期不能为空");
        }
        Map<String, Object> term = term(command.termId());
        Integer exists = jdbc.queryForObject(
                "select count(*) from newbie_plan where term_id = ? and name = ?", Integer.class,
                command.termId(), command.name().trim());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("PLAN_EXISTS", "该学期已存在同名新生培训计划");
        }
        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                insert into newbie_plan (id, term_id, name, start_date, status, note, created_by, updated_by)
                values (?, ?, ?, ?, 'DRAFT', ?, ?, ?)
                """, id, command.termId(), command.name().trim(), command.startDate(),
                command.note(), actor, actor);
        auditService.record("newbie.plan.create", "newbie_plan", id, null,
                Map.of("termId", command.termId().toString(), "name", command.name().trim(),
                        "startDate", command.startDate().toString()), null);
        PlanView view = findPlan(id);
        List<String> warnings = new ArrayList<>();
        LocalDate termStart = toLocalDate(term.get("start_date"));
        if (termStart != null && command.startDate().isAfter(termStart.plusDays(14))) {
            warnings.add("计划开始日期晚于开学两周（BR-05），请说明原因");
        }
        return new PlanView(view.id(), view.termId(), view.termCode(), view.name(), view.startDate(),
                view.status(), view.submittedAt(), view.approvedBy(), view.approvedAt(), view.filedAt(),
                view.note(), view.sessionCount(), view.plannedMinutes(), warnings);
    }

    @Transactional
    public PlanView submit(UUID id) {
        scopeGuard.requireGlobal("plan:write");
        PlanView plan = findPlan(id);
        if (!"DRAFT".equals(plan.status())) {
            throw ApiException.conflict("PLAN_STATE_INVALID", "只有草稿状态的计划可以提交审批");
        }
        jdbc.update("update newbie_plan set status = 'SUBMITTED', submitted_at = current_timestamp, "
                + "updated_by = ?, updated_at = current_timestamp where id = ?",
                currentUser.principal().personId(), id);
        auditService.record("newbie.plan.submit", "newbie_plan", id, Map.of("status", "DRAFT"),
                Map.of("status", "SUBMITTED"), null);
        return findPlan(id);
    }

    @Transactional
    public PlanView approve(UUID id, String decision, String comment) {
        scopeGuard.requireGlobal("plan:approve");
        PlanView plan = findPlan(id);
        if (!"SUBMITTED".equals(plan.status())) {
            throw ApiException.conflict("PLAN_STATE_INVALID", "只有已提交的计划可以审批");
        }
        UUID actor = currentUser.principal().personId();
        boolean approve = decision == null || decision.isBlank() || "APPROVE".equalsIgnoreCase(decision);
        if (approve) {
            jdbc.update("""
                    update newbie_plan set status = 'APPROVED', approved_by = ?, approved_at = current_timestamp,
                           filed_at = current_timestamp, updated_by = ?, updated_at = current_timestamp
                    where id = ?
                    """, actor, actor, id);
            auditService.record("newbie.plan.approve", "newbie_plan", id,
                    Map.of("status", "SUBMITTED"), Map.of("status", "APPROVED"),
                    comment == null || comment.isBlank() ? null : comment);
            notificationService.notifyPermissionHolders("plan:approve", "NEWBIE_PLAN",
                    "新生培训计划已审批", "计划「" + plan.name() + "」已审批通过，请办理理事备案与部门抄送（BR-05）",
                    "newbie_plan", id);
        } else {
            jdbc.update("update newbie_plan set status = 'DRAFT', updated_by = ?, updated_at = current_timestamp "
                    + "where id = ?", actor, id);
            auditService.record("newbie.plan.return", "newbie_plan", id,
                    Map.of("status", "SUBMITTED"), Map.of("status", "DRAFT"),
                    comment == null || comment.isBlank() ? "退回修改" : comment);
        }
        return findPlan(id);
    }

    // ---------------------------------------------------------------- 课程

    public List<SessionView> sessions(UUID planId) {
        scopeGuard.requireAnyScope("plan:read");
        findPlan(planId);
        return jdbc.query(baseSessionSql() + " where s.plan_id = ? order by s.session_no",
                (rs, i) -> session(rs), planId);
    }

    @Transactional
    public SessionView addSession(UUID planId, SessionCommand command) {
        scopeGuard.requireGlobal("plan:write");
        PlanView plan = findPlan(planId);
        if ("ARCHIVED".equals(plan.status())) {
            throw ApiException.conflict("PLAN_ARCHIVED", "已归档的计划不能新增课程");
        }
        validateSession(command);
        Integer exists = jdbc.queryForObject(
                "select count(*) from newbie_session where plan_id = ? and session_no = ?", Integer.class,
                planId, command.sessionNo());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("SESSION_NO_EXISTS", "该计划已存在同场次号的课程");
        }
        if (command.materialFileId() != null && !fileExists(command.materialFileId())) {
            throw ApiException.badRequest("MATERIAL_FILE_NOT_FOUND", "课件附件不存在");
        }
        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        int minutes = (int) ChronoUnit.MINUTES.between(command.startsAt(), command.endsAt());
        jdbc.update("""
                insert into newbie_session (id, plan_id, session_no, title, lecturer_person_id, starts_at, ends_at,
                                            duration_minutes, material_file_id, live_url, recording_url, note,
                                            created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, planId, command.sessionNo(), command.title().trim(), command.lecturerPersonId(),
                java.sql.Timestamp.from(command.startsAt()), java.sql.Timestamp.from(command.endsAt()), minutes, command.materialFileId(),
                command.liveUrl(), command.recordingUrl(), command.note(), actor, actor);
        auditService.record("newbie.session.create", "newbie_session", id, null,
                Map.of("planId", planId.toString(), "sessionNo", command.sessionNo(),
                        "durationMinutes", minutes), null);
        return sessionById(id);
    }

    @Transactional
    public SessionView updateSession(UUID sessionId, SessionCommand command) {
        scopeGuard.requireGlobal("plan:write");
        SessionView existing = sessionById(sessionId);
        PlanView plan = findPlan(existing.planId());
        if ("ARCHIVED".equals(plan.status())) {
            throw ApiException.conflict("PLAN_ARCHIVED", "已归档的计划不能修改课程");
        }
        validateSession(command);
        if (command.materialFileId() != null && !fileExists(command.materialFileId())) {
            throw ApiException.badRequest("MATERIAL_FILE_NOT_FOUND", "课件附件不存在");
        }
        int minutes = (int) ChronoUnit.MINUTES.between(command.startsAt(), command.endsAt());
        jdbc.update("""
                update newbie_session set session_no = ?, title = ?, lecturer_person_id = ?, starts_at = ?,
                       ends_at = ?, duration_minutes = ?, material_file_id = ?, live_url = ?, recording_url = ?,
                       note = ?, updated_by = ?, updated_at = current_timestamp
                where id = ?
                """, command.sessionNo(), command.title().trim(), command.lecturerPersonId(),
                java.sql.Timestamp.from(command.startsAt()), java.sql.Timestamp.from(command.endsAt()), minutes, command.materialFileId(),
                command.liveUrl(), command.recordingUrl(), command.note(),
                currentUser.principal().personId(), sessionId);
        auditService.record("newbie.session.update", "newbie_session", sessionId,
                Map.of("durationMinutes", existing.durationMinutes(), "title", existing.title()),
                Map.of("durationMinutes", minutes, "title", command.title().trim()), null);
        return sessionById(sessionId);
    }

    // ---------------------------------------------------------------- 签到

    @Transactional
    public AttendanceView attendance(UUID sessionId, AttendanceCommand command) {
        scopeGuard.requireGlobal("plan:write");
        SessionView session = sessionById(sessionId);
        if (command == null || command.personId() == null || command.status() == null
                || !ATTENDANCE_STATUSES.contains(command.status())) {
            throw ApiException.badRequest("ATTENDANCE_INVALID", "签到人员与状态不能为空");
        }
        UUID actor = currentUser.principal().personId();
        Map<String, Object> existing = existingAttendance(sessionId, command.personId());
        if (existing == null) {
            jdbc.update("""
                    insert into newbie_attendance (id, session_id, person_id, status, source, checked_by, checked_at)
                    values (?, ?, ?, ?, 'MANUAL', ?, current_timestamp)
                    """, UUID.randomUUID(), sessionId, command.personId(), command.status(), actor);
            auditService.record("newbie.attendance.create", "newbie_session", sessionId, null,
                    Map.of("personId", command.personId().toString(), "status", command.status()), null);
        } else {
            String before = String.valueOf(existing.get("status"));
            jdbc.update("update newbie_attendance set status = ?, source = 'MANUAL', checked_by = ?, "
                    + "checked_at = current_timestamp where id = ?",
                    command.status(), actor, existing.get("id"));
            auditService.record("newbie.attendance.update", "newbie_session", sessionId,
                    Map.of("personId", command.personId().toString(), "status", before),
                    Map.of("personId", command.personId().toString(), "status", command.status()),
                    session.title());
        }
        return attendanceView(sessionId, command.personId());
    }

    @Transactional
    public AttendanceView selfAttendance(UUID sessionId) {
        scopeGuard.requireAnyScope("plan:read");
        SessionView session = sessionById(sessionId);
        UUID actor = currentUser.principal().personId();
        Map<String, Object> existing = existingAttendance(sessionId, actor);
        if (existing != null) {
            return attendanceView(sessionId, actor);
        }
        jdbc.update("""
                insert into newbie_attendance (id, session_id, person_id, status, source, checked_by, checked_at)
                values (?, ?, ?, 'PRESENT', 'SELF', ?, current_timestamp)
                """, UUID.randomUUID(), sessionId, actor, actor);
        auditService.record("newbie.attendance.self", "newbie_session", sessionId, null,
                Map.of("personId", actor.toString(), "status", "PRESENT"), session.title());
        return attendanceView(sessionId, actor);
    }

    // ---------------------------------------------------------------- 反馈 / 总结

    @Transactional
    public FeedbackView feedback(UUID sessionId, String content) {
        scopeGuard.requireAnyScope("plan:read");
        SessionView session = sessionById(sessionId);
        if (content == null || content.isBlank()) {
            throw ApiException.badRequest("FEEDBACK_CONTENT_REQUIRED", "反馈内容不能为空");
        }
        UUID actor = currentUser.principal().personId();
        Integer exists = jdbc.queryForObject(
                "select count(*) from newbie_feedback where session_id = ? and person_id = ?", Integer.class,
                sessionId, actor);
        if (exists != null && exists > 0) {
            throw ApiException.conflict("FEEDBACK_EXISTS", "该课程的反馈已提交");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("insert into newbie_feedback (id, session_id, person_id, content) values (?, ?, ?, ?)",
                id, sessionId, actor, content.trim());
        java.time.LocalDate due = dueDate(session.endsAt());
        boolean overdue = due.isBefore(LocalDate.now());
        auditService.record("newbie.feedback.submit", "newbie_session", sessionId, null,
                Map.of("personId", actor.toString()), null);
        notificationService.notify(actor, "NEWBIE_FEEDBACK_RECEIVED", "反馈已提交",
                overdue ? "反馈已接收（已超过 3 个工作日，请补总结）" : "反馈已接收", "newbie_session", sessionId);
        return new FeedbackView(id, sessionId, actor, Instant.now(), due, overdue);
    }

    @Transactional
    public SummaryView summary(UUID sessionId, String content) {
        scopeGuard.requireGlobal("plan:write");
        SessionView session = sessionById(sessionId);
        if (content == null || content.isBlank()) {
            throw ApiException.badRequest("SUMMARY_CONTENT_REQUIRED", "总结内容不能为空");
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from newbie_summary where session_id = ?", Integer.class, sessionId);
        if (exists != null && exists > 0) {
            throw ApiException.conflict("SUMMARY_EXISTS", "该课程的总结已提交");
        }
        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update("insert into newbie_summary (id, session_id, content, submitted_by) values (?, ?, ?, ?)",
                id, sessionId, content.trim(), actor);
        java.time.LocalDate due = dueDate(session.endsAt());
        boolean overdue = due.isBefore(LocalDate.now());
        auditService.record("newbie.summary.submit", "newbie_session", sessionId, null,
                Map.of("personId", actor.toString()), null);
        return new SummaryView(id, sessionId, actor, Instant.now(), due, overdue);
    }

    // ---------------------------------------------------------------- 统计

    public StatsView stats(UUID planId) {
        scopeGuard.requireAnyScope("plan:read");
        PlanView plan = findPlan(planId);
        List<SessionView> sessions = sessions(planId);
        int totalMinutes = sessions.stream().mapToInt(SessionView::durationMinutes).sum();
        int minMinutes = sessions.stream().mapToInt(SessionView::durationMinutes).min().orElse(0);
        int maxMinutes = sessions.stream().mapToInt(SessionView::durationMinutes).max().orElse(0);
        Set<LocalDate> weeks = new HashSet<>();
        for (SessionView s : sessions) {
            weeks.add(s.startsAt().atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate()
                    .with(DayOfWeek.MONDAY));
        }
        int materialsTotal = sessions.size();
        int materialsMissing = (int) sessions.stream().filter(s -> !s.hasMaterial()).count();
        int summaryMissing = (int) sessions.stream().filter(s -> !s.hasSummary()).count();

        Map<UUID, List<String>> bySession = new LinkedHashMap<>();
        jdbc.query("select a.session_id, a.person_id from newbie_attendance a where a.status in ('PRESENT','LATE') "
                        + "and a.session_id in (select id from newbie_session where plan_id = ?)",
                rs -> {
                    bySession.computeIfAbsent(rs.getObject("session_id", UUID.class), k -> new ArrayList<>())
                            .add(rs.getObject("person_id").toString());
                }, planId);
        Set<String> feedbackKeys = new HashSet<>();
        jdbc.query("select f.session_id, f.person_id from newbie_feedback f "
                        + "join newbie_session s on s.id = f.session_id where s.plan_id = ?",
                rs -> {
                    feedbackKeys.add(rs.getObject("session_id", UUID.class) + ":" + rs.getObject("person_id"));
                }, planId);
        Map<UUID, Instant> endsAt = new LinkedHashMap<>();
        for (SessionView s : sessions) {
            endsAt.put(s.id(), s.endsAt());
        }
        int expected = 0;
        int submitted = feedbackKeys.size();
        int overdue = 0;
        for (Map.Entry<UUID, List<String>> entry : bySession.entrySet()) {
            LocalDate due = dueDate(endsAt.get(entry.getKey()));
            boolean passed = due.isBefore(LocalDate.now());
            for (String person : entry.getValue()) {
                expected++;
                if (passed && !feedbackKeys.contains(entry.getKey() + ":" + person)) {
                    overdue++;
                }
            }
        }
        List<String> warnings = new ArrayList<>();
        if (sessions.size() < 8) {
            warnings.add("培训次数不足 8 次（BR-06）");
        }
        if (sessions.stream().anyMatch(s -> s.durationMinutes() < 90)) {
            warnings.add("存在单次不足 90 分钟的课程（BR-06）");
        }
        if (plan.startDate() != null) {
            Map<String, Object> term = term(plan.termId());
            LocalDate termStart = toLocalDate(term.get("start_date"));
            if (termStart != null && plan.startDate().isAfter(termStart.plusDays(14))) {
                warnings.add("计划开始日期晚于开学两周（BR-05），请说明原因");
            }
        }
        if (summaryMissing > 0) {
            warnings.add("有 " + summaryMissing + " 次课程尚未提交总结（BR-07）");
        }
        return new StatsView(planId, sessions.size(), totalMinutes, minMinutes, maxMinutes, weeks.size(),
                materialsTotal, materialsMissing, expected, submitted, overdue, summaryMissing, warnings);
    }

    // ---------------------------------------------------------------- 内部

    private PlanView findPlan(UUID id) {
        List<PlanView> rows = jdbc.query("""
                select p.id, p.term_id, t.code as term_code, p.name, p.start_date, p.status,
                       p.submitted_at, p.approved_by, p.approved_at, p.filed_at, p.note,
                       (select count(*) from newbie_session s where s.plan_id = p.id) as session_count,
                       (select coalesce(sum(s.duration_minutes), 0) from newbie_session s where s.plan_id = p.id) as planned_minutes
                from newbie_plan p join term t on t.id = p.term_id where p.id = ?
                """, (rs, i) -> plan(rs), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("新生培训计划不存在");
        }
        return rows.get(0);
    }

    private PlanView plan(ResultSet rs) throws SQLException {
        LocalDate startDate = rs.getObject("start_date", LocalDate.class);
        return new PlanView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("term_code"), rs.getString("name"), startDate, rs.getString("status"),
                instant(rs, "submitted_at"), rs.getObject("approved_by", UUID.class),
                instant(rs, "approved_at"), instant(rs, "filed_at"), rs.getString("note"),
                rs.getInt("session_count"), rs.getInt("planned_minutes"), List.of());
    }

    private SessionView sessionById(UUID id) {
        List<SessionView> rows = jdbc.query(baseSessionSql() + " where s.id = ?", (rs, i) -> session(rs), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("培训课程不存在");
        }
        return rows.get(0);
    }

    private String baseSessionSql() {
        return """
                select s.id, s.plan_id, s.session_no, s.title, s.lecturer_person_id,
                       lp.name as lecturer_name, s.starts_at, s.ends_at, s.duration_minutes,
                       s.material_file_id, s.live_url, s.recording_url, s.note,
                       (select count(*) from newbie_attendance a where a.session_id = s.id and a.status in ('PRESENT','LATE')) as present_count,
                       (select count(*) from newbie_feedback f where f.session_id = s.id) as feedback_count,
                       case when exists (select 1 from newbie_summary m where m.session_id = s.id) then 1 else 0 end as has_summary
                from newbie_session s left join person lp on lp.id = s.lecturer_person_id
                """;
    }

    private SessionView session(ResultSet rs) throws SQLException {
        return new SessionView(rs.getObject("id", UUID.class), rs.getObject("plan_id", UUID.class),
                rs.getInt("session_no"), rs.getString("title"), rs.getObject("lecturer_person_id", UUID.class),
                rs.getString("lecturer_name"), instant(rs, "starts_at"), instant(rs, "ends_at"),
                rs.getInt("duration_minutes"), rs.getObject("material_file_id", UUID.class),
                rs.getObject("material_file_id") != null, rs.getString("live_url"),
                rs.getString("recording_url"), rs.getString("note"), rs.getInt("present_count"),
                rs.getInt("feedback_count"), rs.getInt("has_summary") == 1);
    }

    private Map<String, Object> existingAttendance(UUID sessionId, UUID personId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, status, source from newbie_attendance where session_id = ? and person_id = ?",
                sessionId, personId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private AttendanceView attendanceView(UUID sessionId, UUID personId) {
        Map<String, Object> row = jdbc.queryForMap("""
                select a.id, a.session_id, a.person_id, p.name as person_name, a.status, a.source, a.checked_at
                from newbie_attendance a join person p on p.id = a.person_id
                where a.session_id = ? and a.person_id = ?
                """, sessionId, personId);
        return new AttendanceView((UUID) row.get("id"), (UUID) row.get("session_id"), (UUID) row.get("person_id"),
                (String) row.get("person_name"), (String) row.get("status"), (String) row.get("source"),
                toInstant(row.get("checked_at")));
    }

    private void validateSession(SessionCommand command) {
        if (command == null || command.title() == null || command.title().isBlank()
                || command.startsAt() == null || command.endsAt() == null || command.sessionNo() == null
                || command.sessionNo() < 1) {
            throw ApiException.badRequest("SESSION_INVALID", "场次号、课程名称与起止时间不能为空");
        }
        if (!command.endsAt().isAfter(command.startsAt())) {
            throw ApiException.badRequest("SESSION_RANGE_INVALID", "课程结束时间必须晚于开始时间");
        }
        if (ChronoUnit.MINUTES.between(command.startsAt(), command.endsAt()) < 1) {
            throw ApiException.badRequest("SESSION_RANGE_INVALID", "课程时长至少 1 分钟");
        }
    }

    private boolean fileExists(UUID fileId) {
        Integer count = jdbc.queryForObject("select count(*) from file_object where id = ?", Integer.class, fileId);
        return count != null && count > 0;
    }

    private Map<String, Object> term(UUID termId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, code, name, start_date, end_date from term where id = ?", termId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("学期不存在");
        }
        return rows.get(0);
    }

    /** BR-07：培训结束后 3 个工作日（跳过周末）内收集反馈与总结。 */
    static LocalDate dueDate(Instant endsAt) {
        LocalDate date = endsAt.atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate();
        int added = 0;
        while (added < 3) {
            date = date.plusDays(1);
            if (date.getDayOfWeek() != DayOfWeek.SATURDAY && date.getDayOfWeek() != DayOfWeek.SUNDAY) {
                added++;
            }
        }
        return date;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static Instant toInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        return Instant.parse(value.toString());
    }

    private static LocalDate toLocalDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        return LocalDate.parse(value.toString());
    }

    // ---------------------------------------------------------------- 视图 / 命令

    public record CreateCommand(UUID termId, String name, LocalDate startDate, String note) {
    }

    public record SessionCommand(Integer sessionNo, String title, UUID lecturerPersonId,
                                 Instant startsAt, Instant endsAt, UUID materialFileId,
                                 String liveUrl, String recordingUrl, String note) {
    }

    public record AttendanceCommand(UUID personId, String status) {
    }

    public record PlanView(UUID id, UUID termId, String termCode, String name, LocalDate startDate,
                           String status, Instant submittedAt, UUID approvedBy, Instant approvedAt,
                           Instant filedAt, String note, int sessionCount, int plannedMinutes,
                           List<String> warnings) {
    }

    public record SessionView(UUID id, UUID planId, int sessionNo, String title, UUID lecturerPersonId,
                              String lecturerName, Instant startsAt, Instant endsAt, int durationMinutes,
                              UUID materialFileId, boolean hasMaterial, String liveUrl, String recordingUrl,
                              String note, int presentCount, int feedbackCount, boolean hasSummary) {
    }

    public record AttendanceView(UUID id, UUID sessionId, UUID personId, String personName, String status,
                                 String source, Instant checkedAt) {
    }

    public record FeedbackView(UUID id, UUID sessionId, UUID personId, Instant submittedAt, LocalDate dueAt,
                               boolean overdue) {
    }

    public record SummaryView(UUID id, UUID sessionId, UUID submittedBy, Instant submittedAt, LocalDate dueAt,
                              boolean overdue) {
    }

    public record StatsView(UUID planId, int sessionCount, int totalMinutes, int minSessionMinutes,
                            int maxSessionMinutes, int weeksCovered, int materialsTotal, int materialsMissing,
                            int feedbackExpected, int feedbackSubmitted, int feedbackOverdue, int summaryMissing,
                            List<String> warnings) {
    }
}