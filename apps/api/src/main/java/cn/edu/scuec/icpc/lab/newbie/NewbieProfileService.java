package cn.edu.scuec.icpc.lab.newbie;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 新生综合评价、内部选拔与潜力档案（FR-16 / FR-17）。
 * 选拔按 BR-08「约 15 名」给出 12–18 的建议区间：超出只提示、由有权人员确认，不自动锁定名单。
 */
@Service
public class NewbieProfileService {

    private static final int RECOMMENDED_MIN = 12;
    private static final int RECOMMENDED_MAX = 18;
    private static final int AUTO_SELECT = 15;

    private final JdbcTemplate jdbc;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;

    public NewbieProfileService(JdbcTemplate jdbc, ScopeGuard scopeGuard, CurrentUser currentUser,
                                AuditService auditService) {
        this.jdbc = jdbc;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
    }

    public record EvaluationView(UUID id, UUID personId, UUID termId, String potentialLevel, String comment,
                                 UUID evaluatorPersonId, String evaluatorName, String evaluatorDepartment,
                                 java.time.OffsetDateTime createdAt) {
    }

    public record SelectionView(UUID id, UUID termId, String name, LocalDate heldOn, String note,
                                List<EntryView> entries, List<String> warnings) {
    }

    public record EntryView(UUID id, UUID personId, String personName, Integer rankNo, java.math.BigDecimal score,
                            boolean selected, String note) {
    }

    public record DevelopmentView(UUID id, UUID personId, UUID termId, String department, String category,
                                  String content, LocalDate recordDate, UUID createdBy,
                                  java.time.OffsetDateTime createdAt) {
    }

    public record PotentialView(UUID personId, String personName, UUID termId, List<EvaluationView> evaluations,
                                List<EntryView> selections, List<String> contestAchievements,
                                List<DevelopmentView> developments, String recommendation, List<String> warnings) {
    }

    public record EvaluateCommand(UUID termId, String potentialLevel, String comment, String department) {
    }

    public record CreateSelectionCommand(UUID termId, String name, LocalDate heldOn, String note) {
    }

    public record EntryCommand(UUID personId, Integer rankNo, java.math.BigDecimal score, String note) {
    }

    public record DevelopmentCommand(UUID termId, String department, String category, String content,
                                     LocalDate recordDate) {
    }

    public List<EvaluationView> evaluations(UUID personId, UUID termId) {
        scopeGuard.requireAnyScope("member:read");
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where e.person_id = ?");
        args.add(personId);
        if (termId != null) {
            where.append(" and e.term_id = ?");
            args.add(termId);
        }
        return jdbc.query("""
                select e.id, e.person_id, e.term_id, e.potential_level, e.comment, e.evaluator_person_id,
                       p.name as evaluator_name, e.evaluator_department, e.created_at
                  from newbie_evaluation e
                  join person p on p.id = e.evaluator_person_id
                """ + where + " order by e.created_at desc", (rs, i) -> evaluation(rs), args.toArray());
    }

