package cn.edu.scuec.icpc.lab.ability;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 个人能力测评（FR-13）。维度取顶层算法分类（Q-P1-2-01），分数按 Q-P1-2-02 自动计算：
 * score = min(100, 20*sqrt(已完成主算法题目数)) + 10（有已发布成绩且名次 ≤ 3）；
 * 缺数据时 score/level 同时为空，前端显示「未评估」（FR-13 验收口径）。
 */
@Service
public class AbilityService {

    private static final int STRONG = 75;
    private static final int NORMAL = 40;

    private final JdbcTemplate jdbc;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;

    public AbilityService(JdbcTemplate jdbc, ScopeGuard scopeGuard, CurrentUser currentUser, AuditService auditService) {
        this.jdbc = jdbc;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
    }

    public record DimensionRow(UUID id, String code, String name, int problemsDone, Integer contestBest) {
    }

    public record ScoreView(UUID dimensionId, String dimensionCode, String dimensionName, BigDecimal score,
                            String level, int problemsDone, Integer contestBest, BigDecimal manualScore,
                            String evidence) {
    }

    public record AbilityReport(UUID personId, String personName, UUID termId, String termCode, String termName,
                                UUID assessmentId, LocalDate periodStart, LocalDate periodEnd, String method,
                                String status, BigDecimal overall, int assessedCount, List<String> warnings,
                                List<ScoreView> dimensions) {
    }

    public record AssessCommand(LocalDate periodStart, LocalDate periodEnd, String method, String note) {
    }

    public record ManualCommand(BigDecimal score, String evidence) {
    }

    /** 本人视图：优先返回最近一次已保存的测评，没有则给出未保存的实时预览（assessmentId 为空）。 */
    public AbilityReport mine(UUID termId) {
        return report(currentUser.principal().personId(), termId);
    }

    public AbilityReport report(UUID personId, UUID termId) {
        if (!personId.equals(currentUser.principal().personId())) {
            scopeGuard.requireGlobal("member:assess");
        }
        Term term = termId == null ? latestTerm() : term(termId);
        UUID effectiveTermId = term.id();
        List<DimensionRow> rows = compute(personId, effectiveTermId, null, null);
        var assessments = jdbc.query("""
                select id, period_start, period_end, method, status, overall, assessed_count
                  from ability_assessment
                 where person_id = ? and term_id = ?
                 order by period_start desc
                 limit 1
                """, (rs, i) -> new Object[]{
                rs.getObject("id", UUID.class),
                rs.getObject("period_start", LocalDate.class),
                rs.getObject("period_end", LocalDate.class),
                rs.getString("method"),
                rs.getString("status"),
                rs.getBigDecimal("overall"),
                rs.getInt("assessed_count")
        }, personId, effectiveTermId);
        String personName = jdbc.queryForObject("select name from person where id = ?", String.class, personId);
        if (assessments.isEmpty()) {
            List<ScoreView> view = new ArrayList<>();
            for (DimensionRow row : rows) {
                view.add(score(row, null, autoScore(row), evidence(row)));
            }
            return new AbilityReport(personId, personName, effectiveTermId, term.code(), term.name(), null, null, null,
                    "AUTO", "PREVIEW", average(view), assessed(view), previewWarnings(view, term), view);
        }
        Object[] a = assessments.get(0);
        UUID assessmentId = (UUID) a[0];
        List<ScoreView> view = scores(assessmentId);
        return new AbilityReport(personId, personName, effectiveTermId, term.code(), term.name(), assessmentId,
                (LocalDate) a[1], (LocalDate) a[2], (String) a[3], (String) a[4], (BigDecimal) a[5], (Integer) a[6],
                previewWarnings(view, term), view);
    }

