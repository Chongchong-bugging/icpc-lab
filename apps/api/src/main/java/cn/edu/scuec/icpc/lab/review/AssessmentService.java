package cn.edu.scuec.icpc.lab.review;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度/学期考核（FR-14）。规则发布后只读（改则新版本），运行只算原始指标与「处理建议」，
 * 正式结果必须由有权人员确认后才生效；确认后结果不可改写（历史不可改写红线）。
 */
@Service
public class AssessmentService {

    private final JdbcTemplate jdbc;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public AssessmentService(JdbcTemplate jdbc, ScopeGuard scopeGuard, CurrentUser currentUser,
                             AuditService auditService, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public record RuleView(UUID id, UUID termId, String name, int versionNo, String ruleJson, String status,
                           UUID publishedBy, java.time.OffsetDateTime publishedAt,
                           java.time.OffsetDateTime createdAt) {
    }

    public record CreateRuleCommand(UUID termId, String name, String ruleJson, boolean newVersion, String reason) {
    }

    public record RunView(UUID id, UUID ruleId, String ruleName, int ruleVersion, UUID semesterId, String periodType,
                          LocalDate periodStart, LocalDate periodEnd, String status, int resultCount,
                          UUID generatedBy, java.time.OffsetDateTime generatedAt, UUID confirmedBy,
                          java.time.OffsetDateTime confirmedAt, String note, List<String> warnings) {
    }

    public record ResultView(UUID id, UUID personId, String personName, int tasksDone, int tasksTotal,
                             BigDecimal attendanceRate, BigDecimal contestPoints, BigDecimal score, String level,
                             String suggestion) {
    }

    public record RunDetail(RunView run, List<ResultView> results) {
    }

    public List<RuleView> rules(UUID termId) {
        scopeGuard.requireAnyScope("member:read");
        String where = termId == null ? "" : " where term_id = ?";
        Object[] args = termId == null ? new Object[]{} : new Object[]{termId};
        return jdbc.query("""
                select id, term_id, name, version_no, rule_json, status, published_by, published_at, created_at
                  from assessment_rule
                """ + where + """
                 order by created_at desc, version_no desc
                """, (rs, i) -> new RuleView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("name"), rs.getInt("version_no"), rs.getString("rule_json"), rs.getString("status"),
                rs.getObject("published_by", UUID.class), rs.getObject("published_at", java.time.OffsetDateTime.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class)), args);
    }