    @Transactional
    public EvaluationView evaluate(UUID personId, EvaluateCommand command) {
        scopeGuard.requireAnyScope("member:read");
        if (command.termId() == null) {
            throw ApiException.badRequest("NEWBIE_EVALUATION_INVALID", "评价必须指定学期");
        }
        String level = command.potentialLevel();
        if (level == null || !List.of("HIGH", "NORMAL", "LOW").contains(level)) {
            throw ApiException.badRequest("NEWBIE_EVALUATION_INVALID", "潜力等级只能是 HIGH/NORMAL/LOW");
        }
        UUID evaluator = currentUser.principal().personId();
        Integer exists = jdbc.queryForObject("""
                select count(*) from newbie_evaluation where person_id = ? and term_id = ? and evaluator_person_id = ?
                """, Integer.class, personId, command.termId(), evaluator);
        if (exists != null && exists > 0) {
            throw ApiException.conflict("NEWBIE_EVALUATION_EXISTS", "同一评价人在该学期已评价过该新生");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into newbie_evaluation (id, person_id, term_id, potential_level, comment, evaluator_person_id,
                                               evaluator_department)
                values (?, ?, ?, ?, ?, ?, ?)
                """, id, personId, command.termId(), level, command.comment(), evaluator, command.department());
        auditService.record("newbie.evaluation.create", "newbie_evaluation", id, null, "level=" + level, null);
        return jdbc.query("""
                select e.id, e.person_id, e.term_id, e.potential_level, e.comment, e.evaluator_person_id,
                       p.name as evaluator_name, e.evaluator_department, e.created_at
                  from newbie_evaluation e
                  join person p on p.id = e.evaluator_person_id
                 where e.id = ?
                """, (rs, i) -> evaluation(rs), id).get(0);
    }

    public List<SelectionView> selections(UUID termId) {
        scopeGuard.requireAnyScope("member:read");
        List<Object> args = new ArrayList<>();
        String where = "";
        if (termId != null) {
            where = " where s.term_id = ?";
            args.add(termId);
        }
        List<Object[]> rows = jdbc.query("""
                select s.id, s.term_id, s.name, s.held_on, s.note
                  from newbie_selection s
                """ + where + " order by s.held_on desc nulls last, s.created_at desc",
                (rs, i) -> new Object[]{rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                        rs.getString("name"), rs.getObject("held_on", LocalDate.class), rs.getString("note")},
                args.toArray());
        List<SelectionView> views = new ArrayList<>();
        for (Object[] row : rows) {
            views.add(view(row));
        }
        return views;
    }

    @Transactional
    public SelectionView createSelection(CreateSelectionCommand command) {
        scopeGuard.requireGlobal("member:assess");
        if (command.termId() == null || command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("NEWBIE_SELECTION_INVALID", "选拔必须指定学期与名称");
        }
        Integer exists = jdbc.queryForObject("""
                select count(*) from newbie_selection where term_id = ? and name = ?
                """, Integer.class, command.termId(), command.name());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("NEWBIE_SELECTION_EXISTS", "同学期已有同名选拔");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into newbie_selection (id, term_id, name, held_on, note, created_by)
                values (?, ?, ?, ?, ?, ?)
                """, id, command.termId(), command.name(), command.heldOn(), command.note(),
                currentUser.principal().personId());
        auditService.record("newbie.selection.create", "newbie_selection", id, null, null, null);
        return selection(id);
    }

