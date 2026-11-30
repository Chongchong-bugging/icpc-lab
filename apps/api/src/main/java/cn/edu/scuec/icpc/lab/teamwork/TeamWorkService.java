package cn.edu.scuec.icpc.lab.teamwork;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FR-20 团队知识点分工、个人任务进度、队长提醒与团队能力报告；FR-22 团队模拟赛（同一阵容）、赛前会议、赛后分析、
 * 比赛规则检查清单与「是否完成全程比赛」。
 */
@Service
public class TeamWorkService {

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public TeamWorkService(
            JdbcTemplate jdbc,
            CurrentUser currentUser,
            ScopeGuard scopeGuard,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public record DivisionCommand(UUID personId, List<UUID> categoryIds, String note) {}

    public record DivisionView(UUID id, UUID personId, String personName, UUID categoryId, String categoryName, String note) {}

    public record MemberProgress(
            UUID personId,
            String personName,
            long assigned,
            long completed,
            Double rate,
            List<String> categories,
            List<String> warnings) {}

    public record TeamReport(
            UUID teamId,
            String teamName,
            int memberCount,
            long assigned,
            long completed,
            Double rate,
            boolean divisionComplete,
            List<String> warnings,
            List<MemberProgress> members) {}

    public record MockCommand(
            UUID termId,
            UUID teamId,
            String name,
            Instant heldAt,
            boolean completed,
            boolean fullMatch,
            String formationNote,
            String scoreSummary,
            String reviewNote,
            List<UUID> formation,
            Map<String, Boolean> checklist,
            String meetingNote,
            String analysisNote) {}

    public record MockNotesCommand(String meetingNote, String analysisNote, String reviewNote) {}

    public record MockView(
            UUID id,
            UUID teamId,
            String teamName,
            String name,
            Instant heldAt,
            boolean completed,
            boolean fullMatch,
            String formationNote,
            String scoreSummary,
            String reviewNote,
            String meetingNote,
            String analysisNote,
            Map<String, Boolean> checklist,
            int formationSize,
            List<String> warnings) {}

    // ---------------------------------------------------------------- FR-20

    public List<DivisionView> divisions(UUID teamId) {
        scopeGuard.assertCanAccessTeam(teamId, "team:read");
        return jdbc.query(
                """
                select d.id, d.person_id, p.name as person_name, d.category_id, c.name as category_name, d.note
                  from team_division d
                  join person p on p.id = d.person_id
                  join algorithm_category c on c.id = d.category_id
                 where d.team_id = ?
                 order by p.name, c.name
                """,
                (rs, index) -> new DivisionView(
                        rs.getObject("id", UUID.class),
                        rs.getObject("person_id", UUID.class),
                        rs.getString("person_name"),
                        rs.getObject("category_id", UUID.class),
                        rs.getString("category_name"),
                        rs.getString("note")),
                teamId);
    }

    @Transactional
    public List<DivisionView> assignDivision(UUID teamId, DivisionCommand command) {
        
        if (command.personId() == null) {
            throw ApiException.badRequest("TEAM_DIVISION_INVALID", "缺少成员");
        }
        scopeGuard.assertCanAccessTeam(teamId, "team:manage");
        Integer inTeam = jdbc.queryForObject(
                "select count(*) from team_member where team_id = ? and person_id = ? and left_at is null",
                Integer.class,
                teamId,
                command.personId());
        if (inTeam == null || inTeam == 0) {
            throw ApiException.badRequest("TEAM_DIVISION_MEMBER_INVALID", "该成员不在队内");
        }
        List<UUID> categoryIds = command.categoryIds() == null ? List.of() : command.categoryIds();
        if (categoryIds.isEmpty()) {
            throw ApiException.badRequest("TEAM_DIVISION_INVALID", "至少选择一个知识点");
        }
        jdbc.update("delete from team_division where team_id = ? and person_id = ?", teamId, command.personId());
        for (UUID categoryId : new LinkedHashSet<>(categoryIds)) {
            Integer exists = jdbc.queryForObject(
                    "select count(*) from algorithm_category where id = ? and active = true",
                    Integer.class,
                    categoryId);
            if (exists == null || exists == 0) {
                throw ApiException.badRequest("TEAM_DIVISION_CATEGORY_INVALID", "知识点不存在或已停用");
            }
            jdbc.update(
                    """
                    insert into team_division (id, team_id, person_id, category_id, note, created_by)
                    values (?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(),
                    teamId,
                    command.personId(),
                    categoryId,
                    command.note(),
                    currentUser.principal().personId());
        }
        auditService.record(
                "team.division.assign",
                "team",
                teamId,
                null,
                Map.of("personId", command.personId().toString(), "categories", String.valueOf(categoryIds.size())),
                command.note());
        return divisions(teamId);
    }

    public TeamReport report(UUID teamId) {
        scopeGuard.assertCanAccessTeam(teamId, "team:read");
        String teamName = jdbc.queryForObject("select name from team where id = ?", String.class, teamId);
        List<Map<String, Object>> members = jdbc.queryForList(
                "select person_id from team_member where team_id = ? and left_at is null", teamId);
        List<MemberProgress> progress = new ArrayList<>();
        long totalAssigned = 0;
        long totalCompleted = 0;
        Set<String> covered = new LinkedHashSet<>();
        for (Map<String, Object> member : members) {
            UUID personId = (UUID) member.get("person_id");
            String personName = jdbc.queryForObject("select name from person where id = ?", String.class, personId);
            Long assigned = jdbc.queryForObject(
                    "select count(*) from task_assignment where assignee_type = 'PERSON' and assignee_id = ?",
                    Long.class,
                    personId);
            Long completed = jdbc.queryForObject(
                    """
                    select count(distinct tc.assignment_id)
                      from task_completion tc
                      join task_assignment ta on ta.id = tc.assignment_id
                     where ta.assignee_type = 'PERSON' and ta.assignee_id = ? and tc.counted = true
                    """,
                    Long.class,
                    personId);
            long assignedCount = assigned == null ? 0 : assigned;
            long completedCount = completed == null ? 0 : completed;
            totalAssigned += assignedCount;
            totalCompleted += completedCount;
            List<String> categories = jdbc.queryForList(
                    """
                    select c.name from team_division d join algorithm_category c on c.id = d.category_id
                     where d.team_id = ? and d.person_id = ? order by c.name
                    """,
                    String.class,
                    teamId,
                    personId);
            covered.addAll(categories);
            List<String> warnings = new ArrayList<>();
            if (assignedCount > 0 && completedCount == 0) {
                warnings.add("有任务未完成，队长可提醒");
            }
            progress.add(new MemberProgress(
                    personId,
                    personName,
                    assignedCount,
                    completedCount,
                    assignedCount == 0 ? null : Math.round(completedCount * 1000.0 / assignedCount) / 10.0,
                    categories,
                    warnings));
        }
        boolean divisionComplete = progress.stream().allMatch(item -> !item.categories().isEmpty());
        List<String> warnings = new ArrayList<>();
        if (!divisionComplete) {
            warnings.add("部分成员尚未分工知识点");
        }
        if (covered.size() < 3) {
            warnings.add("团队知识点覆盖较少（少于 3 个），建议补充分工");
        }
        return new TeamReport(
                teamId,
                teamName,
                progress.size(),
                totalAssigned,
                totalCompleted,
                totalAssigned == 0 ? null : Math.round(totalCompleted * 1000.0 / totalAssigned) / 10.0,
                divisionComplete,
                warnings,
                progress);
    }

    // ---------------------------------------------------------------- FR-22

    public List<MockView> mocks(UUID termId, UUID teamId) {
        scopeGuard.requireAnyScope("contest:read");
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1 = 1");
        if (termId != null) {
            where.append(" and m.term_id = ?");
            args.add(termId);
        }
        if (teamId != null) {
            where.append(" and m.team_id = ?");
            args.add(teamId);
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select m.* from team_mock m" + where + " order by m.held_at desc", args.toArray());
        return rows.stream().map(this::view).toList();
    }

    @Transactional
    public MockView createMock(MockCommand command) {
        scopeGuard.requireGlobal("contest:write");
        if (command.termId() == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "缺少学期参数");
        }
        if (command.teamId() == null || command.name() == null || command.name().isBlank() || command.heldAt() == null) {
            throw ApiException.badRequest("TEAM_MOCK_INVALID", "队伍、名称与时间均为必填");
        }
        Integer teamExists = jdbc.queryForObject(
                "select count(*) from team where id = ?", Integer.class, command.teamId());
        if (teamExists == null || teamExists == 0) {
            throw ApiException.notFound("队伍不存在");
        }
        String checklistJson = null;
        if (command.checklist() != null && !command.checklist().isEmpty()) {
            try {
                checklistJson = objectMapper.writeValueAsString(command.checklist());
            } catch (Exception ex) {
                throw ApiException.badRequest("TEAM_MOCK_INVALID", "检查清单格式不正确");
            }
        }
        String formationSnapshot = null;
        if (command.formation() != null && !command.formation().isEmpty()) {
            try {
                formationSnapshot = objectMapper.writeValueAsString(command.formation());
            } catch (Exception ex) {
                throw ApiException.badRequest("TEAM_MOCK_INVALID", "参赛阵容格式不正确");
            }
        }
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into team_mock (id, term_id, team_id, name, held_at, completed, formation_note,
                                       score_summary, review_note, created_by, meeting_note, analysis_note,
                                       checklist_json, formation_snapshot, full_match)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                command.termId(),
                command.teamId(),
                command.name().trim(),
                java.sql.Timestamp.from(command.heldAt()),
                command.completed(),
                command.formationNote(),
                command.scoreSummary(),
                command.reviewNote(),
                currentUser.principal().personId(),
                command.meetingNote(),
                command.analysisNote(),
                checklistJson,
                formationSnapshot,
                command.fullMatch());
        auditService.record(
                "team.mock.create",
                "team_mock",
                id,
                null,
                Map.of("teamId", command.teamId().toString(), "name", command.name().trim()),
                command.reviewNote());
        return view(jdbc.queryForMap("select * from team_mock where id = ?", id));
    }

    @Transactional
    public MockView updateNotes(UUID id, MockNotesCommand command) {
        scopeGuard.requireGlobal("contest:write");
        List<Map<String, Object>> rows = jdbc.queryForList("select * from team_mock where id = ?", id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("模拟赛不存在");
        }
        Map<String, Object> before = rows.get(0);
        jdbc.update(
                "update team_mock set meeting_note = ?, analysis_note = ?, review_note = ? where id = ?",
                command.meetingNote() == null ? before.get("meeting_note") : command.meetingNote(),
                command.analysisNote() == null ? before.get("analysis_note") : command.analysisNote(),
                command.reviewNote() == null ? before.get("review_note") : command.reviewNote(),
                id);
        auditService.record(
                "team.mock.notes",
                "team_mock",
                id,
                Map.of("reviewNote", String.valueOf(before.get("review_note"))),
                Map.of("reviewNote", String.valueOf(command.reviewNote())),
                null);
        return view(jdbc.queryForMap("select * from team_mock where id = ?", id));
    }

    private MockView view(Map<String, Object> row) {
        UUID id = (UUID) row.get("id");
        UUID teamId = (UUID) row.get("team_id");
        String teamName = jdbc.queryForObject("select name from team where id = ?", String.class, teamId);
        Map<String, Boolean> checklist = Map.of();
        if (row.get("checklist_json") != null) {
            try {
                checklist = objectMapper.readValue(
                        String.valueOf(row.get("checklist_json")),
                        objectMapper.getTypeFactory().constructMapType(Map.class, String.class, Boolean.class));
            } catch (Exception ex) {
                checklist = Map.of();
            }
        }
        List<UUID> formation = new ArrayList<>();
        if (row.get("formation_snapshot") != null) {
            try {
                formation = objectMapper.readValue(
                        String.valueOf(row.get("formation_snapshot")),
                        objectMapper.getTypeFactory().constructCollectionType(List.class, UUID.class));
            } catch (Exception ex) {
                formation = List.of();
            }
        }
        List<String> warnings = new ArrayList<>();
        if (!formation.isEmpty()) {
            List<UUID> roster = jdbc.queryForList(
                    "select person_id from team_member where team_id = ? and left_at is null",
                    UUID.class,
                    teamId);
            if (!new LinkedHashSet<>(roster).equals(new LinkedHashSet<>(formation))) {
                warnings.add("参赛阵容与当前队伍不一致（按 FR-22 记录为历史阵容）");
            }
        }
        if (!checklist.isEmpty() && checklist.containsValue(Boolean.FALSE)) {
            warnings.add("比赛规则检查清单仍有未完成项");
        }
        if (!Boolean.TRUE.equals(row.get("full_match"))) {
            warnings.add("本场未完成全程比赛，需在复盘中说明");
        }
        return new MockView(
                id,
                teamId,
                teamName,
                String.valueOf(row.get("name")),
                toInstant(row.get("held_at")),
                Boolean.TRUE.equals(row.get("completed")),
                Boolean.TRUE.equals(row.get("full_match")),
                row.get("formation_note") == null ? null : String.valueOf(row.get("formation_note")),
                row.get("score_summary") == null ? null : String.valueOf(row.get("score_summary")),
                row.get("review_note") == null ? null : String.valueOf(row.get("review_note")),
                row.get("meeting_note") == null ? null : String.valueOf(row.get("meeting_note")),
                row.get("analysis_note") == null ? null : String.valueOf(row.get("analysis_note")),
                checklist,
                formation.size(),
                warnings);
    }

    private static Instant toInstant(Object value) {
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        return null;
    }
}