    @Transactional
    public AbilityReport assess(UUID personId, UUID termId, AssessCommand command) {
        scopeGuard.requireGlobal("member:assess");
        UUID actor = currentUser.principal().personId();
        if (termId == null) {
            List<UUID> termIds = jdbc.query("""
                    select term_id from membership where person_id = ? and active_key is not null limit 1
                    """, (rs, i) -> rs.getObject("term_id", UUID.class), personId);
            termId = termIds.isEmpty() ? null : termIds.get(0);
        }
        if (termId == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "该会员没有有效学期归属，无法测评");
        }
        LocalDate[] period = period(command);
        List<DimensionRow> rows = compute(personId, termId, period[0], period[1]);
        UUID id = UUID.randomUUID();
        String method = command.method() == null || command.method().isBlank() ? "AUTO" : command.method();
        if (!List.of("AUTO", "MANUAL", "MIXED").contains(method)) {
            throw ApiException.badRequest("ABILITY_METHOD_INVALID", "测评方式只能是 AUTO/MANUAL/MIXED");
        }
        jdbc.update("""
                insert into ability_assessment (id, person_id, term_id, period_start, period_end, method, status, note,
                                                created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?)
                """, id, personId, termId, period[0], period[1], method, command.note(), actor, actor);
        insertScores(id, rows);
        auditService.record("ability.assess", "ability_assessment", id, null, "person=" + personId, command.note());
        return report(personId, termId);
    }

    @Transactional
    public ScoreView manualScore(UUID assessmentId, UUID dimensionId, ManualCommand command) {
        scopeGuard.requireGlobal("member:assess");
        Object[] assessment = requireAssessment(assessmentId);
        if ("CONFIRMED".equals(assessment[1])) {
            throw ApiException.conflict("ABILITY_ASSESSMENT_CONFIRMED", "已确认的测评不可修改，请新建一次测评");
        }
        Integer exists = jdbc.queryForObject("""
                select count(*) from ability_score where assessment_id = ? and dimension_id = ?
                """, Integer.class, assessmentId, dimensionId);
        if (exists == null || exists == 0) {
            List<DimensionRow> rows = compute((UUID) assessment[2], (UUID) assessment[3],
                    (LocalDate) assessment[4], (LocalDate) assessment[5]);
            DimensionRow row = rows.stream().filter(r -> r.id().equals(dimensionId)).findFirst()
                    .orElseThrow(() -> ApiException.notFound("维度不在顶层算法分类中"));
            insertScore(assessmentId, row);
        }
        BigDecimal manual = command.score();
        if (manual != null && (manual.compareTo(BigDecimal.ZERO) < 0 || manual.compareTo(BigDecimal.valueOf(100)) > 0)) {
            throw ApiException.badRequest("ABILITY_SCORE_INVALID", "人工分必须在 0–100 之间");
        }
        Integer problemsDone = jdbc.queryForObject("""
                select problems_done from ability_score where assessment_id = ? and dimension_id = ?
                """, Integer.class, assessmentId, dimensionId);
        Integer contestBest = jdbc.queryForObject("""
                select contest_best from ability_score where assessment_id = ? and dimension_id = ?
                """, Integer.class, assessmentId, dimensionId);
        DimensionRow row = new DimensionRow(dimensionId, null, null, problemsDone == null ? 0 : problemsDone, contestBest);
        BigDecimal score = manual != null ? manual : autoScore(row);
        jdbc.update("""
                update ability_score set manual_score = ?, score = ?, level = ?, evidence = ?
                 where assessment_id = ? and dimension_id = ?
                """, manual, score, level(score),
                command.evidence() == null || command.evidence().isBlank() ? evidence(row) : command.evidence(),
                assessmentId, dimensionId);
        jdbc.update("update ability_assessment set method = 'MIXED', updated_by = ? where id = ?",
                currentUser.principal().personId(), assessmentId);
        auditService.record("ability.score.manual", "ability_assessment", assessmentId, null,
                "dimension=" + dimensionId + " score=" + score, command.evidence());
        return scores(assessmentId).stream().filter(s -> s.dimensionId().equals(dimensionId)).findFirst().orElseThrow();
    }

    @Transactional
    public AbilityReport confirm(UUID assessmentId, String note) {
        scopeGuard.requireGlobal("member:assess");
        Object[] assessment = requireAssessment(assessmentId);
        if ("CONFIRMED".equals(assessment[1])) {
            throw ApiException.conflict("ABILITY_ASSESSMENT_CONFIRMED", "该测评已确认");
        }
        List<ScoreView> view = scores(assessmentId);
        jdbc.update("""
                update ability_assessment
                   set status = 'CONFIRMED', assessed_count = ?, overall = ?, confirmed_by = ?,
                       confirmed_at = current_timestamp, note = coalesce(?, note), updated_by = ?
                 where id = ?
                """, assessed(view), average(view), currentUser.principal().personId(), note,
                currentUser.principal().personId(), assessmentId);
        auditService.record("ability.confirm", "ability_assessment", assessmentId, null, "status=CONFIRMED", note);
        return report((UUID) assessment[2], (UUID) assessment[3]);
    }

    // --- 计算 ---

    private List<DimensionRow> compute(UUID personId, UUID termId, LocalDate from, LocalDate to) {
        String completionFilter = from == null ? "" : " and coalesce(tc.verified_at, tc.updated_at) >= ? "
                + "and coalesce(tc.verified_at, tc.updated_at) < ? ";
        String sql = """
                select cat.id, cat.code, cat.name,
                       (select count(*) from task_completion tc
                          join task_assignment ta on ta.id = tc.assignment_id
                          join problem_algorithm pa on pa.problem_id = tc.problem_id and pa.is_primary = true
                         where ta.assignee_type = 'PERSON' and ta.assignee_id = ? and tc.counted = true
                           and (pa.category_id = cat.id
                                or pa.category_id in (select id from algorithm_category where parent_id = cat.id))
                """ + completionFilter + """
                       ) as problems_done,
                       (select min(r.rank_no) from contest_result r
                          join contest_registration g on g.id = r.registration_id
                          join contest c on c.id = r.contest_id
                         where r.status = 'PUBLISHED' and c.season_term_id = ?
                           and (g.person_id = ?
                                or g.team_id in (select team_id from team_member
                                                  where person_id = ? and left_at is null))
                       ) as contest_best
                  from algorithm_category cat
                 where cat.parent_id is null and cat.active = true
                 order by coalesce(cat.sort_order, 999), cat.name
                """;
        List<Object> args = new ArrayList<>();
        args.add(personId);
        if (from != null) {
            args.add(java.sql.Timestamp.valueOf(from.atStartOfDay()));
            args.add(java.sql.Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
        }
        args.add(termId);
        args.add(personId);
        args.add(personId);
        return jdbc.query(sql, (rs, i) -> new DimensionRow(
                rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getInt("problems_done"), (Integer) rs.getObject("contest_best", Integer.class)), args.toArray());
    }

    private void insertScores(UUID assessmentId, List<DimensionRow> rows) {
        for (DimensionRow row : rows) {
            insertScore(assessmentId, row);
        }
    }

    private void insertScore(UUID assessmentId, DimensionRow row) {
        BigDecimal score = autoScore(row);
        jdbc.update("""
                insert into ability_score (id, assessment_id, dimension_id, score, level, problems_done, contest_best,
                                           evidence)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), assessmentId, row.id(), score, level(score), row.problemsDone(),
                row.contestBest(), evidence(row));
    }

    private static BigDecimal autoScore(DimensionRow row) {
        boolean contestBonus = row.contestBest() != null && row.contestBest() <= 3;
        if (row.problemsDone() == 0 && !contestBonus) {
            return null;
        }
        double base = 20.0 * Math.sqrt(row.problemsDone());
        double total = Math.min(100.0, base + (contestBonus ? 10.0 : 0.0));
        return BigDecimal.valueOf(total).setScale(2, RoundingMode.HALF_UP);
    }

    private static String level(BigDecimal score) {
        if (score == null) {
            return null;
        }
        if (score.compareTo(BigDecimal.valueOf(STRONG)) >= 0) {
            return "STRONG";
        }
        if (score.compareTo(BigDecimal.valueOf(NORMAL)) >= 0) {
            return "NORMAL";
        }
        return "WEAK";
    }

    private static String evidence(DimensionRow row) {
        if (row.problemsDone() == 0 && row.contestBest() == null) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        if (row.problemsDone() > 0) {
            text.append("已完成题目 ").append(row.problemsDone()).append(" 道");
        }
        if (row.contestBest() != null) {
            if (!text.isEmpty()) {
                text.append("；");
            }
            text.append("最佳名次 ").append(row.contestBest());
        }
        return text.toString();
    }

    private static ScoreView score(DimensionRow row, UUID dimensionIdOverride, BigDecimal score, String evidence) {
        return new ScoreView(row.id(), row.code(), row.name(), score, level(score), row.problemsDone(),
                row.contestBest(), null, evidence);
    }

    private static BigDecimal average(List<ScoreView> view) {
        List<BigDecimal> values = view.stream().map(ScoreView::score).filter(java.util.Objects::nonNull).toList();
        if (values.isEmpty()) {
            return null;
        }
        BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP);
    }

    private static int assessed(List<ScoreView> view) {
        return (int) view.stream().filter(s -> s.score() != null).count();
    }

    private static List<String> previewWarnings(List<ScoreView> view, Term term) {
        List<String> warnings = new ArrayList<>();
        long missing = view.stream().filter(s -> s.score() == null).count();
        if (missing > 0) {
            warnings.add("有 " + missing + " 个维度缺少题目或比赛证据，已标为未评估（仅提示，不参与评分）");
        }
        if (term.endDate() != null && LocalDate.now().isAfter(term.endDate())) {
            warnings.add("学期已结束，请确认测评结果是否需要归档");
        }
        return warnings;
    }

    private List<ScoreView> scores(UUID assessmentId) {
        return jdbc.query("""
                select s.dimension_id, cat.code, cat.name, s.score, s.level, s.problems_done, s.contest_best,
                       s.manual_score, s.evidence
                  from ability_score s
                  join algorithm_category cat on cat.id = s.dimension_id
                 where s.assessment_id = ?
                 order by coalesce(cat.sort_order, 999), cat.name
                """, (rs, i) -> new ScoreView(
                rs.getObject("dimension_id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getBigDecimal("score"), rs.getString("level"), rs.getInt("problems_done"),
                (Integer) rs.getObject("contest_best", Integer.class), rs.getBigDecimal("manual_score"),
                rs.getString("evidence")), assessmentId);
    }

    private Object[] requireAssessment(UUID assessmentId) {
        List<Object[]> rows = jdbc.query("""
                select id, status, person_id, term_id, period_start, period_end
                  from ability_assessment where id = ?
                """, (rs, i) -> new Object[]{
                rs.getObject("id", UUID.class), rs.getString("status"), rs.getObject("person_id", UUID.class),
                rs.getObject("term_id", UUID.class), rs.getObject("period_start", LocalDate.class),
                rs.getObject("period_end", LocalDate.class)}, assessmentId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("测评不存在");
        }
        return rows.get(0);
    }

    private static LocalDate[] period(AssessCommand command) {
        LocalDate start = command.periodStart();
        LocalDate end = command.periodEnd();
        if (start == null || end == null) {
            throw ApiException.badRequest("ABILITY_PERIOD_INVALID", "测评周期必须包含开始与结束日期");
        }
        if (end.isBefore(start)) {
            throw ApiException.badRequest("ABILITY_PERIOD_INVALID", "测评周期结束日期不能早于开始日期");
        }
        if (end.isAfter(start.plusDays(400))) {
            throw ApiException.badRequest("ABILITY_PERIOD_INVALID", "测评周期不能超过 400 天");
        }
        return new LocalDate[]{start, end};
    }

    private Term latestTerm() {
        List<Term> terms = jdbc.query("""
                select id, code, name, start_date, end_date from term order by start_date desc limit 1
                """, (rs, i) -> new Term(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getObject("start_date", LocalDate.class), rs.getObject("end_date", LocalDate.class)));
        if (terms.isEmpty()) {
            throw ApiException.notFound("学期不存在");
        }
        return terms.get(0);
    }

    private Term term(UUID termId) {
        if (termId == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "缺少学期参数");
        }
        List<Term> terms = jdbc.query("""
                select id, code, name, start_date, end_date from term where id = ?
                """, (rs, i) -> new Term(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getObject("start_date", LocalDate.class), rs.getObject("end_date", LocalDate.class)), termId);
        if (terms.isEmpty()) {
            throw ApiException.notFound("学期不存在");
        }
        return terms.get(0);
    }

    private record Term(UUID id, String code, String name, LocalDate startDate, LocalDate endDate) {
    }
}