package cn.edu.scuec.icpc.lab.mentorship;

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
 * 拔高/普及分组与双向师徒（FR-16 / BR-08 / BR-09 / AT-05）。
 * 拔高组容量上限固定 3（超过直接 400），第 4 名确认时 409 阻止；普及组 5–7 名只提示不阻断。
 */
@Service
public class MentorshipService {

    private static final int BIAOGAO_CAPACITY = 3;
    private static final int PUJI_MIN = 5;
    private static final int PUJI_MAX = 7;

    private final JdbcTemplate jdbc;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;

    public MentorshipService(JdbcTemplate jdbc, ScopeGuard scopeGuard, CurrentUser currentUser,
                             AuditService auditService) {
        this.jdbc = jdbc;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
    }

    public record GroupView(UUID id, UUID termId, String kind, String name, UUID mentorPersonId, String mentorName,
                            int capacity, String status, String note, long activeCount, List<String> warnings) {
    }

    public record AssignmentView(UUID id, UUID groupId, UUID menteePersonId, String menteeName, String status,
                                 UUID requestedBy, java.time.OffsetDateTime requestedAt,
                                 java.time.OffsetDateTime respondedAt, UUID decidedBy,
                                 java.time.OffsetDateTime decidedAt, String note) {
    }

    public record LogView(UUID id, UUID assignmentId, LocalDate occurredOn, String kind, String content,
                          UUID createdBy, java.time.OffsetDateTime createdAt) {
    }

    public record CreateGroupCommand(UUID termId, String kind, String name, UUID mentorPersonId, Integer capacity,
                                     String note, String reason) {
    }

    public record RequestCommand(UUID menteePersonId, String note) {
    }

    public record LogCommand(LocalDate occurredOn, String kind, String content) {
    }

    public List<GroupView> groups(UUID termId, String kind) {
        scopeGuard.requireAnyScope("member:read");
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1 = 1");
        if (termId != null) {
            where.append(" and g.term_id = ?");
            args.add(termId);
        }
        if (kind != null && !kind.isBlank()) {
            where.append(" and g.kind = ?");
            args.add(kind);
        }
        return jdbc.query("""
                select g.id, g.term_id, g.kind, g.name, g.mentor_person_id, p.name as mentor_name, g.capacity, g.status,
                       g.note,
                       (select count(*) from mentor_assignment a
                         where a.group_id = g.id and a.status in ('PENDING', 'ACCEPTED', 'CONFIRMED')) as active_count
                  from mentor_group g
                  join person p on p.id = g.mentor_person_id
                """ + where + " order by g.created_at desc", (rs, i) -> group(rs), args.toArray());
    }

