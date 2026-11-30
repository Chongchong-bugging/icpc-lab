package cn.edu.scuec.icpc.lab.finance;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.security.AccountPrincipal;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * FR-31 财务账簿与共同审批：单笔超过 500 元需会长与指导老师共同审批（BR-34 口径以需求为准），
 * 账簿对成员按学期公示；财务与业务审批分离（申请人不得自批）。
 */
@Service
public class FinanceService {

    static final BigDecimal JOINT_THRESHOLD = new BigDecimal("500");
    private static final Set<String> CATEGORIES =
            Set.of("EQUIPMENT", "TRAVEL", "COMPETITION", "DAILY", "SERVICE", "OTHER");

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;

    public FinanceService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                          AuditService auditService, NotificationService notificationService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    public List<EntryView> entries(UUID termId, String status) {
        scopeGuard.requireAnyScope("report:read");
        StringBuilder sql = new StringBuilder("""
                select e.*, p.name as creator_name, t.code as term_code,
                       (select count(*) from finance_approval a
                         where a.entry_id = e.id and a.decision is null) as pending
                  from finance_entry e
                  join person p on p.id = e.created_by
                  join term t on t.id = e.term_id
                 where 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (termId != null) {
            sql.append(" and e.term_id = ?");
            args.add(termId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and e.status = ?");
            args.add(status);
        }
        sql.append(" order by e.occurred_on desc, e.created_at desc limit 200");
        return jdbc.query(sql.toString(), (rs, row) -> entryView(rs), args.toArray());
    }

    public EntryView get(UUID id) {
        scopeGuard.requireAnyScope("report:read");
        return load(id);
    }

    private EntryView load(UUID id) {
        return jdbc.query("""
                select e.*, p.name as creator_name, t.code as term_code,
                       (select count(*) from finance_approval a
                         where a.entry_id = e.id and a.decision is null) as pending
                  from finance_entry e
                  join person p on p.id = e.created_by
                  join term t on t.id = e.term_id
                 where e.id = ?
                """, (rs, row) -> entryView(rs), id).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("财务条目不存在"));
    }

    public List<ApprovalView> approvals(UUID entryId) {
        get(entryId);
        return jdbc.query("""
                select a.*, p.name as approver_name
                  from finance_approval a
                  left join person p on p.id = a.approver_person_id
                 where a.entry_id = ?
                 order by a.required_role
                """, (rs, row) -> new ApprovalView(
                rs.getObject("id", UUID.class),
                rs.getString("required_role"),
                rs.getObject("approver_person_id", UUID.class),
                rs.getString("approver_name"),
                rs.getString("decision"),
                rs.getString("comment"),
                instant(rs, "decided_at")), entryId);
    }

    @Transactional
    public EntryView create(CreateCommand command) {
        scopeGuard.requireAnyScope("profile:read:self");
        if (command.termId() == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "缺少学期");
        }
        if (command.category() == null || !CATEGORIES.contains(command.category())) {
            throw ApiException.badRequest("FINANCE_ENTRY_INVALID", "财务分类不合法");
        }
        if (command.amount() == null || command.amount().signum() < 0) {
            throw ApiException.badRequest("FINANCE_ENTRY_INVALID", "金额必须为非负数");
        }
        if (command.description() == null || command.description().isBlank()) {
            throw ApiException.badRequest("FINANCE_ENTRY_INVALID", "必须填写事由");
        }
        UUID actor = actorId();
        if (command.voucherFileId() != null
                && count("select count(*) from file_object where id = ?", command.voucherFileId()) == 0) {
            throw ApiException.badRequest("VOUCHER_NOT_FOUND", "凭证附件不存在");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into finance_entry
                    (id, term_id, occurred_on, category, amount, description, voucher_file_id,
                     created_by, status, note)
                values (?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?)
                """, id, command.termId(),
                command.occurredOn() == null ? LocalDate.now() : command.occurredOn(),
                command.category(), command.amount(), command.description(),
                command.voucherFileId(), actor, command.note());
        auditService.record("finance.entry.create", "finance_entry", id, null,
                Map.of("amount", command.amount().toPlainString(), "category", command.category()),
                command.note());
        return load(id);
    }

