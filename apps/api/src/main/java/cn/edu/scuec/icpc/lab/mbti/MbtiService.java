package cn.edu.scuec.icpc.lab.mbti;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FR-35 MBTI：自愿填写、可更新、限制可见范围；**不作为资格或能力判断依据**，
 * 因此本服务不参与任何选拔/考核计算，仅提供本人查看与受控可见性。
 */
@Service
public class MbtiService {

    private static final Set<String> TYPES = Set.of(
            "ISTJ", "ISFJ", "INFJ", "INTJ", "ISTP", "ISFP", "INFP", "INTP",
            "ESTP", "ESFP", "ENFP", "ENTP", "ESTJ", "ESFJ", "ENFJ", "ENTJ");
    private static final Set<String> SCOPES = Set.of("SELF", "ADVISOR", "PUBLIC");

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;

    public MbtiService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                       AuditService auditService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
    }

    public MbtiView mine() {
        scopeGuard.requireAnyScope("profile:read:self");
        return find(actorId());
    }

    public MbtiView saveMe(SaveCommand command) {
        scopeGuard.requireAnyScope("profile:read:self");
        return save(actorId(), command);
    }

    public MbtiView of(UUID personId) {
        if (personId.equals(actorId())) {
            scopeGuard.requireAnyScope("profile:read:self");
            return find(personId);
        }
        scopeGuard.requireAnyScope("member:read");
        scopeGuard.assertCanAccessPerson(personId, "member:read");
        MbtiView view = find(personId);
        if (view == null) {
            return null;
        }
        if ("SELF".equals(view.visibleScope())) {
            throw ApiException.forbidden("MBTI_NOT_VISIBLE", "本人未开放该记录");
        }
        return view;
    }

    @Transactional
    public MbtiView save(UUID personId, SaveCommand command) {
        if (!personId.equals(actorId())) {
            throw ApiException.forbidden("MBTI_FORBIDDEN", "只能填写本人的 MBTI");
        }
        scopeGuard.requireAnyScope("profile:read:self");
        if (command.type() == null || !TYPES.contains(command.type().toUpperCase(java.util.Locale.ROOT))) {
            throw ApiException.badRequest("MBTI_TYPE_INVALID", "MBTI 类型必须是 16 型之一");
        }
        String scope = command.visibleScope() == null ? "SELF" : command.visibleScope();
        if (!SCOPES.contains(scope)) {
            throw ApiException.badRequest("MBTI_SCOPE_INVALID", "可见范围只能是 SELF/ADVISOR/PUBLIC");
        }
        String type = command.type().toUpperCase(java.util.Locale.ROOT);
        // H2 与 PostgreSQL 对 upsert 语法不完全兼容：显式先更新、无命中再插入。
        int updated = jdbc.update("""
                update person_mbti
                   set type = ?, note = ?, visible_scope = ?, updated_at = current_timestamp
                 where person_id = ?
                """, type, command.note(), scope, personId);
        if (updated == 0) {
            jdbc.update("""
                    insert into person_mbti (id, person_id, type, note, visible_scope, updated_at)
                    values (?, ?, ?, ?, ?, current_timestamp)
                    """, UUID.randomUUID(), personId, type, command.note(), scope);
        }
        auditService.record("mbti.save", "person_mbti", personId, null,
                java.util.Map.of("type", type, "visibleScope", scope), null);
        return find(personId);
    }

    private MbtiView find(UUID personId) {
        List<MbtiView> rows = jdbc.query("""
                select m.*, p.name as person_name from person_mbti m
                  join person p on p.id = m.person_id
                 where m.person_id = ?
                """, (rs, row) -> new MbtiView(rs.getObject("person_id", UUID.class),
                rs.getString("person_name"), rs.getString("type"), rs.getString("note"),
                rs.getString("visible_scope"),
                rs.getObject("updated_at", OffsetDateTime.class) == null ? null
                        : rs.getObject("updated_at", OffsetDateTime.class).toInstant()), personId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private UUID actorId() {
        return currentUser.principal().personId();
    }

    public record SaveCommand(String type, String note, String visibleScope) {
    }

    public record MbtiView(UUID personId, String personName, String type, String note,
                           String visibleScope, java.time.Instant updatedAt) {
    }
}