    @Transactional
    public GroupView createGroup(CreateGroupCommand command) {
        scopeGuard.requireGlobal("member:assess");
        if (command.termId() == null || command.name() == null || command.name().isBlank()
                || command.mentorPersonId() == null) {
            throw ApiException.badRequest("MENTOR_GROUP_INVALID", "分组必须指定学期、名称与师傅");
        }
        String kind = command.kind() == null ? "" : command.kind();
        if (!List.of("BIAOGAO", "PUJI").contains(kind)) {
            throw ApiException.badRequest("MENTOR_GROUP_KIND_INVALID", "分组类型只能是 BIAOGAO/PUJI");
        }
        int capacity = command.capacity() == null ? (kind.equals("BIAOGAO") ? BIAOGAO_CAPACITY : PUJI_MAX)
                : command.capacity();
        if (kind.equals("BIAOGAO") && capacity > BIAOGAO_CAPACITY) {
            throw ApiException.badRequest("MENTOR_CAPACITY_INVALID", "拔高师傅带徒上限为 3 人（BR-09）");
        }
        if (capacity <= 0) {
            throw ApiException.badRequest("MENTOR_CAPACITY_INVALID", "分组容量必须大于 0");
        }
        Integer exists = jdbc.queryForObject("""
                select count(*) from mentor_group where term_id = ? and name = ?
                """, Integer.class, command.termId(), command.name());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("MENTOR_GROUP_EXISTS", "同学期已有同名分组");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into mentor_group (id, term_id, kind, name, mentor_person_id, capacity, status, note, created_by,
                                          updated_by)
                values (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?)
                """, id, command.termId(), kind, command.name(), command.mentorPersonId(), capacity, command.note(),
                currentUser.principal().personId(), currentUser.principal().personId());
        auditService.record("mentor.group.create", "mentor_group", id, null, "kind=" + kind, command.reason());
        return group(id);
    }

    public List<AssignmentView> assignments(UUID groupId) {
        scopeGuard.requireAnyScope("member:read");
        String where = groupId == null ? "" : " where a.group_id = ?";
        Object[] args = groupId == null ? new Object[]{} : new Object[]{groupId};
        return jdbc.query("""
                select a.id, a.group_id, a.mentee_person_id, p.name as mentee_name, a.status, a.requested_by,
                       a.requested_at, a.responded_at, a.decided_by, a.decided_at, a.note
                  from mentor_assignment a
                  join person p on p.id = a.mentee_person_id
                """ + where + """
                 order by a.requested_at desc
                """, (rs, i) -> assignment(rs), args);
    }

    @Transactional
    public AssignmentView request(UUID groupId, RequestCommand command) {
        GroupView group = group(groupId);
        UUID actor = currentUser.principal().personId();
        if (command.menteePersonId() == null) {
            throw ApiException.badRequest("MENTOR_ASSIGNMENT_INVALID", "必须指定学生");
        }
        if (!actor.equals(command.menteePersonId())) {
            scopeGuard.requireGlobal("member:assess");
        }
        Integer exists = jdbc.queryForObject("""
                select count(*) from mentor_assignment where group_id = ? and mentee_person_id = ?
                """, Integer.class, groupId, command.menteePersonId());
        if (exists != null && exists > 0) {
            throw ApiException.conflict("MENTOR_ASSIGNMENT_EXISTS", "该学生已在此分组的师徒关系中");
        }
        if (activeCount(groupId) >= group.capacity()) {
            throw ApiException.conflict("MENTOR_CAPACITY_EXCEEDED",
                    "分组已满 " + group.capacity() + " 人，请先调整分组容量或更换师傅（BR-09）");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into mentor_assignment (id, group_id, mentee_person_id, status, requested_by, note)
                values (?, ?, ?, 'PENDING', ?, ?)
                """, id, groupId, command.menteePersonId(), actor, command.note());
        auditService.record("mentor.assignment.request", "mentor_assignment", id, null,
                "group=" + groupId + " mentee=" + command.menteePersonId(), command.note());
        return assignment(id);
    }

    @Transactional
    public AssignmentView respond(UUID assignmentId, String decision, String note) {
        AssignmentView assignment = assignment(assignmentId);
        UUID actor = currentUser.principal().personId();
        if (!actor.equals(assignment.menteePersonId())) {
            scopeGuard.requireGlobal("member:assess");
        }
        if (!"PENDING".equals(assignment.status())) {
            throw ApiException.conflict("MENTOR_ASSIGNMENT_STATE_INVALID", "只有待回应的师徒邀请可以回应");
        }
        if (!List.of("ACCEPT", "DECLINE").contains(decision)) {
            throw ApiException.badRequest("MENTOR_ASSIGNMENT_STATE_INVALID", "回应只能是 ACCEPT/DECLINE");
        }
        jdbc.update("""
                update mentor_assignment set status = ?, responded_at = current_timestamp,
                                            note = coalesce(?, note)
                 where id = ?
                """, decision.equals("ACCEPT") ? "ACCEPTED" : "DECLINED", note, assignmentId);
        auditService.record("mentor.assignment.respond", "mentor_assignment", assignmentId, "PENDING",
                decision.equals("ACCEPT") ? "ACCEPTED" : "DECLINED", note);
        return assignment(assignmentId);
    }

    @Transactional
    public AssignmentView confirm(UUID assignmentId, String note) {
        scopeGuard.requireGlobal("member:assess");
        AssignmentView assignment = assignment(assignmentId);
        if (!"ACCEPTED".equals(assignment.status())) {
            throw ApiException.conflict("MENTOR_ASSIGNMENT_STATE_INVALID", "只有学生已接受的师徒关系可以确认");
        }
        GroupView group = group(assignment.groupId());
        if (activeCount(group.id()) >= group.capacity()) {
            throw ApiException.conflict("MENTOR_CAPACITY_EXCEEDED",
                    "确认后将有 " + (activeCount(group.id()) + 1) + " 名徒弟，超过上限 " + group.capacity()
                            + "（BR-09）");
        }
        jdbc.update("""
                update mentor_assignment set status = 'CONFIRMED', decided_by = ?, decided_at = current_timestamp,
                                            note = coalesce(?, note)
                 where id = ?
                """, currentUser.principal().personId(), note, assignmentId);
        auditService.record("mentor.assignment.confirm", "mentor_assignment", assignmentId, "ACCEPTED", "CONFIRMED",
                note);
        return assignment(assignmentId);
    }

    public List<LogView> logs(UUID assignmentId) {
        AssignmentView assignment = assignment(assignmentId);
        UUID actor = currentUser.principal().personId();
        if (!actor.equals(assignment.menteePersonId()) && !scopeGuard.hasGlobal("member:assess")) {
            UUID mentor = jdbc.queryForObject("select mentor_person_id from mentor_group where id = ?", UUID.class,
                    assignment.groupId());
            if (!actor.equals(mentor)) {
                throw ApiException.forbidden("FORBIDDEN", "只能查看本人、师傅或管理员的指导记录");
            }
        }
        return jdbc.query("""
                select id, assignment_id, occurred_on, kind, content, created_by, created_at
                  from mentor_log where assignment_id = ? order by occurred_on desc, created_at desc
                """, (rs, i) -> new LogView(rs.getObject("id", UUID.class), rs.getObject("assignment_id", UUID.class),
                rs.getObject("occurred_on", LocalDate.class), rs.getString("kind"), rs.getString("content"),
                rs.getObject("created_by", UUID.class), rs.getObject("created_at", java.time.OffsetDateTime.class)),
                assignmentId);
    }

    @Transactional
    public LogView addLog(UUID assignmentId, LogCommand command) {
        AssignmentView assignment = assignment(assignmentId);
        UUID actor = currentUser.principal().personId();
        UUID mentor = jdbc.queryForObject("select mentor_person_id from mentor_group where id = ?", UUID.class,
                assignment.groupId());
        if (!actor.equals(mentor) && !actor.equals(assignment.menteePersonId())) {
            scopeGuard.requireGlobal("member:assess");
        }
        if (!"CONFIRMED".equals(assignment.status())) {
            throw ApiException.conflict("MENTOR_ASSIGNMENT_STATE_INVALID", "只有已确认的师徒关系可以记录指导");
        }
        String kind = command.kind() == null ? "MENTORING" : command.kind();
        if (!List.of("TASK", "MENTORING", "REVIEW", "OTHER").contains(kind)) {
            throw ApiException.badRequest("MENTOR_LOG_KIND_INVALID", "指导记录类型只能是 TASK/MENTORING/REVIEW/OTHER");
        }
        if (command.content() == null || command.content().isBlank()) {
            throw ApiException.badRequest("MENTOR_LOG_CONTENT_REQUIRED", "指导记录内容不能为空");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into mentor_log (id, assignment_id, occurred_on, kind, content, created_by)
                values (?, ?, ?, ?, ?, ?)
                """, id, assignmentId, command.occurredOn() == null ? LocalDate.now() : command.occurredOn(), kind,
                command.content(), actor);
        auditService.record("mentor.log.add", "mentor_assignment", assignmentId, null, "kind=" + kind, null);
        return new LogView(id, assignmentId, command.occurredOn() == null ? LocalDate.now() : command.occurredOn(),
                kind, command.content(), actor, java.time.OffsetDateTime.now());
    }

    private long activeCount(UUID groupId) {
        Integer count = jdbc.queryForObject("""
                select count(*) from mentor_assignment
                 where group_id = ? and status in ('PENDING', 'ACCEPTED', 'CONFIRMED')
                """, Integer.class, groupId);
        return count == null ? 0 : count;
    }

    private GroupView group(UUID id) {
        List<GroupView> rows = jdbc.query("""
                select g.id, g.term_id, g.kind, g.name, g.mentor_person_id, p.name as mentor_name, g.capacity, g.status,
                       g.note,
                       (select count(*) from mentor_assignment a
                         where a.group_id = g.id and a.status in ('PENDING', 'ACCEPTED', 'CONFIRMED')) as active_count
                  from mentor_group g
                  join person p on p.id = g.mentor_person_id
                 where g.id = ?
                """, (rs, i) -> group(rs), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("分组不存在");
        }
        return rows.get(0);
    }

    private GroupView group(java.sql.ResultSet rs) throws java.sql.SQLException {
        int capacity = rs.getInt("capacity");
        long active = rs.getLong("active_count");
        List<String> warnings = new ArrayList<>();
        if ("PUJI".equals(rs.getString("kind"))) {
            if (active < PUJI_MIN) {
                warnings.add("普及组当前 " + active + " 人，少于建议的 " + PUJI_MIN + "–" + PUJI_MAX + " 人");
            }
            if (active > PUJI_MAX) {
                warnings.add("普及组当前 " + active + " 人，多于建议的 " + PUJI_MIN + "–" + PUJI_MAX + " 人");
            }
        }
        if ("BIAOGAO".equals(rs.getString("kind")) && active >= BIAOGAO_CAPACITY) {
            warnings.add("拔高组已满 " + BIAOGAO_CAPACITY + " 人，不能再确认新徒");
        }
        return new GroupView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class), rs.getString("kind"),
                rs.getString("name"), rs.getObject("mentor_person_id", UUID.class), rs.getString("mentor_name"),
                capacity, rs.getString("status"), rs.getString("note"), active, warnings);
    }

    private AssignmentView assignment(UUID id) {
        List<AssignmentView> rows = jdbc.query("""
                select a.id, a.group_id, a.mentee_person_id, p.name as mentee_name, a.status, a.requested_by,
                       a.requested_at, a.responded_at, a.decided_by, a.decided_at, a.note
                  from mentor_assignment a
                  join person p on p.id = a.mentee_person_id
                 where a.id = ?
                """, (rs, i) -> assignment(rs), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("师徒关系不存在");
        }
        return rows.get(0);
    }

    private AssignmentView assignment(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AssignmentView(rs.getObject("id", UUID.class), rs.getObject("group_id", UUID.class),
                rs.getObject("mentee_person_id", UUID.class), rs.getString("mentee_name"), rs.getString("status"),
                rs.getObject("requested_by", UUID.class), rs.getObject("requested_at", java.time.OffsetDateTime.class),
                rs.getObject("responded_at", java.time.OffsetDateTime.class),
                rs.getObject("decided_by", UUID.class), rs.getObject("decided_at", java.time.OffsetDateTime.class),
                rs.getString("note"));
    }
}