    @Transactional
    public EntryView submit(UUID id) {
        scopeGuard.requireAnyScope("profile:read:self");
        Map<String, Object> row = raw(id);
        String status = (String) row.get("status");
        if (!"DRAFT".equals(status)) {
            throw ApiException.conflict("FINANCE_ENTRY_STATE_INVALID", "只有草稿可以提交审批");
        }
        BigDecimal amount = (BigDecimal) row.get("amount");
        boolean joint = amount.compareTo(JOINT_THRESHOLD) > 0;
        jdbc.update("update finance_entry set status = 'PENDING', submitted_at = current_timestamp,"
                + " updated_at = current_timestamp where id = ?", id);
        insertApproval(id, "PRESIDENT");
        if (joint) {
            insertApproval(id, "ADVISOR");
        }
        auditService.record("finance.entry.submit", "finance_entry", id, Map.of("status", "DRAFT"),
                Map.of("status", "PENDING", "joint", joint), null);
        notificationService.notifyPermissionHolders("report:read", "FINANCE_PENDING",
                "有待审批的财务条目", "金额 " + amount.toPlainString() + " 元，请按共同审批规则处理",
                "finance_entry", id);
        return load(id);
    }

    @Transactional
    public EntryView decide(UUID id, DecideCommand command) {
        UUID actor = actorId();
        AccountPrincipal principal = currentUser.principal();
        Map<String, Object> entry = raw(id);
        if ("DRAFT".equals(entry.get("status"))) {
            throw ApiException.conflict("FINANCE_ENTRY_STATE_INVALID", "草稿尚未提交审批");
        }
        scopeGuard.assertNotSelf((UUID) entry.get("created_by"));
        if (command.decision() == null
                || !List.of("APPROVE", "REJECT").contains(command.decision())) {
            throw ApiException.badRequest("INVALID_DECISION", "审批决定只能是 APPROVE 或 REJECT");
        }
        List<String> roles = jdbc.query("""
                select a.required_role from finance_approval a
                 where a.entry_id = ? and a.decision is null
                 order by a.required_role
                """, (rs, row) -> rs.getString("required_role"), id);
        if (roles.isEmpty()) {
            throw ApiException.conflict("FINANCE_ENTRY_STATE_INVALID", "该条目已完成审批");
        }
        String role = roles.stream().filter(candidate -> principal.grants().stream()
                    .anyMatch(g -> g.roleCode().equals(candidate))).findFirst()
                .orElseThrow(() -> ApiException.forbidden("FINANCE_APPROVAL_ROLE_INVALID",
                        "当前账号不是本条目所需的审批角色（需 " + String.join("/", roles) + "）"));
        jdbc.update("""
                update finance_approval
                   set approver_person_id = ?, decision = ?, comment = ?, decided_at = current_timestamp
                 where entry_id = ? and required_role = ?
                """, actor, command.decision(), command.comment(), id, role);
        List<String> decisions = jdbc.query("""
                select decision from finance_approval where entry_id = ? order by required_role
                """, (rs, row) -> rs.getString("decision"), id);
        String next;
        if (decisions.contains("REJECT")) {
            next = "REJECTED";
        } else if (decisions.stream().allMatch("APPROVE"::equals)) {
            next = "APPROVED";
        } else {
            next = "PENDING";
        }
        jdbc.update("update finance_entry set status = ?, decided_at = case when ? = 'PENDING'"
                + " then decided_at else current_timestamp end, updated_at = current_timestamp"
                + " where id = ?", next, next, id);
        auditService.record("finance.entry.decide", "finance_entry", id, Map.of("status", entry.get("status")),
                Map.of("status", next, "role", role, "decision", command.decision()), command.comment());
        notificationService.notify((UUID) entry.get("created_by"), "FINANCE_" + next,
                "财务条目审批结果", "状态更新为 " + next, "finance_entry", id);
        return load(id);
    }

