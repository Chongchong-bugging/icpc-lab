package cn.edu.scuec.icpc.lab.activity;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** FR-33 对外活动：策划、理事会审核、校方批准登记、执行与总结。 */
@Service
public class ActivityService {

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;

    public ActivityService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                           AuditService auditService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
    }

    public List<ActivityView> list(UUID termId, String status) {
        scopeGuard.requireAnyScope("report:read");
        StringBuilder sql = new StringBuilder("""
                select a.*, p.name as creator_name, t.code as term_code
                  from external_activity a
                  join person p on p.id = a.created_by
                  join term t on t.id = a.term_id
                 where 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (termId != null) {
            sql.append(" and a.term_id = ?");
            args.add(termId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and a.status = ?");
            args.add(status);
        }
        sql.append(" order by a.planned_on desc nulls last, a.created_at desc limit 100");
        return jdbc.query(sql.toString(), (rs, row) -> view(rs), args.toArray());
    }

    public ActivityView get(UUID id) {
        scopeGuard.requireAnyScope("report:read");
        return jdbc.query("""
                select a.*, p.name as creator_name, t.code as term_code
                  from external_activity a
                  join person p on p.id = a.created_by
                  join term t on t.id = a.term_id
                 where a.id = ?
                """, (rs, row) -> view(rs), id).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("活动不存在"));
    }

    @Transactional
    public ActivityView create(ActivityCommand command) {
        scopeGuard.requireAnyScope("member:write");
        if (command.termId() == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "缺少学期");
        }
        if (command.title() == null || command.title().isBlank()
                || command.purpose() == null || command.purpose().isBlank()) {
            throw ApiException.badRequest("ACTIVITY_INVALID", "活动名称与目的必填");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into external_activity (id, term_id, title, planned_on, place, purpose, created_by)
                values (?, ?, ?, ?, ?, ?, ?)
                """, id, command.termId(), command.title(), command.plannedOn(), command.place(),
                command.purpose(), actorId());
        auditService.record("activity.create", "external_activity", id, null,
                Map.of("title", command.title()), null);
        return get(id);
    }

    @Transactional
    public ActivityView submit(UUID id) {
        scopeGuard.requireAnyScope("member:write");
        ActivityView activity = get(id);
        if (!"DRAFT".equals(activity.status())) {
            throw ApiException.conflict("ACTIVITY_STATE_INVALID", "只有草稿可以提交理事会审核");
        }
        jdbc.update("update external_activity set status = 'SUBMITTED',"
                + " updated_at = current_timestamp where id = ?", id);
        auditService.record("activity.submit", "external_activity", id, Map.of("status", "DRAFT"),
                Map.of("status", "SUBMITTED"), null);
        return get(id);
    }

    /** 理事会审核 + 登记校方批准。校方批准未登记时不得置为可开展（APPROVED）。 */
    @Transactional
    public ActivityView approve(UUID id, ApproveCommand command) {
        scopeGuard.requireAnyScope("member:write");
        ActivityView activity = get(id);
        if ("APPROVED".equals(activity.status()) || "FINISHED".equals(activity.status())) {
            throw ApiException.conflict("ACTIVITY_STATE_INVALID", "活动已批准或已完成");
        }
        if (!"SUBMITTED".equals(activity.status())) {
            throw ApiException.conflict("ACTIVITY_STATE_INVALID", "需先提交理事会审核");
        }
        if (command.schoolApprovalRef() == null || command.schoolApprovalRef().isBlank()) {
            throw ApiException.conflict("ACTIVITY_SCHOOL_APPROVAL_REQUIRED",
                    "校方批准资料未登记，不能标记为可开展");
        }
        jdbc.update("""
                update external_activity
                   set status = 'APPROVED', council_approved_at = coalesce(council_approved_at, current_timestamp),
                       school_approval_ref = ?, school_approved_at = coalesce(school_approved_at, current_timestamp),
                       updated_at = current_timestamp
                 where id = ?
                """, command.schoolApprovalRef(), id);
        auditService.record("activity.approve", "external_activity", id,
                Map.of("status", activity.status()),
                Map.of("status", "APPROVED", "schoolApprovalRef", command.schoolApprovalRef()),
                command.note());
        return get(id);
    }

    @Transactional
    public ActivityView reject(UUID id, String reason) {
        scopeGuard.requireAnyScope("member:write");
        ActivityView activity = get(id);
        if (!"SUBMITTED".equals(activity.status())) {
            throw ApiException.conflict("ACTIVITY_STATE_INVALID", "只有已提交的活动可以驳回");
        }
        jdbc.update("update external_activity set status = 'REJECTED',"
                + " updated_at = current_timestamp where id = ?", id);
        auditService.record("activity.reject", "external_activity", id, Map.of("status", "SUBMITTED"),
                Map.of("status", "REJECTED"), reason);
        return get(id);
    }

    @Transactional
    public ActivityView finish(UUID id, FinishCommand command) {
        scopeGuard.requireAnyScope("member:write");
        ActivityView activity = get(id);
        if (!"APPROVED".equals(activity.status())) {
            throw ApiException.conflict("ACTIVITY_STATE_INVALID", "只有已批准的活动可以登记总结");
        }
        if (command.summary() == null || command.summary().isBlank()) {
            throw ApiException.badRequest("ACTIVITY_SUMMARY_INVALID", "必须填写执行总结");
        }
        jdbc.update("update external_activity set status = 'FINISHED', summary = ?,"
                + " updated_at = current_timestamp where id = ?", command.summary(), id);
        auditService.record("activity.finish", "external_activity", id, Map.of("status", "APPROVED"),
                Map.of("status", "FINISHED"), null);
        return get(id);
    }

    private ActivityView view(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ActivityView(rs.getObject("id", UUID.class), rs.getString("term_code"),
                rs.getString("title"), rs.getObject("planned_on", LocalDate.class),
                rs.getString("place"), rs.getString("purpose"), rs.getString("status"),
                rs.getObject("council_approved_at", OffsetDateTime.class) == null ? null
                        : rs.getObject("council_approved_at", OffsetDateTime.class).toInstant(),
                rs.getString("school_approval_ref"),
                rs.getObject("school_approved_at", OffsetDateTime.class) == null ? null
                        : rs.getObject("school_approved_at", OffsetDateTime.class).toInstant(),
                rs.getString("summary"), rs.getObject("created_by", UUID.class),
                rs.getString("creator_name"));
    }

    private UUID actorId() {
        return currentUser.principal().personId();
    }

    public record ActivityCommand(UUID termId, String title, LocalDate plannedOn, String place,
                                  String purpose) {
    }

    public record ApproveCommand(String schoolApprovalRef, String note) {
    }

    public record FinishCommand(String summary) {
    }

    public record ActivityView(UUID id, String termCode, String title, LocalDate plannedOn,
                               String place, String purpose, String status,
                               java.time.Instant councilApprovedAt, String schoolApprovalRef,
                               java.time.Instant schoolApprovedAt, String summary,
                               UUID createdBy, String creatorName) {
    }
}