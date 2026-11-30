package cn.edu.scuec.icpc.lab.problemset;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 题单与训练资料（FR-08）：按对象（个人/指导小组/队伍）分配、发布后冻结版本、保留历史快照。
 */
@Service
public class ProblemSetService {

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public ProblemSetService(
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

    public record CreateCommand(UUID termId, String name, String description, List<UUID> problemIds, String reason) {}

    public record UpdateCommand(String name, String description, List<UUID> problemIds, String reason) {}

    public record AssignCommand(String targetType, UUID targetId, String note) {}

    public record ItemView(UUID problemId, String problemCode, String problemTitle, int sortOrder, String note) {}

    public record AssignmentView(
            UUID id, String targetType, UUID targetId, String targetName, String note, OffsetDateTime createdAt) {}

    public record VersionView(int versionNo, String reason, OffsetDateTime createdAt, String snapshot) {}

    public record SetView(
            UUID id,
            UUID termId,
            String name,
            String description,
            String status,
            int versionNo,
            Instant publishedAt,
            List<ItemView> items,
            List<AssignmentView> assignments) {}

    public List<SetView> list(UUID termId) {
        scopeGuard.requireAnyScope("problem:read");
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1 = 1");
        if (termId != null) {
            where.append(" and s.term_id = ?");
            args.add(termId);
        }
        List<Map<String, Object>> rows =
                jdbc.queryForList("select s.* from problem_set s" + where + " order by s.created_at desc", args.toArray());
        return rows.stream().map(this::view).toList();
    }

    public SetView get(UUID id) {
        scopeGuard.requireAnyScope("problem:read");
        return view(requireRow(id));
    }

    /** 我的题单：直接分配给我、分配给我所在队伍，或（题单发布后）分配给指导小组的题单。 */
    public List<SetView> mine() {
        scopeGuard.requireAnyScope("problem:read");
        UUID actor = currentUser.principal().personId();
        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select s.* from problem_set s
                 where s.status = 'PUBLISHED'
                   and exists (
                     select 1 from problem_set_assignment a
                      where a.set_id = s.id
                        and (a.target_type = 'PERSON' and a.target_id = ?
                             or a.target_type = 'TEAM' and a.target_id in
                                (select team_id from team_member where person_id = ? and left_at is null)))
                 order by s.published_at desc
                """,
                actor,
                actor);
        return rows.stream().map(this::view).toList();
    }

    @Transactional
    public SetView create(CreateCommand command) {
        scopeGuard.requireGlobal("problem:write");
        if (command.termId() == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "缺少学期参数");
        }
        if (command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("PROBLEM_SET_INVALID", "题单名称不能为空");
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from problem_set where term_id = ? and name = ?",
                Integer.class,
                command.termId(),
                command.name().trim());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("PROBLEM_SET_EXISTS", "同学期已存在同名题单");
        }
        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update(
                """
                insert into problem_set (id, term_id, name, description, status, version_no, created_by, updated_by)
                values (?, ?, ?, ?, 'DRAFT', 1, ?, ?)
                """,
                id,
                command.termId(),
                command.name().trim(),
                command.description(),
                actor,
                actor);
        replaceItems(id, command.problemIds());
        auditService.record(
                "problem_set.create",
                "problem_set",
                id,
                null,
                Map.of("name", command.name().trim(), "termId", command.termId().toString()),
                command.reason());
        return view(requireRow(id));
    }

    @Transactional
    public SetView update(UUID id, UpdateCommand command) {
        scopeGuard.requireGlobal("problem:write");
        Map<String, Object> row = requireRow(id);
        if (!"DRAFT".equals(row.get("status"))) {
            throw ApiException.conflict("PROBLEM_SET_PUBLISHED", "已发布题单不可直接修改，请新建版本");
        }
        jdbc.update(
                "update problem_set set name = ?, description = ?, updated_by = ?, updated_at = current_timestamp"
                        + " where id = ?",
                command.name() == null || command.name().isBlank()
                        ? row.get("name")
                        : command.name().trim(),
                command.description() == null ? row.get("description") : command.description(),
                currentUser.principal().personId(),
                id);
        if (command.problemIds() != null) {
            replaceItems(id, command.problemIds());
        }
        auditService.record(
                "problem_set.update",
                "problem_set",
                id,
                Map.of("name", String.valueOf(row.get("name"))),
                Map.of("name", String.valueOf(row.get("name"))),
                command.reason());
        return view(requireRow(id));
    }

    @Transactional
    public SetView publish(UUID id, String reason) {
        scopeGuard.requireGlobal("problem:write");
        Map<String, Object> row = requireRow(id);
        if (!"DRAFT".equals(row.get("status"))) {
            throw ApiException.conflict("PROBLEM_SET_STATE_INVALID", "只有草稿题单可以发布");
        }
        int version = ((Number) row.get("version_no")).intValue();
        SetView view = view(row);
        String snapshot;
        try {
            snapshot = objectMapper.writeValueAsString(view);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        jdbc.update(
                """
                insert into problem_set_version (id, set_id, version_no, snapshot, reason, created_by)
                values (?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                id,
                version,
                snapshot,
                reason == null || reason.isBlank() ? "发布题单" : reason,
                currentUser.principal().personId());
        jdbc.update(
                """
                update problem_set
                   set status = 'PUBLISHED', published_at = current_timestamp,
                       updated_by = ?, updated_at = current_timestamp
                 where id = ?
                """,
                currentUser.principal().personId(),
                id);
        auditService.record(
                "problem_set.publish",
                "problem_set",
                id,
                Map.of("status", "DRAFT"),
                Map.of("status", "PUBLISHED", "versionNo", String.valueOf(version)),
                reason);
        return view(requireRow(id));
    }

    @Transactional
    public AssignmentView assign(UUID id, AssignCommand command) {
        scopeGuard.requireGlobal("problem:write");
        requireRow(id);
        String type = command.targetType() == null ? "" : command.targetType().trim().toUpperCase();
        if (!List.of("PERSON", "GROUP", "TEAM").contains(type)) {
            throw ApiException.badRequest("PROBLEM_SET_TARGET_INVALID", "分配对象只能是个人、指导小组或队伍");
        }
        if (command.targetId() == null) {
            throw ApiException.badRequest("PROBLEM_SET_TARGET_INVALID", "缺少分配对象");
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from problem_set_assignment where set_id = ? and target_type = ? and target_id = ?",
                Integer.class,
                id,
                type,
                command.targetId());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("PROBLEM_SET_ASSIGNMENT_EXISTS", "该对象已分配此题单");
        }
        UUID assignmentId = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update(
                """
                insert into problem_set_assignment (id, set_id, target_type, target_id, note, created_by)
                values (?, ?, ?, ?, ?, ?)
                """,
                assignmentId,
                id,
                type,
                command.targetId(),
                command.note(),
                actor);
        auditService.record(
                "problem_set.assign",
                "problem_set",
                id,
                null,
                Map.of("targetType", type, "targetId", command.targetId().toString()),
                command.note());
        return assignmentRow(assignmentId);
    }

