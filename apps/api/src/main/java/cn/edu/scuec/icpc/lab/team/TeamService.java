package cn.edu.scuec.icpc.lab.team;

import cn.edu.scuec.icpc.lab.approval.ApprovalInstance;
import cn.edu.scuec.icpc.lab.approval.ApprovalService;
import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.common.PageResponse;
import cn.edu.scuec.icpc.lab.identity.AccountService;
import cn.edu.scuec.icpc.lab.identity.Person;
import cn.edu.scuec.icpc.lab.identity.PersonRepository;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.org.TermRepository;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 队伍（WP-P0-19 / FR-19 / BR-13 / AT-06 / DOM-15）。
 * DRAFT → PENDING（审批实例 TEAM）→ CONFIRMED；公示独立动作写 published_at。
 * 正式确认人数读 rule_config.team.xcpc.size（BLOCK），不硬编码；草稿可不满员。
 * 调队 = 结束旧行 + 插新行，历史阵容区间不可改写（DOM-15）。
 */
@Service
public class TeamService {

    private static final Set<String> STATUSES = Set.of(Team.DRAFT, Team.PENDING, Team.CONFIRMED,
            Team.REJECTED, Team.ARCHIVED);
    /** 允许调整阵容的状态：草稿/被退回可改，已确认队伍调队后需重新确认；审批中与归档锁定。 */
    private static final Set<String> ROSTER_EDITABLE = Set.of(Team.DRAFT, Team.REJECTED, Team.CONFIRMED);

    private final TeamRepository teams;
    private final TeamMemberRepository members;
    private final PersonRepository persons;
    private final TermRepository terms;
    private final ApprovalService approvalService;
    private final NotificationService notificationService;
    private final AccountService accountService;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;
    private final JdbcTemplate jdbc;