    @Transactional
    public SelectionView addEntry(UUID selectionId, EntryCommand command) {
        scopeGuard.requireGlobal("member:assess");
        SelectionView selection = selection(selectionId);
        if (command.personId() == null) {
            throw ApiException.badRequest("NEWBIE_SELECTION_INVALID", "必须指定参赛新生");
        }
        Integer exists = jdbc.queryForObject("""
                select count(*) from newbie_selection_entry where selection_id = ? and person_id = ?
                """, Integer.class, selectionId, command.personId());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("NEWBIE_SELECTION_ENTRY_EXISTS", "该新生已在本场选拔中");
        }
        jdbc.update("""
                insert into newbie_selection_entry (id, selection_id, person_id, rank_no, score, selected, note)
                values (?, ?, ?, ?, ?, false, ?)
                """, UUID.randomUUID(), selectionId, command.personId(), command.rankNo(), command.score(),
                command.note());
        auditService.record("newbie.selection.entry", "newbie_selection", selectionId, null,
                "person=" + command.personId(), null);
        return selection(selectionId);
    }

    /** 按名次/分数取前 15 名建议入选（12–18 之外只提示），最终由有权人员确认。 */
    @Transactional
    public SelectionView confirmSelection(UUID selectionId, boolean applyRecommended, String note) {
        scopeGuard.requireGlobal("member:write");
        SelectionView selection = selection(selectionId);
        if (applyRecommended) {
            jdbc.update("update newbie_selection_entry set selected = false where selection_id = ?", selectionId);
            List<UUID> entries = jdbc.queryForList("""
                    select id from newbie_selection_entry
                     where selection_id = ?
                     order by coalesce(rank_no, 9999), score desc nulls last
                     limit ?
                    """, UUID.class, selectionId, AUTO_SELECT);
            for (UUID entryId : entries) {
                jdbc.update("update newbie_selection_entry set selected = true where id = ?", entryId);
            }
        }
        auditService.record("newbie.selection.confirm", "newbie_selection", selectionId, null,
                "applyRecommended=" + applyRecommended, note);
        return selection(selectionId);
    }

    public List<DevelopmentView> developments(UUID personId, UUID termId) {
        scopeGuard.requireAnyScope("member:read");
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where d.person_id = ?");
        args.add(personId);
        if (termId != null) {
            where.append(" and d.term_id = ?");
            args.add(termId);
        }
        return jdbc.query("""
                select d.id, d.person_id, d.term_id, d.department, d.category, d.content, d.record_date, d.created_by,
                       d.created_at
                  from development_record d
                """ + where + " order by d.record_date desc", (rs, i) -> new DevelopmentView(
                rs.getObject("id", UUID.class), rs.getObject("person_id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("department"), rs.getString("category"), rs.getString("content"),
                rs.getObject("record_date", LocalDate.class), rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class)), args.toArray());
    }

    @Transactional
    public DevelopmentView addDevelopment(UUID personId, DevelopmentCommand command) {
        scopeGuard.requireAnyScope("member:read");
        if (command.termId() == null || command.content() == null || command.content().isBlank()) {
            throw ApiException.badRequest("DEVELOPMENT_RECORD_INVALID", "发展记录必须指定学期与内容");
        }
        String category = command.category() == null ? "OTHER" : command.category();
        if (!List.of("PROJECT", "SERVICE", "CONTRIBUTION", "OTHER").contains(category)) {
            throw ApiException.badRequest("DEVELOPMENT_RECORD_INVALID",
                    "发展记录类别只能是 PROJECT/SERVICE/CONTRIBUTION/OTHER");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into development_record (id, person_id, term_id, department, category, content, record_date,
                                                created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, personId, command.termId(), command.department(), category, command.content(),
                command.recordDate() == null ? LocalDate.now() : command.recordDate(),
                currentUser.principal().personId());
        auditService.record("newbie.development.create", "development_record", id, null,
                "person=" + personId, null);
        return new DevelopmentView(id, personId, command.termId(), command.department(), category, command.content(),
                command.recordDate() == null ? LocalDate.now() : command.recordDate(),
                currentUser.principal().personId(), java.time.OffsetDateTime.now());
    }

    /** 潜力档案：评价 + 选拔 + 比赛成绩 + 非竞赛发展记录，全部可追溯。 */
    public PotentialView potential(UUID personId, UUID termId) {
        scopeGuard.requireAnyScope("member:read");
        String personName = jdbc.queryForObject("select name from person where id = ?", String.class, personId);
        List<EvaluationView> evaluations = evaluations(personId, termId);
        List<Object> entryArgs = new ArrayList<>();
        entryArgs.add(personId);
        StringBuilder entryWhere = new StringBuilder("");
        if (termId != null) {
            entryWhere.append(" and s.term_id = ?");
            entryArgs.add(termId);
        }
        List<EntryView> entries = jdbc.query("""
                select e.id, e.person_id, p.name as person_name, e.rank_no, e.score, e.selected, e.note
                  from newbie_selection_entry e
                  join person p on p.id = e.person_id
                  join newbie_selection s on s.id = e.selection_id
                 where e.person_id = ?
                """ + entryWhere + " order by e.rank_no", (rs, i) -> entry(rs), entryArgs.toArray());
        List<String> achievements = jdbc.query("""
                select coalesce(r.award, '名次 ' || r.rank_no) || ' · ' || c.name as line
                  from contest_result r
                  join contest c on c.id = r.contest_id
                  join contest_registration g on g.id = r.registration_id
                 where r.status = 'PUBLISHED' and c.season_term_id = ?
                   and (g.person_id = ? or g.team_id in (select team_id from team_member
                                                        where person_id = ? and left_at is null))
                 order by r.rank_no nulls last
                """, (rs, i) -> rs.getString("line"), termId, personId, personId);
        List<DevelopmentView> developments = developments(personId, termId);
        List<String> warnings = new ArrayList<>();
        boolean highPotential = evaluations.stream().anyMatch(e -> "HIGH".equals(e.potentialLevel()));
        boolean selected = entries.stream().anyMatch(EntryView::selected);
        String recommendation;
        if (highPotential || selected) {
            recommendation = "建议进入拔高指导小组候选（BR-08 约 15 名，最终名单由部长确认）";
        } else if (!evaluations.isEmpty()) {
            recommendation = "建议继续观察一个周期，补齐训练任务与考勤后再评估";
        } else {
            recommendation = "暂无评价与选拔记录，建议由开发部/办公室补充评价";
            warnings.add("尚未收集到任何评价或选拔记录");
        }
        if (achievements.isEmpty()) {
            warnings.add("暂无已发布比赛成绩（仅提示，不影响档案记录）");
        }
        return new PotentialView(personId, personName, termId, evaluations, entries, achievements, developments,
                recommendation, warnings);
    }

    private List<EntryView> entries(UUID selectionId) {
        return jdbc.query("""
                select e.id, e.person_id, p.name as person_name, e.rank_no, e.score, e.selected, e.note
                  from newbie_selection_entry e
                  join person p on p.id = e.person_id
                 where e.selection_id = ?
                 order by coalesce(e.rank_no, 9999), e.score desc nulls last
                """, (rs, i) -> entry(rs), selectionId);
    }

    private SelectionView selection(UUID id) {
        List<Object[]> rows = jdbc.query("""
                select s.id, s.term_id, s.name, s.held_on, s.note
                  from newbie_selection s where s.id = ?
                """, (rs, i) -> new Object[]{rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("name"), rs.getObject("held_on", LocalDate.class), rs.getString("note")}, id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("选拔不存在");
        }
        return view(rows.get(0));
    }

    private SelectionView view(Object[] row) {
        UUID id = (UUID) row[0];
        List<EntryView> entries = entries(id);
        long count = entries.stream().filter(EntryView::selected).count();
        List<String> warnings = new ArrayList<>();
        if (count < RECOMMENDED_MIN) {
            warnings.add("入选 " + count + " 人，少于 BR-08 建议的约 15 人（" + RECOMMENDED_MIN + "–"
                    + RECOMMENDED_MAX + "），可说明原因后继续");
        }
        if (count > RECOMMENDED_MAX) {
            warnings.add("入选 " + count + " 人，多于 BR-08 建议的约 15 人（" + RECOMMENDED_MIN + "–"
                    + RECOMMENDED_MAX + "），可说明原因后继续");
        }
        return new SelectionView(id, (UUID) row[1], (String) row[2], (LocalDate) row[3], (String) row[4], entries,
                warnings);
    }

    private EntryView entry(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new EntryView(rs.getObject("id", UUID.class), rs.getObject("person_id", UUID.class),
                rs.getString("person_name"), (Integer) rs.getObject("rank_no", Integer.class),
                rs.getBigDecimal("score"), rs.getBoolean("selected"), rs.getString("note"));
    }

    private EvaluationView evaluation(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new EvaluationView(rs.getObject("id", UUID.class), rs.getObject("person_id", UUID.class),
                rs.getObject("term_id", UUID.class), rs.getString("potential_level"), rs.getString("comment"),
                rs.getObject("evaluator_person_id", UUID.class), rs.getString("evaluator_name"),
                rs.getString("evaluator_department"),
                rs.getObject("created_at", java.time.OffsetDateTime.class));
    }
}