    @Transactional
    public DisclosureView disclose(DisclosureCommand command) {
        scopeGuard.requireAnyScope("member:write");
        if (command.termId() == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "缺少学期");
        }
        if (command.title() == null || command.title().isBlank() || command.content() == null
                || command.content().isBlank()) {
            throw ApiException.badRequest("FINANCE_DISCLOSURE_INVALID", "公示标题与内容必填");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    insert into finance_disclosure (id, term_id, title, content, created_by)
                    values (?, ?, ?, ?, ?)
                    """, id, command.termId(), command.title(), command.content(), actorId());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("FINANCE_DISCLOSURE_EXISTS", "同学期已有同名公示");
        }
        auditService.record("finance.disclosure.create", "finance_disclosure", id, null,
                Map.of("title", command.title()), null);
        return disclosures(command.termId()).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    public List<DisclosureView> disclosures(UUID termId) {
        scopeGuard.requireAnyScope("report:read");
        List<Object> args = new ArrayList<>();
        String sql = """
                select d.*, t.code as term_code from finance_disclosure d
                  join term t on t.id = d.term_id
                 where 1 = 1
                """;
        if (termId != null) {
            sql += " and d.term_id = ?";
            args.add(termId);
        }
        sql += " order by d.published_at desc limit 100";
        return jdbc.query(sql, (rs, row) -> new DisclosureView(
                rs.getObject("id", UUID.class),
                rs.getString("term_code"),
                rs.getString("title"),
                rs.getString("content"),
                instant(rs, "published_at")), args.toArray());
    }

    public SummaryView summary(UUID termId) {
        scopeGuard.requireAnyScope("report:read");
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where e.status = 'APPROVED'");
        if (termId != null) {
            where.append(" and e.term_id = ?");
            args.add(termId);
        }
        List<CategoryTotal> totals = jdbc.query("select e.category, sum(e.amount) as total, count(*) as cnt"
                + " from finance_entry e" + where + " group by e.category order by e.category",
                (rs, row) -> new CategoryTotal(rs.getString("category"),
                        rs.getBigDecimal("total"), rs.getLong("cnt")), args.toArray());
        BigDecimal total = totals.stream().map(CategoryTotal::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long pending = count("select count(*) from finance_entry where status = 'PENDING'");
        return new SummaryView(total, pending, totals);
    }

    // ---- helpers ----

    private void insertApproval(UUID entryId, String role) {
        jdbc.update("insert into finance_approval (id, entry_id, required_role) values (?, ?, ?)",
                UUID.randomUUID(), entryId, role);
    }

    private Map<String, Object> raw(UUID id) {
        List<Map<String, Object>> rows =
                jdbc.queryForList("select * from finance_entry where id = ?", id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("财务条目不存在");
        }
        return rows.get(0);
    }

    private EntryView entryView(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new EntryView(rs.getObject("id", UUID.class), rs.getString("term_code"),
                rs.getObject("occurred_on", LocalDate.class), rs.getString("category"),
                rs.getBigDecimal("amount"), rs.getString("description"),
                rs.getObject("voucher_file_id", UUID.class), rs.getObject("created_by", UUID.class),
                rs.getString("creator_name"), rs.getString("status"), rs.getLong("pending"),
                rs.getString("note"), instant(rs, "submitted_at"), instant(rs, "decided_at"),
                instant(rs, "created_at"));
    }

    private UUID actorId() {
        return currentUser.principal().personId();
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private static java.time.Instant instant(java.sql.ResultSet rs, String column)
            throws java.sql.SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    public record CreateCommand(UUID termId, LocalDate occurredOn, String category, BigDecimal amount,
                                String description, UUID voucherFileId, String note) {
    }

    public record DecideCommand(String decision, String comment) {
    }

    public record DisclosureCommand(UUID termId, String title, String content) {
    }

    public record EntryView(UUID id, String termCode, LocalDate occurredOn, String category,
                            BigDecimal amount, String description, UUID voucherFileId, UUID createdBy,
                            String creatorName, String status, long pendingApprovals, String note,
                            java.time.Instant submittedAt, java.time.Instant decidedAt,
                            java.time.Instant createdAt) {
    }

    public record ApprovalView(UUID id, String requiredRole, UUID approverPersonId, String approverName,
                               String decision, String comment, java.time.Instant decidedAt) {
    }

    public record DisclosureView(UUID id, String termCode, String title, String content,
                                 java.time.Instant publishedAt) {
    }

    public record CategoryTotal(String category, BigDecimal total, long count) {
    }

    public record SummaryView(BigDecimal total, long pending, List<CategoryTotal> categories) {
    }
}