    public TeamService(TeamRepository teams, TeamMemberRepository members, PersonRepository persons,
                       TermRepository terms, ApprovalService approvalService, NotificationService notificationService,
                       AccountService accountService, ScopeGuard scopeGuard, CurrentUser currentUser,
                       AuditService auditService, JdbcTemplate jdbc) {
        this.teams = teams;
        this.members = members;
        this.persons = persons;
        this.terms = terms;
        this.approvalService = approvalService;
        this.notificationService = notificationService;
        this.accountService = accountService;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ 查询

    @Transactional(readOnly = true)
    public PageResponse<TeamView> list(UUID termId, String status, int page, int size) {
        scopeGuard.requireAnyScope("team:read");
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        StringBuilder where = new StringBuilder(" where active = true");
        List<Object> args = new ArrayList<>();
        if (termId != null) {
            where.append(" and season_term_id = ?");
            args.add(termId);
        }
        if (status != null && !status.isBlank()) {
            String normalized = status.trim().toUpperCase();
            if (!STATUSES.contains(normalized)) {
                throw ApiException.badRequest("TEAM_STATUS_INVALID", "队伍状态取值不合法");
            }
            where.append(" and status = ?");
            args.add(normalized);
        }
        if (!scopeGuard.hasGlobal("team:read")) {
            // TECH-11 / DOM-04：非 GLOBAL 只返回本人在队队伍，范围条件注入 SQL，不查全量再过滤。
            where.append(" and id in (select team_id from team_member where person_id = ? and left_at is null)");
            args.add(currentUser.principal().personId());
        }
        Long total = jdbc.queryForObject("select count(*) from team" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add((long) safePage * safeSize);
        List<TeamView> items = jdbc.query("select t.id, t.code, t.name, t.season_term_id, t.status, t.captain_person_id,"
                        + " t.published_at, t.published_by, t.created_by, t.updated_by, t.created_at, t.updated_at,"
                        + " (select count(*) from team_member tm where tm.team_id = t.id and tm.left_at is null)"
                        + " as member_count"
                        + " from team t" + where + " order by t.created_at desc, t.id limit ? offset ?",
                (rs, rowNum) -> new TeamView(rs.getObject("id", UUID.class), rs.getString("code"),
                        rs.getString("name"), rs.getObject("season_term_id", UUID.class), rs.getString("status"),
                        rs.getObject("captain_person_id", UUID.class), rs.getLong("member_count"),
                        rs.getTimestamp("published_at") == null ? null : rs.getTimestamp("published_at").toInstant(),
                        rs.getObject("published_by", UUID.class), rs.getObject("created_by", UUID.class),
                        rs.getObject("updated_by", UUID.class),
                        rs.getTimestamp("created_at") == null ? null : rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at") == null ? null : rs.getTimestamp("updated_at").toInstant()),
                pageArgs.toArray());
        return new PageResponse<>(items, safePage, safeSize, total == null ? 0 : total);
    }

    @Transactional(readOnly = true)
    public TeamView get(UUID id) {
        scopeGuard.requireAnyScope("team:read");
        scopeGuard.assertCanAccessTeam(id, "team:read");
        return view(require(id));
    }

    /** 含历史区间：离队行保留 joined_at/left_at，供阵容留史回看（DOM-15）。 */
    @Transactional(readOnly = true)
    public List<MemberView> members(UUID id) {
        scopeGuard.requireAnyScope("team:read");
        scopeGuard.assertCanAccessTeam(id, "team:read");
        require(id);
        return jdbc.query("""
                select tm.id, tm.person_id, p.name as person_name, tm.role, tm.joined_at, tm.left_at
                  from team_member tm
                  join person p on p.id = tm.person_id
                 where tm.team_id = ?
                 order by tm.joined_at, tm.created_at
                """, (rs, rowNum) -> new MemberView(rs.getObject("id", UUID.class),
                        rs.getObject("person_id", UUID.class), rs.getString("person_name"), rs.getString("role"),
                        rs.getTimestamp("joined_at").toInstant(),
                        rs.getTimestamp("left_at") == null ? null : rs.getTimestamp("left_at").toInstant()),
                id);
    }

    // ------------------------------------------------------------------ 写入

    @Transactional
    public TeamView create(CreateCommand command) {
        scopeGuard.requireAnyScope("team:create");
        UUID actor = currentUser.principal().personId();
        String name = requireName(command.name());
        if (command.seasonTermId() == null || !terms.existsById(command.seasonTermId())) {
            throw ApiException.badRequest("TERM_NOT_FOUND", "赛季学期不存在");
        }
        if (teams.findBySeasonTermIdAndName(command.seasonTermId(), name).isPresent()) {
            throw ApiException.conflict("TEAM_NAME_EXISTS", "该赛季内队名已存在");
        }
        UUID captainId = command.captainPersonId() == null ? actor : command.captainPersonId();
        Person captain = persons.findById(captainId)
                .orElseThrow(() -> ApiException.badRequest("TEAM_CAPTAIN_REQUIRED", "队长人员不存在"));

        Team team = new Team();
        team.setCode(command.code() == null || command.code().isBlank()
                ? "T-" + UUID.randomUUID().toString().substring(0, 8) : command.code().trim());
        team.setName(name);
        team.setSeasonTermId(command.seasonTermId());
        team.setStatus(Team.DRAFT);
        team.setCaptainPersonId(captain.getId());
        team.setCreatedBy(actor);
        team.setUpdatedBy(actor);
        teams.saveAndFlush(team);

        insertMember(team, captain.getId(), TeamMember.CAPTAIN, actor);
        if (!captain.getId().equals(actor)) {
            insertMember(team, actor, TeamMember.MEMBER, actor);
        }
        // 队长获得本队 TEAM 范围的管理授权（权限矩阵 §4：CAPTAIN team:manage ◐）。
        accountService.assignInternal(captain.getId(), "CAPTAIN", "TEAM", team.getId(), "建队授予队长管理权");
        auditService.record("team.create", "team", team.getId(), null,
                Map.of("name", name, "captainPersonId", captain.getId().toString()), command.reason());
        return view(team);
    }

    @Transactional
    public TeamView update(UUID id, UpdateCommand command) {
        scopeGuard.requireAnyScope("team:manage");
        scopeGuard.assertCanAccessTeam(id, "team:manage");
        Team team = require(id);
        if (!Team.DRAFT.equals(team.getStatus()) && !Team.REJECTED.equals(team.getStatus())) {
            throw ApiException.conflict("TEAM_STATUS_INVALID", "只有草稿/被退回的队伍可以修改名称");
        }
        String name = requireName(command.name());
        teams.findBySeasonTermIdAndName(team.getSeasonTermId(), name)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw ApiException.conflict("TEAM_NAME_EXISTS", "该赛季内队名已存在");
                });
        Map<String, Object> before = Map.of("name", team.getName());
        team.setName(name);
        team.setUpdatedBy(currentUser.principal().personId());
        teams.saveAndFlush(team);
        auditService.record("team.update", "team", id, before, Map.of("name", name), command.reason());
        return view(team);
    }

    @Transactional
    public TeamView addMember(UUID id, MemberCommand command) {
        scopeGuard.requireAnyScope("team:manage");
        scopeGuard.assertCanAccessTeam(id, "team:manage");
        Team team = require(id);
        assertRosterEditable(team);
        if (command.personId() == null) {
            throw ApiException.badRequest("TEAM_MEMBER_REQUIRED", "必须指定人员");
        }
        Person person = persons.findById(command.personId())
                .orElseThrow(() -> ApiException.badRequest("TEAM_MEMBER_REQUIRED", "人员不存在"));
        if (members.findByTeamIdAndPersonIdAndLeftAtIsNull(id, person.getId()).isPresent()) {
            throw ApiException.conflict("TEAM_MEMBER_EXISTS", "该人员已在队");
        }
        UUID actor = currentUser.principal().personId();
        insertMember(team, person.getId(), TeamMember.MEMBER, actor);
        auditService.record("team.member_add", "team", id, null,
                Map.of("personId", person.getId().toString()), command.reason());
        reopenIfSizeBroken(team);
        return view(team);
    }

    /** 调队离队：结束旧行（left_at + 清 active_key），绝不 UPDATE 覆盖历史阵容（DOM-15）。 */
    @Transactional
    public TeamView removeMember(UUID id, UUID personId, String reason) {
        scopeGuard.requireAnyScope("team:manage");
        scopeGuard.assertCanAccessTeam(id, "team:manage");
        Team team = require(id);
        assertRosterEditable(team);
        if (personId.equals(team.getCaptainPersonId())) {
            throw ApiException.badRequest("TEAM_CAPTAIN_REQUIRED", "队长不可移除，请先变更队长");
        }
        TeamMember row = members.findByTeamIdAndPersonIdAndLeftAtIsNull(id, personId)
                .orElseThrow(() -> ApiException.notFound("该人员不在队"));
        row.setLeftAt(Instant.now());
        row.setActiveKey(null);
        members.saveAndFlush(row);
        auditService.record("team.member_remove", "team", id,
                Map.of("personId", personId.toString(), "joinedAt", row.getJoinedAt().toString()),
                Map.of("leftAt", row.getLeftAt().toString()), reason);
        reopenIfSizeBroken(team);
        return view(team);
    }

    // ------------------------------------------------------------------ 审批与公示

    @Transactional
    public TeamView submit(UUID id, String reason) {
        scopeGuard.requireAnyScope("team:create");
        scopeGuard.assertCanAccessTeam(id, "team:create");
        Team team = require(id);
        if (!Team.DRAFT.equals(team.getStatus()) && !Team.REJECTED.equals(team.getStatus())) {
            throw ApiException.conflict("TEAM_STATUS_INVALID", "只有草稿/被退回的队伍可以提交审批");
        }
        if (members.findByTeamIdAndPersonIdAndLeftAtIsNull(id, team.getCaptainPersonId()).isEmpty()) {
            throw ApiException.badRequest("TEAM_CAPTAIN_REQUIRED", "队长必须在队");
        }
        assertConfirmedSize(team);
        Map<String, Object> before = Map.of("status", team.getStatus());
        team.setStatus(Team.PENDING);
        team.setUpdatedBy(currentUser.principal().personId());
        teams.saveAndFlush(team);
        approvalService.open(ApprovalService.TEAM, team.getId(), team.getName(), 1);
        notificationService.notifyPermissionHolders("team:approve", "TEAM_SUBMIT",
                "队伍待审批：" + team.getName(), "队伍提交正式确认审批，请处理。", "TEAM", team.getId());
        auditService.record("team.submit", "team", id, before, Map.of("status", Team.PENDING), reason);
        return view(team);
    }

    @Transactional
    public TeamView approve(UUID id, String decision, String comment) {
        scopeGuard.requireGlobal("team:approve");
        Team team = require(id);
        if (!Team.PENDING.equals(team.getStatus())) {
            throw ApiException.conflict("TEAM_STATUS_INVALID", "只有待审批的队伍可以审批");
        }
        ApprovalInstance instance = approvalService.requirePending(ApprovalService.TEAM, id);
        approvalService.decide(instance, currentUser.principal().personId(), decision, comment);
        String status;
        if (ApprovalInstance.APPROVED.equals(instance.getStatus())) {
            assertConfirmedSize(team);
            status = Team.CONFIRMED;
        } else if ("RETURN".equals(decision)) {
            status = Team.DRAFT;
        } else {
            status = Team.REJECTED;
        }
        team.setStatus(status);
        team.setUpdatedBy(currentUser.principal().personId());
        teams.saveAndFlush(team);
        notificationService.notify(team.getCaptainPersonId(), "TEAM_DECISION",
                "队伍审批结果：" + team.getName(), "审批结论：" + status + "。意见：" + (comment == null ? "" : comment),
                "TEAM", team.getId());
        auditService.record("team." + status.toLowerCase(), "team", id, Map.of("status", Team.PENDING),
                Map.of("status", status), comment);
        return view(team);
    }

    /** 公示是独立动作（审批 ≠ 公示）：仅 CONFIRMED 且未公示过的队伍可发布。 */
    @Transactional
    public TeamView publish(UUID id, String reason) {
        scopeGuard.requireGlobal("team:approve");
        Team team = require(id);
        if (!Team.CONFIRMED.equals(team.getStatus()) || team.getPublishedAt() != null) {
            throw ApiException.conflict("TEAM_STATUS_INVALID", "只有已确认且未公示的队伍可以公示");
        }
        team.setPublishedAt(Instant.now());
        team.setPublishedBy(currentUser.principal().personId());
        team.setUpdatedBy(currentUser.principal().personId());
        teams.saveAndFlush(team);
        for (TeamMember member : members.findByTeamIdAndLeftAtIsNull(id)) {
            notificationService.notify(member.getPersonId(), "TEAM_PUBLISHED",
                    "队伍已公示：" + team.getName(), "队伍阵容已公示，赛季内生效。", "TEAM", id);
        }
        auditService.record("team.publish", "team", id, Map.of("published", false),
                Map.of("published", true), reason);
        return view(team);
    }

    // ------------------------------------------------------------------ 规则与校验

    /** BR-13：正式确认人数必须等于 rule_config.team.xcpc.size（BLOCK）；草稿可不满员。 */
    private void assertConfirmedSize(Team team) {
        int required = confirmedSize();
        if (required < 0) {
            return;
        }
        long active = members.countByTeamIdAndLeftAtIsNull(team.getId());
        if (active != required) {
            throw ApiException.conflict("TEAM_SIZE_NOT_CONFIRMED",
                    "正式队伍须满 " + required + " 人，当前 " + active + " 人（草稿可不满员）");
        }
    }

    /** 阈值取 rule_config；MANUAL/空值时不阻断（DOM-12 安全默认）。 */
    private int confirmedSize() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select rule_value, mode from rule_config where rule_key = 'team.xcpc.size'");
        if (rows.isEmpty()) {
            return 3;
        }
        Object value = rows.get(0).get("rule_value");
        if (!"BLOCK".equals(rows.get(0).get("mode")) || value == null) {
            return -1;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    /** 已确认队伍调队后人数不再满足规则 → 回到草稿重新走确认（安全默认，历史区间保留）。 */
    private void reopenIfSizeBroken(Team team) {
        if (!Team.CONFIRMED.equals(team.getStatus())) {
            return;
        }
        int required = confirmedSize();
        if (required < 0) {
            return;
        }
        long active = members.countByTeamIdAndLeftAtIsNull(team.getId());
        if (active != required) {
            team.setStatus(Team.DRAFT);
            team.setUpdatedBy(currentUser.principal().personId());
            teams.saveAndFlush(team);
            auditService.record("team.reopen", "team", team.getId(), Map.of("status", Team.CONFIRMED),
                    Map.of("status", Team.DRAFT, "activeMembers", active), "调队后人数不符，需重新确认");
        }
    }

    private void assertRosterEditable(Team team) {
        if (!ROSTER_EDITABLE.contains(team.getStatus())) {
            throw ApiException.conflict("TEAM_STATUS_INVALID", "审批中/已归档的队伍不可调整阵容");
        }
    }

    private void insertMember(Team team, UUID personId, String role, UUID actor) {
        TeamMember member = new TeamMember();
        member.setTeamId(team.getId());
        member.setPersonId(personId);
        member.setRole(role);
        member.setJoinedAt(Instant.now());
        member.setActiveKey(TeamMember.activeKey(team.getId(), personId));
        member.setCreatedBy(actor);
        members.saveAndFlush(member);
    }

    private String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw ApiException.badRequest("TEAM_NAME_REQUIRED", "队名不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 128) {
            throw ApiException.badRequest("TEAM_NAME_TOO_LONG", "队名不超过 128 字");
        }
        return trimmed;
    }

    private Team require(UUID id) {
        return teams.findById(id).orElseThrow(() -> ApiException.notFound("队伍不存在"));
    }

    private TeamView view(Team team) {
        return new TeamView(team.getId(), team.getCode(), team.getName(), team.getSeasonTermId(), team.getStatus(),
                team.getCaptainPersonId(), members.countByTeamIdAndLeftAtIsNull(team.getId()), team.getPublishedAt(),
                team.getPublishedBy(), team.getCreatedBy(), team.getUpdatedBy(), team.getCreatedAt(),
                team.getUpdatedAt());
    }

    // ------------------------------------------------------------------ 请求与视图

    public record CreateCommand(String name, String code, UUID seasonTermId, UUID captainPersonId, String reason) {
    }

    public record UpdateCommand(String name, String reason) {
    }

    public record MemberCommand(UUID personId, String reason) {
    }

    public record TeamView(UUID id, String code, String name, UUID seasonTermId, String status, UUID captainPersonId,
                           long memberCount, Instant publishedAt, UUID publishedBy, UUID createdBy, UUID updatedBy,
                           Instant createdAt, Instant updatedAt) {
    }

    public record MemberView(UUID id, UUID personId, String personName, String role, Instant joinedAt, Instant leftAt) {
    }
}