    public void unassign(UUID id, UUID assignmentId) {
        scopeGuard.requireGlobal("problem:write");
        int removed = jdbc.update(
                "delete from problem_set_assignment where id = ? and set_id = ?", assignmentId, id);
        if (removed == 0) {
            throw ApiException.notFound("分配不存在");
        }
        auditService.record("problem_set.unassign", "problem_set", id, null, Map.of("assignmentId", assignmentId.toString()), null);
    }

    public List<VersionView> versions(UUID id) {
        scopeGuard.requireAnyScope("problem:read");
        requireRow(id);
        return jdbc.query(
                "select version_no, reason, created_at, snapshot from problem_set_version"
                        + " where set_id = ? order by version_no desc",
                (rs, index) -> new VersionView(
                        rs.getInt("version_no"),
                        rs.getString("reason"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getString("snapshot")),
                id);
    }

    private void replaceItems(UUID setId, List<UUID> problemIds) {
        jdbc.update("delete from problem_set_item where set_id = ?", setId);
        if (problemIds == null) {
            return;
        }
        int order = 0;
        for (UUID problemId : problemIds) {
            Integer exists = jdbc.queryForObject(
                    "select count(*) from problem where id = ?", Integer.class, problemId);
            if (exists == null || exists == 0) {
                throw ApiException.badRequest("PROBLEM_NOT_FOUND", "题目不存在：" + problemId);
            }
            jdbc.update(
                    """
                    insert into problem_set_item (id, set_id, problem_id, sort_order)
                    values (?, ?, ?, ?)
                    """,
                    UUID.randomUUID(),
                    setId,
                    problemId,
                    order++);
        }
    }

    private Map<String, Object> requireRow(UUID id) {
        List<Map<String, Object>> rows =
                jdbc.queryForList("select * from problem_set where id = ?", id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("题单不存在");
        }
        return rows.get(0);
    }

    private SetView view(Map<String, Object> row) {
        UUID id = (UUID) row.get("id");
        List<ItemView> items = jdbc.query(
                """
                select i.problem_id, i.sort_order, i.note, p.code, p.title
                  from problem_set_item i
                  join problem p on p.id = i.problem_id
                 where i.set_id = ?
                 order by i.sort_order, p.code
                """,
                (rs, index) -> new ItemView(
                        rs.getObject("problem_id", UUID.class),
                        rs.getString("code"),
                        rs.getString("title"),
                        rs.getInt("sort_order"),
                        rs.getString("note")),
                id);
        List<AssignmentView> assignments = jdbc.query(
                "select id from problem_set_assignment where set_id = ? order by created_at",
                (rs, index) -> assignmentRow(rs.getObject("id", UUID.class)),
                id);
        return new SetView(
                id,
                row.get("term_id") == null ? null : (UUID) row.get("term_id"),
                String.valueOf(row.get("name")),
                row.get("description") == null ? null : String.valueOf(row.get("description")),
                String.valueOf(row.get("status")),
                ((Number) row.get("version_no")).intValue(),
                toInstant(row.get("published_at")),
                items,
                assignments);
    }

    private static OffsetDateTime toOffsetDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof OffsetDateTime offset) {
            return offset;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant().atOffset(java.time.ZoneOffset.UTC);
        }
        return OffsetDateTime.parse(String.valueOf(value));
    }
    private static Instant toInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof OffsetDateTime offset) {
            return offset.toInstant();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        return java.time.LocalDateTime.parse(String.valueOf(value)).toInstant(java.time.ZoneOffset.UTC);
    }
    private AssignmentView assignmentRow(UUID assignmentId) {
        Map<String, Object> row = jdbc.queryForMap(
                "select * from problem_set_assignment where id = ?", assignmentId);
        String type = String.valueOf(row.get("target_type"));
        UUID targetId = (UUID) row.get("target_id");
        String name = switch (type) {
            case "PERSON" -> jdbc.queryForObject(
                    "select name from person where id = ?", String.class, targetId);
            case "TEAM" -> jdbc.queryForObject(
                    "select name from team where id = ?", String.class, targetId);
            default -> "指导小组 " + targetId;
        };
        return new AssignmentView(
                assignmentId,
                type,
                targetId,
                name,
                row.get("note") == null ? null : String.valueOf(row.get("note")),
                toOffsetDateTime(row.get("created_at")));
    }
}