    @Transactional
    public RuleView createRule(CreateRuleCommand command) {
        scopeGuard.requireGlobal("member:write");
        if (command.termId() == null || command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("ASSESSMENT_RULE_INVALID", "规则必须指定学期与名称");
        }
        validateRuleJson(command.ruleJson());
        Integer maxVersion = jdbc.queryForObject("""
                select coalesce(max(version_no), 0) from assessment_rule where term_id = ? and name = ?
                """, Integer.class, command.termId(), command.name());
        int version = (maxVersion == null ? 0 : maxVersion) + 1;
        if (!command.newVersion() && version > 1) {
            throw ApiException.conflict("ASSESSMENT_RULE_PUBLISHED", "同名规则已存在，请以新版本方式创建");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into assessment_rule (id, term_id, name, version_no, rule_json, status, created_by, updated_by)
                values (?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                """, id, command.termId(), command.name(), version, command.ruleJson(),
                currentUser.principal().personId(), currentUser.principal().personId());
        auditService.record("assessment.rule.create", "assessment_rule", id, null,
                "version=" + version, command.reason());
        return rule(id);
    }

    @Transactional
    public RuleView publishRule(UUID id, String reason) {
        scopeGuard.requireGlobal("member:write");
        RuleView rule = rule(id);
        if (!"DRAFT".equals(rule.status())) {
            throw ApiException.conflict("ASSESSMENT_RULE_PUBLISHED", "只有草稿规则可以发布");
        }
        jdbc.update("""
                update assessment_rule set status = 'PUBLISHED', published_by = ?, published_at = current_timestamp
                 where id = ?
                """, currentUser.principal().personId(), id);
        auditService.record("assessment.rule.publish", "assessment_rule", id, "DRAFT", "PUBLISHED", reason);
        return rule(id);
    }

    public List<RunView> runs(UUID semesterId) {
        scopeGuard.requireAnyScope("member:read");
        String where = semesterId == null ? "" : " where r.semester_id = ?";
        Object[] args = semesterId == null ? new Object[]{} : new Object[]{semesterId};
        return jdbc.query("""
                select r.id, r.rule_id, ru.name as rule_name, ru.version_no, r.semester_id, r.period_type,
                       r.period_start, r.period_end, r.status, r.result_count, r.generated_by, r.generated_at,
                       r.confirmed_by, r.confirmed_at, r.note
                  from assessment_run r
                  join assessment_rule ru on ru.id = r.rule_id
                """ + where + """
                 order by r.period_start desc, r.generated_at desc
                """, (rs, i) -> run(rs), args);
    }

    public RunDetail run(UUID runId) {
        scopeGuard.requireAnyScope("member:read");
        RunView run = runById(runId);
        List<ResultView> results = jdbc.query("""
                select r.id, r.person_id, p.name as person_name, r.tasks_done, r.tasks_total, r.attendance_rate,
                       r.contest_points, r.score, r.level, r.suggestion
                  from assessment_result r
                  join person p on p.id = r.person_id
                 where r.run_id = ?
                 order by r.score desc nulls last, p.name
                """, (rs, i) -> new ResultView(rs.getObject("id", UUID.class), rs.getObject("person_id", UUID.class),
                rs.getString("person_name"), rs.getInt("tasks_done"), rs.getInt("tasks_total"),
                rs.getBigDecimal("attendance_rate"), rs.getBigDecimal("contest_points"), rs.getBigDecimal("score"),
                rs.getString("level"), rs.getString("suggestion")), runId);
        return new RunDetail(run, results);
    }

    @Transactional
    public RunDetail generate(UUID ruleId, UUID semesterId, String periodType, LocalDate start, LocalDate end,
                              String note) {
        scopeGuard.requireGlobal("member:assess");
        RuleView rule = rule(ruleId);
        if (!"PUBLISHED".equals(rule.status())) {
            throw ApiException.conflict("ASSESSMENT_RULE_NOT_PUBLISHED", "只有已发布规则可以生成考核");
        }
        Semester semester = semester(semesterId);
        if (!semester.termId().equals(rule.termId())) {
            throw ApiException.badRequest("ASSESSMENT_SEMESTER_MISMATCH", "规则的学期与考核学期不一致");
        }
        JsonNode config = parse(rule.ruleJson());
        String type = periodType == null || periodType.isBlank() ? "SEMESTER" : periodType;
        if (!List.of("MONTHLY", "SEMESTER").contains(type)) {
            throw ApiException.badRequest("ASSESSMENT_PERIOD_INVALID", "考核周期只能是 MONTHLY/SEMESTER");
        }
        LocalDate periodStart = start != null ? start : semester.startDate();
        LocalDate periodEnd = end != null ? end : semester.endDate();
        if (periodStart == null || periodEnd == null || periodEnd.isBefore(periodStart)) {
            throw ApiException.badRequest("ASSESSMENT_PERIOD_INVALID", "考核周期必须包含有效的开始与结束日期");
        }
        Integer exists = jdbc.queryForObject("""
                select count(*) from assessment_run
                 where rule_id = ? and semester_id = ? and period_type = ? and period_start = ?
                """, Integer.class, ruleId, semesterId, type, periodStart);
        if (exists != null && exists > 0) {
            throw ApiException.conflict("ASSESSMENT_RUN_EXISTS", "该规则在同一周期已有考核运行");
        }
        UUID runId = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                insert into assessment_run (id, rule_id, semester_id, period_type, period_start, period_end, status,
                                            generated_by, note)
                values (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                """, runId, ruleId, semesterId, type, periodStart, periodEnd, actor, note);
        List<UUID> members = jdbc.queryForList("""
                select m.person_id from membership m where m.active_key is not null
                """, UUID.class);
        int count = 0;
        for (UUID personId : members) {
            Metric metric = metric(personId, rule.termId(), semesterId, periodStart, periodEnd);
            Result result = score(metric, config);
            jdbc.update("""
                    insert into assessment_result (id, run_id, person_id, tasks_done, tasks_total, attendance_rate,
                                                   contest_points, score, level, suggestion, raw_json)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), runId, personId, metric.tasksDone(), metric.tasksTotal(),
                    metric.attendanceRate(), metric.contestPoints(), result.score(), result.level(),
                    result.suggestion(), metric.rawJson());
            count++;
        }
        jdbc.update("update assessment_run set result_count = ? where id = ?", count, runId);
        auditService.record("assessment.run.generate", "assessment_run", runId, null,
                "period=" + periodStart + ".." + periodEnd + " results=" + count, note);
        return run(runId);
    }

    @Transactional
    public RunDetail confirm(UUID runId, String note) {
        scopeGuard.requireGlobal("member:write");
        RunView run = runById(runId);
        if (!"DRAFT".equals(run.status())) {
            throw ApiException.conflict("ASSESSMENT_RUN_CONFIRMED", "该考核已确认，结果不可改写");
        }
        jdbc.update("""
                update assessment_run set status = 'CONFIRMED', confirmed_by = ?, confirmed_at = current_timestamp,
                                         note = coalesce(?, note)
                 where id = ?
                """, currentUser.principal().personId(), note, runId);
        auditService.record("assessment.run.confirm", "assessment_run", runId, "DRAFT", "CONFIRMED", note);
        return run(runId);
    }

    // --- 计算 ---

    private record Metric(int tasksDone, int tasksTotal, BigDecimal attendanceRate, BigDecimal contestPoints,
                          String rawJson) {
    }

    private record Result(BigDecimal score, String level, String suggestion) {
    }

    private Metric metric(UUID personId, UUID termId, UUID semesterId, LocalDate start, LocalDate end) {
        Integer tasksTotal = jdbc.queryForObject("""
                select count(*) from task_completion tc
                  join task_assignment ta on ta.id = tc.assignment_id
                  join task t on t.id = ta.task_id
                 where ta.assignee_type = 'PERSON' and ta.assignee_id = ?
                   and t.due_at >= ? and t.due_at < ?
                """, Integer.class, personId, java.sql.Timestamp.valueOf(start.atStartOfDay()),
                java.sql.Timestamp.valueOf(end.plusDays(1).atStartOfDay()));
        Integer tasksDone = jdbc.queryForObject("""
                select count(*) from task_completion tc
                  join task_assignment ta on ta.id = tc.assignment_id
                  join task t on t.id = ta.task_id
                 where ta.assignee_type = 'PERSON' and ta.assignee_id = ? and tc.counted = true
                   and t.due_at >= ? and t.due_at < ?
                """, Integer.class, personId, java.sql.Timestamp.valueOf(start.atStartOfDay()),
                java.sql.Timestamp.valueOf(end.plusDays(1).atStartOfDay()));
        Integer attended = jdbc.queryForObject("""
                select count(*) from attendance_record r
                  join attendance_session s on s.id = r.session_id
                 where r.person_id = ? and r.state in ('PRESENT', 'LATE')
                   and s.start_at >= ? and s.start_at < ?
                """, Integer.class, personId, java.sql.Timestamp.valueOf(start.atStartOfDay()),
                java.sql.Timestamp.valueOf(end.plusDays(1).atStartOfDay()));
        Integer sessions = jdbc.queryForObject("""
                select count(*) from attendance_record r
                  join attendance_session s on s.id = r.session_id
                 where r.person_id = ? and s.start_at >= ? and s.start_at < ?
                """, Integer.class, personId, java.sql.Timestamp.valueOf(start.atStartOfDay()),
                java.sql.Timestamp.valueOf(end.plusDays(1).atStartOfDay()));
        Integer best = jdbc.queryForObject("""
                select coalesce(min(r.rank_no), 0) from contest_result r
                  join contest_registration g on g.id = r.registration_id
                  join contest c on c.id = r.contest_id
                 where r.status = 'PUBLISHED' and c.season_term_id = ?
                   and (g.person_id = ? or g.team_id in (select team_id from team_member
                                                        where person_id = ? and left_at is null))
                """, Integer.class, termId, personId, personId);
        BigDecimal rate = sessions == null || sessions == 0 ? null
                : BigDecimal.valueOf(attended == null ? 0 : attended)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(sessions), 2, RoundingMode.HALF_UP);
        BigDecimal points = best == null || best == 0 ? BigDecimal.ZERO
                : best <= 3 ? BigDecimal.valueOf(10) : best <= 10 ? BigDecimal.valueOf(5) : BigDecimal.valueOf(2);
        String raw = "{\"tasksTotal\":" + (tasksTotal == null ? 0 : tasksTotal)
                + ",\"tasksDone\":" + (tasksDone == null ? 0 : tasksDone)
                + ",\"sessions\":" + (sessions == null ? 0 : sessions)
                + ",\"attended\":" + (attended == null ? 0 : attended)
                + ",\"bestRank\":" + (best == null ? 0 : best) + "}";
        return new Metric(tasksDone == null ? 0 : tasksDone, tasksTotal == null ? 0 : tasksTotal, rate, points, raw);
    }

    private Result score(Metric metric, JsonNode config) {
        JsonNode weights = config.path("weights");
        double wTasks = weights.path("tasks").asDouble(0.4);
        double wAttendance = weights.path("attendance").asDouble(0.4);
        double wContest = weights.path("contest").asDouble(0.2);
        double total = wTasks + wAttendance + wContest;
        if (total <= 0) {
            throw ApiException.badRequest("ASSESSMENT_RULE_INVALID", "权重之和必须大于 0");
        }
        double taskRate = metric.tasksTotal() == 0 ? 0 : (double) metric.tasksDone() / metric.tasksTotal();
        double attendanceRate = metric.attendanceRate() == null ? 0 : metric.attendanceRate().doubleValue() / 100.0;
        double contestRate = metric.contestPoints().doubleValue() / 10.0;
        double weighted = (wTasks * taskRate + wAttendance * attendanceRate + wContest * contestRate) / total * 100.0;
        BigDecimal scoreValue = BigDecimal.valueOf(weighted).setScale(2, RoundingMode.HALF_UP);
        JsonNode thresholds = config.path("thresholds");
        double excellent = thresholds.path("excellent").asDouble(85);
        double good = thresholds.path("good").asDouble(70);
        double qualified = thresholds.path("qualified").asDouble(60);
        double observingBelow = config.path("observingBelow").asDouble(50);
        String level;
        String suggestion = null;
        if (scoreValue.doubleValue() >= excellent) {
            level = "EXCELLENT";
            suggestion = "建议纳入评优候选（仅建议，需按流程确认）";
        } else if (scoreValue.doubleValue() >= good) {
            level = "GOOD";
        } else if (scoreValue.doubleValue() >= qualified) {
            level = "QUALIFIED";
        } else if (scoreValue.doubleValue() >= observingBelow) {
            level = "OBSERVING";
            suggestion = "建议补充训练任务与出勤，观察一个周期（仅提示，不自动处理）";
        } else {
            level = "FAILED";
            suggestion = "未达标：建议谈话提醒并制定补训计划（仅建议，不自动处罚）";
        }
        if (metric.attendanceRate() == null) {
            suggestion = (suggestion == null ? "" : suggestion + "；") + "该周期无考勤记录，出勤率按 0 计";
        }
        return new Result(scoreValue, level, suggestion);
    }

    private void validateRuleJson(String ruleJson) {
        JsonNode config;
        try {
            config = parse(ruleJson);
        } catch (RuntimeException ex) {
            throw ApiException.badRequest("ASSESSMENT_RULE_INVALID", "规则 JSON 无法解析");
        }
        if (!config.isObject()) {
            throw ApiException.badRequest("ASSESSMENT_RULE_INVALID", "规则必须是 JSON 对象");
        }
        JsonNode thresholds = config.path("thresholds");
        double excellent = thresholds.path("excellent").asDouble(-1);
        double good = thresholds.path("good").asDouble(-1);
        double qualified = thresholds.path("qualified").asDouble(-1);
        if (excellent <= good || good <= qualified || qualified < 0) {
            throw ApiException.badRequest("ASSESSMENT_RULE_INVALID",
                    "阈值必须满足 excellent > good > qualified ≥ 0");
        }
    }

    private JsonNode parse(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            throw ApiException.badRequest("ASSESSMENT_RULE_INVALID", "规则 JSON 无法解析");
        }
    }

    private RuleView rule(UUID id) {
        List<RuleView> rows = jdbc.query("""
                select id, term_id, name, version_no, rule_json, status, published_by, published_at, created_at
                  from assessment_rule where id = ?
                """, (rs, i) -> new RuleView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("name"), rs.getInt("version_no"), rs.getString("rule_json"), rs.getString("status"),
                rs.getObject("published_by", UUID.class), rs.getObject("published_at", java.time.OffsetDateTime.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class)), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("考核规则不存在");
        }
        return rows.get(0);
    }

    private RunView runById(UUID id) {
        List<RunView> rows = jdbc.query("""
                select r.id, r.rule_id, ru.name as rule_name, ru.version_no, r.semester_id, r.period_type,
                       r.period_start, r.period_end, r.status, r.result_count, r.generated_by, r.generated_at,
                       r.confirmed_by, r.confirmed_at, r.note
                  from assessment_run r
                  join assessment_rule ru on ru.id = r.rule_id
                 where r.id = ?
                """, (rs, i) -> run(rs), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("考核运行不存在");
        }
        return rows.get(0);
    }

    private RunView run(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new RunView(rs.getObject("id", UUID.class), rs.getObject("rule_id", UUID.class),
                rs.getString("rule_name"), rs.getInt("version_no"), rs.getObject("semester_id", UUID.class),
                rs.getString("period_type"), rs.getObject("period_start", LocalDate.class),
                rs.getObject("period_end", LocalDate.class), rs.getString("status"), rs.getInt("result_count"),
                rs.getObject("generated_by", UUID.class), rs.getObject("generated_at", java.time.OffsetDateTime.class),
                rs.getObject("confirmed_by", UUID.class), rs.getObject("confirmed_at", java.time.OffsetDateTime.class),
                rs.getString("note"), List.of());
    }

    private Semester semester(UUID id) {
        List<Semester> rows = jdbc.query("""
                select id, term_id, code, name, start_date, end_date from semester where id = ?
                """, (rs, i) -> new Semester(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("code"), rs.getString("name"), rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class)), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("学期不存在");
        }
        return rows.get(0);
    }

    private record Semester(UUID id, UUID termId, String code, String name, LocalDate startDate, LocalDate endDate) {
    }
}