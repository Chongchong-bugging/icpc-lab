package cn.edu.scuec.icpc.lab.contest;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.common.PageResponse;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 竞赛与报名（WP-P0-22 先行，WP-P0-21/23 复用；FR-23/24/26；AT-08；DOM-15/28/36）。
 *
 * <p>状态机：报名 SUBMITTED →（校内审核通过）PENDING_EXTERNAL →（主办方回执）CONFIRMED；
 * 审核拒绝 → REJECTED；本人/队长撤回 → WITHDRAWN。PENDING_EXTERNAL 只表示「校内已通过、等待外部确认」，
 * 不得对外显示为报名成功（DOM-28 / AT-08）。
 *
 * <p>本类刻意使用 JdbcTemplate：竞赛表宽、字段配置化，避免 JPA 实体与迁移列漂移；
 * 数据范围过滤一律进 SQL（TECH-11）。
 */
@Service
public class ContestService {

    private static final String PERSON = "PERSON";
    private static final String TEAM = "TEAM";

    private static final String SUBMITTED = "SUBMITTED";
    private static final String PENDING_EXTERNAL = "PENDING_EXTERNAL";
    private static final String CONFIRMED = "CONFIRMED";
    private static final String REJECTED = "REJECTED";
    private static final String WITHDRAWN = "WITHDRAWN";

    private static final List<String> OPEN_STATUSES = List.of(SUBMITTED, PENDING_EXTERNAL, CONFIRMED);
    private static final List<String> ALL_STATUSES = List.of(SUBMITTED, PENDING_EXTERNAL, CONFIRMED, REJECTED,
            WITHDRAWN);

    private static final String CONTEST_COLUMNS = """
            select c.id, c.season_term_id, c.name, c.registration_mode, c.batch,
                   c.registration_open_at, c.registration_close_at, c.fields_json, c.eligibility_json,
                   c.status, c.external_organizer, c.created_at,
                   t.code as type_code, t.name as type_name
            from contest c join contest_type t on t.id = c.contest_type_id
            """;

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    public ContestService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                          AuditService auditService, NotificationService notificationService,
                          ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------ 赛事类型与配置

    public List<ContestTypeView> types() {
        return jdbc.query("""
                select id, code, name, description, active from contest_type order by code
                """, (rs, i) -> new ContestTypeView(rs.getObject("id", UUID.class), rs.getString("code"),
                rs.getString("name"), rs.getString("description"), rs.getBoolean("active")));
    }

    public PageResponse<ContestView> list(UUID termId, String status, int page, int size) {
        StringBuilder where = new StringBuilder(" where c.active = true");
        List<Object> args = new ArrayList<>();
        if (termId != null) {
            where.append(" and c.season_term_id = ?");
            args.add(termId);
        }
        if (status != null && !status.isBlank()) {
            if (!List.of("DRAFT", "OPEN", "CLOSED", "ARCHIVED").contains(status)) {
                throw ApiException.badRequest("CONTEST_STATUS_INVALID", "未知赛事状态：" + status);
            }
            where.append(" and c.status = ?");
            args.add(status);
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Long total = jdbc.queryForObject("select count(*) from contest c" + where, Long.class, args.toArray());
        args.add(safeSize);
        args.add((long) safePage * safeSize);
        List<ContestView> items = jdbc.query(CONTEST_COLUMNS + where + " order by c.created_at desc limit ? offset ?",
                this::mapContest, args.toArray());
        return new PageResponse<>(items, safePage, safeSize, total == null ? 0 : total);
    }

    public ContestView get(UUID id) {
        return load(id);
    }

    // ------------------------------------------------------------------ 赛季（FR-26 / WP-P0-23）

    /** 赛季视图：同一 term 下的多场赛事（含同赛季多轮网络预选赛）与报名/成绩计数。 */
    public SeasonView season(UUID termId) {
        List<Map<String, Object>> terms = jdbc.queryForList("select code, name from term where id = ?", termId);
        if (terms.isEmpty()) {
            throw ApiException.notFound("赛季不存在");
        }
        List<SeasonRound> rounds = jdbc.query("""
                select c.id, c.name, c.registration_mode, c.status,
                       c.registration_open_at, c.registration_close_at,
                       t.code as type_code, t.name as type_name,
                       (select count(*) from contest_registration r where r.contest_id = c.id
                          and r.status in ('SUBMITTED', 'PENDING_EXTERNAL', 'CONFIRMED')) as registration_count,
                       (select count(*) from contest_registration r where r.contest_id = c.id
                          and r.status = 'PENDING_EXTERNAL') as pending_external_count,
                       (select count(*) from contest_result r where r.contest_id = c.id) as result_count
                from contest c join contest_type t on t.id = c.contest_type_id
                where c.season_term_id = ?
                order by c.registration_open_at nulls last, c.created_at
                """, (rs, i) -> new SeasonRound(rs.getObject("id", UUID.class), rs.getString("name"),
                rs.getString("type_code"), rs.getString("type_name"), rs.getString("registration_mode"),
                rs.getString("status"), instant(rs, "registration_open_at"),
                instant(rs, "registration_close_at"), rs.getLong("registration_count"),
                rs.getLong("pending_external_count"), rs.getLong("result_count")), termId);
        int xcpcRounds = (int) rounds.stream()
                .filter(round -> "XCPC_NETWORK".equals(round.contestTypeCode())).count();
        return new SeasonView(termId, String.valueOf(terms.get(0).get("code")),
                String.valueOf(terms.get(0).get("name")), rounds.size(), xcpcRounds,
                xcpcRequiredSize(), rounds);
    }

    @Transactional
    public ContestView create(CreateCommand command) {
        scopeGuard.requireGlobal("contest:write");
        if (command.seasonTermId() == null || command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("CONTEST_INVALID", "赛季与赛事名称必填");
        }
        UUID typeId = jdbc.query("select id from contest_type where code = ? and active = true",
                rs -> rs.next() ? rs.getObject("id", UUID.class) : null, command.contestTypeCode());
        if (typeId == null) {
            throw ApiException.badRequest("CONTEST_TYPE_INVALID", "未知或已停用的赛事类型：" + command.contestTypeCode());
        }
        if (jdbc.queryForObject("select count(*) from term where id = ?", Integer.class, command.seasonTermId()) == 0) {
            throw ApiException.badRequest("CONTEST_INVALID", "赛季不存在");
        }
        String mode = command.registrationMode() == null ? PERSON : command.registrationMode();
        if (!List.of(PERSON, TEAM).contains(mode)) {
            throw ApiException.badRequest("REGISTRATION_MODE_INVALID", "报名方式只能是 PERSON 或 TEAM");
        }
        validateWindow(command.registrationOpenAt(), command.registrationCloseAt());

        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                insert into contest (id, season_term_id, contest_type_id, name, registration_mode, batch,
                    registration_open_at, registration_close_at, fields_json, eligibility_json, status,
                    external_organizer, created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?)
                """, id, command.seasonTermId(), typeId, command.name().trim(), mode, command.batch(),
                command.registrationOpenAt(), command.registrationCloseAt(), command.fieldsJson(),
                command.eligibilityJson(), command.externalOrganizer(), actor, actor);
        auditService.record("contest.create", "contest", id, null,
                Map.of("name", command.name(), "mode", mode), command.reason());
        return load(id);
    }

    @Transactional
    public ContestView update(UUID id, UpdateCommand command) {
        scopeGuard.requireGlobal("contest:write");
        ContestView before = load(id);
        String status = command.status() == null ? before.status() : command.status();
        if (!List.of("DRAFT", "OPEN", "CLOSED", "ARCHIVED").contains(status)) {
            throw ApiException.badRequest("CONTEST_STATUS_INVALID", "未知赛事状态：" + status);
        }
        OffsetDateTime openAt = command.registrationOpenAt() == null
                ? before.registrationOpenAt() : command.registrationOpenAt();
        OffsetDateTime closeAt = command.registrationCloseAt() == null
                ? before.registrationCloseAt() : command.registrationCloseAt();
        validateWindow(openAt, closeAt);
        jdbc.update("""
                update contest set name = coalesce(?, name), batch = coalesce(?, batch),
                    registration_open_at = ?, registration_close_at = ?,
                    fields_json = coalesce(?, fields_json), eligibility_json = coalesce(?, eligibility_json),
                    status = ?, external_organizer = coalesce(?, external_organizer), updated_by = ?,
                    updated_at = current_timestamp
                where id = ?
                """, command.name(), command.batch(), openAt, closeAt, command.fieldsJson(),
                command.eligibilityJson(), status, command.externalOrganizer(),
                currentUser.principal().personId(), id);
        auditService.record("contest.update", "contest", id,
                Map.of("status", before.status()), Map.of("status", status), command.reason());
        return load(id);
    }

    // ------------------------------------------------------------------ 报名

    @Transactional
    public RegistrationView register(UUID contestId, RegisterCommand command) {
        ContestView contest = load(contestId);
        assertRegistrationOpen(contest);
        UUID actor = currentUser.principal().personId();
        boolean global = scopeGuard.hasGlobal("registration:create");

        UUID personId = command.personId();
        UUID teamId = command.teamId();
        if (TEAM.equals(contest.registrationMode())) {
            if (teamId == null || personId != null) {
                throw ApiException.badRequest("REGISTRATION_MODE_INVALID", "该赛事要求以队伍报名");
            }
            if (!global) {
                requireCaptain(teamId, actor);
            }
            checkTeamEligibility(contest, teamId);
        } else {
            if (personId == null) {
                personId = actor;
            }
            if (command.teamId() != null) {
                throw ApiException.badRequest("REGISTRATION_MODE_INVALID", "该赛事要求以个人报名");
            }
            if (!personId.equals(actor) && !global) {
                throw ApiException.forbidden("FORBIDDEN", "只能为本人报名");
            }
            if (!personExists(personId)) {
                throw ApiException.badRequest("REGISTRATION_ELIGIBILITY_FAILED", "报名人员不存在");
            }
            checkPersonEligibility(contest, personId);
        }
        String subjectKey = (personId != null ? personId : teamId).toString();

        RegistrationView existing = findRegistration(contestId, subjectKey);
        int version = 1;
        if (existing != null) {
            if (!List.of(REJECTED, WITHDRAWN).contains(existing.status())) {
                throw ApiException.conflict("REGISTRATION_EXISTS", "该项目已有进行中的报名");
            }
            version = existing.versionNo() + 1;
            jdbc.update("""
                    update contest_registration set status = ?, version_no = ?, form_json = ?,
                        submitted_at = current_timestamp, reviewed_at = null, reviewed_by = null,
                        external_confirmed_at = null, external_confirmed_by = null,
                        note = ?, updated_by = ?, updated_at = current_timestamp
                    where id = ?
                    """, SUBMITTED, version, command.formJson(), command.note(), actor,
                    existing.id());
        } else {
            UUID registrationId = UUID.randomUUID();
            jdbc.update("""
                    insert into contest_registration (id, contest_id, subject_type, subject_key, person_id, team_id,
                        status, version_no, form_json, note, created_by, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, registrationId, contestId, personId != null ? PERSON : TEAM, subjectKey, personId, teamId,
                    SUBMITTED, version, command.formJson(), command.note(), actor, actor);
            existing = new RegistrationView(registrationId, contestId, personId != null ? PERSON : TEAM,
                    personId, null, teamId, null, contest.batch(), SUBMITTED, version, command.formJson(),
                    command.note(), Instant.now(), null, null);
        }
        writeSnapshot(existing.id(), version, personId, teamId);
        auditService.record("contest.registration.submit", "contest_registration", existing.id(), null,
                Map.of("contestId", contestId.toString(), "subjectKey", subjectKey, "status", SUBMITTED),
                command.reason());
        notifyReviewers(contest, existing.id(), "新的赛事报名待审核：" + contest.name());
        return getRegistration(existing.id());
    }

    public PageResponse<RegistrationView> mine(int page, int size) {
        UUID actor = currentUser.principal().personId();
        return listRegistrations(null, null, page, size, """
                and (r.person_id = ? or r.team_id in (
                    select team_id from team_member where person_id = ? and left_at is null))
                """, List.of(actor, actor), true);
    }

    public PageResponse<RegistrationView> listRegistrations(UUID contestId, String status, int page, int size) {
        // contestId/status 由内部方法统一拼参数，这里的 scopeArgs 只承载数据范围条件。
        String scope = "";
        List<Object> scopeArgs = List.of();
        if (!scopeGuard.hasGlobal("registration:review")) {
            UUID actor = currentUser.principal().personId();
            scope = """
                    and (r.person_id = ? or r.team_id in (
                        select team_id from team_member where person_id = ? and left_at is null))
                    """;
            scopeArgs = List.of(actor, actor);
        }
        return listRegistrations(contestId, status, page, size, scope, scopeArgs, false);
    }

    @Transactional
    public RegistrationView review(UUID id, ReviewCommand command) {
        RegistrationView reg = getRegistration(id);
        if (!SUBMITTED.equals(reg.status())) {
            throw ApiException.conflict("REGISTRATION_STATUS_INVALID", "只有待审核报名可审核");
        }
        assertNotSelfApproval(reg);
        String decision = command.decision();
        if (!List.of("APPROVE", "REJECT").contains(decision)) {
            throw ApiException.badRequest("REGISTRATION_STATUS_INVALID", "decision 只能是 APPROVE 或 REJECT");
        }
        String next = "APPROVE".equals(decision) ? PENDING_EXTERNAL : REJECTED;
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                update contest_registration set status = ?, reviewed_at = current_timestamp, reviewed_by = ?,
                    note = coalesce(?, note), updated_by = ?, updated_at = current_timestamp
                where id = ?
                """, next, actor, command.comment(), actor, id);
        auditService.record("contest.registration.review", "contest_registration", id,
                Map.of("status", SUBMITTED), Map.of("status", next, "decision", decision), command.comment());
        String title = "APPROVE".equals(decision) ? "报名已通过校内审核，待主办方确认" : "报名未通过校内审核";
        notifyApplicant(reg, title, command.comment());
        return getRegistration(id);
    }

    @Transactional
    public RegistrationView externalConfirm(UUID id, ExternalConfirmCommand command) {
        RegistrationView reg = getRegistration(id);
        if (!PENDING_EXTERNAL.equals(reg.status())) {
            throw ApiException.conflict("REGISTRATION_STATUS_INVALID", "只有待外部确认的报名可登记回执");
        }
        UUID actor = currentUser.principal().personId();
        String next = command.confirmed() ? CONFIRMED : REJECTED;
        jdbc.update("""
                update contest_registration set status = ?, external_confirmed_at = current_timestamp,
                    external_confirmed_by = ?, note = coalesce(?, note), updated_by = ?,
                    updated_at = current_timestamp
                where id = ?
                """, next, actor, command.note(), actor, id);
        auditService.record("contest.registration.external_confirm", "contest_registration", id,
                Map.of("status", PENDING_EXTERNAL), Map.of("status", next), command.note());
        notifyApplicant(reg, command.confirmed() ? "主办方已确认报名成功" : "主办方未确认报名",
                command.note());
        return getRegistration(id);
    }

    @Transactional
    public RegistrationView withdraw(UUID id, String reason) {
        RegistrationView reg = getRegistration(id);
        if (!List.of(SUBMITTED, PENDING_EXTERNAL).contains(reg.status())) {
            throw ApiException.conflict("REGISTRATION_STATUS_INVALID", "当前状态不可撤回");
        }
        UUID actor = currentUser.principal().personId();
        boolean own = PERSON.equals(reg.subjectType())
                ? reg.personId().equals(actor)
                : isCaptain(reg.teamId(), actor);
        if (!own && !scopeGuard.hasGlobal("registration:create")) {
            throw ApiException.forbidden("FORBIDDEN", "只能撤回本人或本队的报名");
        }
        jdbc.update("""
                update contest_registration set status = ?, note = coalesce(?, note), updated_by = ?,
                    updated_at = current_timestamp
                where id = ?
                """, WITHDRAWN, reason, actor, id);
        auditService.record("contest.registration.withdraw", "contest_registration", id,
                Map.of("status", reg.status()), Map.of("status", WITHDRAWN), reason);
        return getRegistration(id);
    }

    /** FR-25 报名补正：本人/本队或具备 registration:create 的人可补正；补正后重新进入待审核，历史留版本。 */
    @Transactional
    public RegistrationView supplement(UUID id, SupplementCommand command) {
        RegistrationView reg = getRegistration(id);
        if (!List.of(SUBMITTED, REJECTED).contains(reg.status())) {
            throw ApiException.conflict("REGISTRATION_STATUS_INVALID", "只有待审核或被拒的报名可补正");
        }
        UUID actor = currentUser.principal().personId();
        boolean own = PERSON.equals(reg.subjectType())
                ? reg.personId() != null && reg.personId().equals(actor)
                : reg.teamId() != null && scopeGuard.teamIdsOf(actor).contains(reg.teamId());
        if (!own && !scopeGuard.hasGlobal("registration:create")) {
            throw ApiException.forbidden("FORBIDDEN", "只能补正本人或本队的报名");
        }
        if (command.reason() == null || command.reason().isBlank()) {
            throw ApiException.badRequest("REGISTRATION_REASON_REQUIRED", "补正需要说明原因");
        }
        int nextVersion = reg.versionNo() + 1;
        jdbc.update("""
                update contest_registration set version_no = ?, form_json = coalesce(?, form_json),
                    note = coalesce(?, note), status = 'SUBMITTED', submitted_at = current_timestamp,
                    reviewed_at = null, reviewed_by = null, updated_by = ?, updated_at = current_timestamp
                where id = ?
                """, nextVersion, command.formJson(), command.note(), actor, id);
        jdbc.update("""
                insert into contest_registration_revision (id, registration_id, version_no, form_json, note, reason,
                    created_by, created_at)
                values (?, ?, ?, ?, ?, ?, ?, current_timestamp)
                """, UUID.randomUUID(), id, nextVersion, command.formJson(), command.note(), command.reason(), actor);
        auditService.record("contest.registration.supplement", "contest_registration", id,
                Map.of("versionNo", reg.versionNo(), "status", reg.status()),
                Map.of("versionNo", nextVersion, "status", SUBMITTED), command.reason());
        notifyReviewers(load(reg.contestId()), id, "报名已补正并重新提交：" + reg.subjectType());
        return getRegistration(id);
    }

    /** 报名历史（版本、补正原因）。 */
    public List<RevisionView> revisions(UUID id) {
        detail(id);
        return jdbc.query("""
                select version_no, form_json, note, reason, created_by, created_at
                from contest_registration_revision where registration_id = ? order by version_no
                """, (rs, i) -> new RevisionView(rs.getInt("version_no"), rs.getString("form_json"),
                rs.getString("note"), rs.getString("reason"), rs.getObject("created_by", UUID.class),
                instant(rs, "created_at")), id);
    }

    public record SupplementCommand(String formJson, String note, String reason) {
    }

    public record RevisionView(int versionNo, String formJson, String note, String reason,
                               UUID createdBy, java.time.Instant createdAt) {
    }
    public RegistrationView getRegistration(UUID id) {
        List<RegistrationView> rows = jdbc.query("""
                select r.*, p.name as person_name, t.name as team_name, c.batch
                from contest_registration r
                left join person p on p.id = r.person_id
                left join team t on t.id = r.team_id
                join contest c on c.id = r.contest_id
                where r.id = ?
                """, this::mapRegistration, id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("报名不存在");
        }
        return rows.get(0);
    }

    /** 单条报名详情：本人、本队成员或具备审核范围的人可看（TECH-11 范围过滤）。 */
    public RegistrationView detail(UUID id) {
        RegistrationView reg = getRegistration(id);
        if (scopeGuard.hasGlobal("registration:review")) {
            return reg;
        }
        UUID actor = currentUser.principal().personId();
        boolean own = PERSON.equals(reg.subjectType())
                ? reg.personId() != null && reg.personId().equals(actor)
                : reg.teamId() != null && scopeGuard.teamIdsOf(actor).contains(reg.teamId());
        if (!own) {
            throw ApiException.forbidden("FORBIDDEN", "只能查看本人或本队的报名");
        }
        return reg;
    }

    /** 报名阵容快照（DOM-15）：返回全部版本，客户端按 versionNo 分组。 */
    public List<SnapshotMember> snapshot(UUID registrationId) {
        detail(registrationId);
        return jdbc.query("""
                select person_id, person_name, grade, role, version_no, snapshot_at
                from contest_registration_member where registration_id = ?
                order by version_no, role, person_name
                """, (rs, i) -> new SnapshotMember(rs.getObject("person_id", UUID.class),
                rs.getString("person_name"), rs.getString("grade"), rs.getString("role"),
                rs.getInt("version_no"), instant(rs, "snapshot_at")), registrationId);
    }

    /** DOM-36：报名按状态分列；团队报名同时给出队数与人数，撤回/拒绝不计入人数。 */
    public RegistrationStats stats(UUID contestId) {
        load(contestId);
        Map<String, Long> byStatus = new LinkedHashMap<>();
        ALL_STATUSES.forEach(status -> byStatus.put(status, 0L));
        jdbc.query("select status, count(*) as cnt from contest_registration where contest_id = ? group by status",
                rs -> {
                    byStatus.put(rs.getString("status"), rs.getLong("cnt"));
                }, contestId);
        Long teamCount = jdbc.queryForObject("""
                select count(*) from contest_registration
                where contest_id = ? and subject_type = 'TEAM' and status <> 'WITHDRAWN'
                """, Long.class, contestId);
        Long personCount = jdbc.queryForObject("""
                select count(*) from (
                    select person_id as pid from contest_registration
                    where contest_id = ? and subject_type = 'PERSON' and status <> 'WITHDRAWN'
                    union
                    select m.person_id as pid from contest_registration r
                    join contest_registration_member m
                      on m.registration_id = r.id and m.version_no = r.version_no
                    where r.contest_id = ? and r.subject_type = 'TEAM' and r.status <> 'WITHDRAWN'
                ) participants
                """, Long.class, contestId, contestId);
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        return new RegistrationStats(byStatus, total, teamCount == null ? 0 : teamCount,
                personCount == null ? 0 : personCount);
    }

    // ------------------------------------------------------------------ 内部实现

    private PageResponse<RegistrationView> listRegistrations(UUID contestId, String status, int page, int size,
                                                             String scope, List<Object> scopeArgs,
                                                             boolean alreadyScoped) {
        StringBuilder where = new StringBuilder(" where 1 = 1");
        List<Object> args = new ArrayList<>();
        if (contestId != null) {
            where.append(" and r.contest_id = ?");
            args.add(contestId);
        }
        if (status != null && !status.isBlank()) {
            if (!ALL_STATUSES.contains(status)) {
                throw ApiException.badRequest("REGISTRATION_STATUS_INVALID", "未知报名状态：" + status);
            }
            where.append(" and r.status = ?");
            args.add(status);
        }
        where.append(scope);
        args.addAll(scopeArgs);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        String base = """
                from contest_registration r
                left join person p on p.id = r.person_id
                left join team t on t.id = r.team_id
                join contest c on c.id = r.contest_id
                """;
        Long total = jdbc.queryForObject("select count(*) " + base + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add((long) safePage * safeSize);
        List<RegistrationView> items = jdbc.query("""
                select r.*, p.name as person_name, t.name as team_name, c.batch
                """ + base + where + " order by r.submitted_at desc limit ? offset ?",
                this::mapRegistration, pageArgs.toArray());
        return new PageResponse<>(items, safePage, safeSize, total == null ? 0 : total);
    }

    private RegistrationView findRegistration(UUID contestId, String subjectKey) {
        List<RegistrationView> rows = jdbc.query("""
                select r.*, p.name as person_name, t.name as team_name, c.batch
                from contest_registration r
                left join person p on p.id = r.person_id
                left join team t on t.id = r.team_id
                join contest c on c.id = r.contest_id
                where r.contest_id = ? and r.subject_key = ?
                """, this::mapRegistration, contestId, subjectKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private ContestView load(UUID id) {
        List<ContestView> rows = jdbc.query(CONTEST_COLUMNS + " where c.id = ?", this::mapContest, id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("赛事不存在");
        }
        return rows.get(0);
    }

    private void assertRegistrationOpen(ContestView contest) {
        if (!"OPEN".equals(contest.status())) {
            throw ApiException.conflict("REGISTRATION_CLOSED", "赛事未开放报名");
        }
        Instant now = Instant.now();
        if (contest.registrationOpenAt() != null && now.isBefore(contest.registrationOpenAt().toInstant())) {
            throw ApiException.conflict("REGISTRATION_CLOSED", "报名尚未开始");
        }
        if (contest.registrationCloseAt() != null && now.isAfter(contest.registrationCloseAt().toInstant())) {
            throw ApiException.conflict("REGISTRATION_CLOSED", "报名已截止");
        }
    }

    private void checkPersonEligibility(ContestView contest, UUID personId) {
        JsonNode eligibility = parseJson(contest.eligibilityJson());
        if (eligibility != null && eligibility.path("memberOnly").asBoolean(false)) {
            Integer memberships = jdbc.queryForObject(
                    "select count(*) from membership where person_id = ? and active_key is not null",
                    Integer.class, personId);
            if (memberships == null || memberships == 0) {
                throw ApiException.conflict("REGISTRATION_ELIGIBILITY_FAILED", "该赛事仅限在册会员报名");
            }
        }
        if (eligibility != null && eligibility.hasNonNull("minGrade")) {
            Integer grade = jdbc.queryForObject("select grade from person where id = ?", Integer.class, personId);
            if (grade == null || grade < eligibility.path("minGrade").asInt()) {
                throw ApiException.conflict("REGISTRATION_ELIGIBILITY_FAILED", "年级不满足赛事资格");
            }
        }
        // BR-15 / AT-07：暑训按年级分档报名。NEWBIE=大一（grade 1），HIGH=高年级（grade >= 2）；
        // 混合年级队伍的分类待业务确认（Q-B3-01 同类），确认前只支持单档。
        if (eligibility != null && eligibility.hasNonNull("gradeBand")) {
            String band = eligibility.path("gradeBand").asText();
            if (!List.of("NEWBIE", "HIGH").contains(band)) {
                throw ApiException.badRequest("REGISTRATION_ELIGIBILITY_FAILED", "未知年级档位：" + band);
            }
            Integer grade = jdbc.queryForObject("select grade from person where id = ?", Integer.class, personId);
            boolean ok = grade != null && ("NEWBIE".equals(band) ? grade <= 1 : grade >= 2);
            if (!ok) {
                throw ApiException.conflict("REGISTRATION_ELIGIBILITY_FAILED",
                        "年级不属于该档位（" + ("NEWBIE".equals(band) ? "新生" : "高年级") + "）");
            }
        }
    }

    private void checkTeamEligibility(ContestView contest, UUID teamId) {
        Integer teamRows = jdbc.queryForObject("select count(*) from team where id = ?", Integer.class, teamId);
        if (teamRows == null || teamRows == 0) {
            throw ApiException.badRequest("REGISTRATION_ELIGIBILITY_FAILED", "队伍不存在");
        }
        JsonNode eligibility = parseJson(contest.eligibilityJson());
        boolean requiresConfirmed = eligibility == null || eligibility.path("teamConfirmed").asBoolean(true);
        if (requiresConfirmed) {
            String status = jdbc.queryForObject("select status from team where id = ?", String.class, teamId);
            if (!"CONFIRMED".equals(status)) {
                throw ApiException.conflict("REGISTRATION_ELIGIBILITY_FAILED", "队伍尚未确认，不能报名");
            }
        }
        Integer requiredSize = eligibility == null || !eligibility.hasNonNull("teamSize")
                ? null : eligibility.path("teamSize").asInt();
        if (requiredSize == null && "XCPC_NETWORK".equals(contest.contestTypeCode())) {
            // BR-13 / DOM-12：XCPC 队伍人数取规则 team.xcpc.size（BLOCK，默认 3 人）；
            // 规则改为非 BLOCK 时只提示不阻断（阈值判定仍以规则配置为准）。
            requiredSize = xcpcRequiredSize();
        }
        if (requiredSize != null) {
            Integer size = jdbc.queryForObject(
                    "select count(*) from team_member where team_id = ? and left_at is null", Integer.class, teamId);
            if (size == null || !size.equals(requiredSize)) {
                throw ApiException.conflict("REGISTRATION_ELIGIBILITY_FAILED",
                        "队伍人数不符合赛事要求（要求 " + requiredSize + " 人）");
            }
        }
    }

    /** XCPC 队伍人数：取 rule_config；空/非法回退 3；非 BLOCK 时返回 null（不阻断，安全默认）。 */
    private Integer xcpcRequiredSize() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select rule_value, mode from rule_config where rule_key = 'team.xcpc.size'");
        if (rows.isEmpty()) {
            return 3;
        }
        if (!"BLOCK".equals(rows.get(0).get("mode"))) {
            return null;
        }
        Object value = rows.get(0).get("rule_value");
        if (value == null) {
            return 3;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException ex) {
            return 3;
        }
    }

    private void writeSnapshot(UUID registrationId, int version, UUID personId, UUID teamId) {
        if (personId != null) {
            List<Map<String, Object>> person = jdbc.query("select name, grade from person where id = ?",
                    (rs, i) -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("name", rs.getString("name"));
                        row.put("grade", rs.getString("grade"));
                        return row;
                    }, personId);
            if (person.isEmpty()) {
                throw ApiException.badRequest("REGISTRATION_ELIGIBILITY_FAILED", "报名人员不存在");
            }
            jdbc.update("""
                    insert into contest_registration_member
                        (id, registration_id, version_no, person_id, person_name, grade, role)
                    values (?, ?, ?, ?, ?, ?, 'CAPTAIN')
                    """, UUID.randomUUID(), registrationId, version, personId, person.get(0).get("name"),
                    person.get(0).get("grade"));
            return;
        }
        List<TeamRow> members = jdbc.query("""
                select tm.person_id, tm.role, p.name, p.grade
                from team_member tm join person p on p.id = tm.person_id
                where tm.team_id = ? and tm.left_at is null
                order by case when tm.role = 'CAPTAIN' then 0 else 1 end, p.name
                """, (rs, i) -> new TeamRow(rs.getObject("person_id", UUID.class), rs.getString("name"),
                rs.getString("grade"), rs.getString("role")), teamId);
        for (TeamRow member : members) {
            jdbc.update("""
                    insert into contest_registration_member
                        (id, registration_id, version_no, person_id, person_name, grade, role)
                    values (?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), registrationId, version, member.personId(),
                    member.name(), member.grade(), member.role());
        }
    }

    private record TeamRow(UUID personId, String name, String grade, String role) {
    }

    private void requireCaptain(UUID teamId, UUID actor) {
        if (!isCaptain(teamId, actor)) {
            throw ApiException.forbidden("REGISTRATION_NOT_CAPTAIN", "只有队长可提交队伍报名");
        }
    }

    private boolean isCaptain(UUID teamId, UUID actor) {
        Integer count = jdbc.queryForObject("""
                select count(*) from team_member
                where team_id = ? and person_id = ? and role = 'CAPTAIN' and left_at is null
                """, Integer.class, teamId, actor);
        return count != null && count > 0;
    }

    private boolean personExists(UUID personId) {
        Integer count = jdbc.queryForObject("select count(*) from person where id = ?", Integer.class, personId);
        return count != null && count > 0;
    }

    private void assertNotSelfApproval(RegistrationView reg) {
        UUID actor = currentUser.principal().personId();
        if (PERSON.equals(reg.subjectType())) {
            scopeGuard.assertNotSelf(reg.personId());
        } else if (isCaptain(reg.teamId(), actor)) {
            throw ApiException.forbidden("SELF_APPROVAL_DENIED", "本人不得审批自己提交的报名（I-07）");
        }
    }

    private void notifyReviewers(ContestView contest, UUID registrationId, String title) {
        notificationService.notifyPermissionHolders("registration:review", "CONTEST_REGISTRATION_SUBMITTED",
                title, "赛事：" + contest.name(), "contest_registration", registrationId);
    }

    private void notifyApplicant(RegistrationView reg, String title, String body) {
        UUID recipient = PERSON.equals(reg.subjectType()) ? reg.personId() : captainOf(reg.teamId());
        if (recipient != null) {
            notificationService.notify(recipient, "CONTEST_REGISTRATION_UPDATED", title, body,
                    "contest_registration", reg.id());
        }
    }

    private UUID captainOf(UUID teamId) {
        List<UUID> rows = jdbc.query("""
                select person_id from team_member
                where team_id = ? and role = 'CAPTAIN' and left_at is null
                """, (rs, i) -> rs.getObject("person_id", UUID.class), teamId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private JsonNode parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            throw ApiException.badRequest("CONTEST_CONFIG_INVALID", "赛事配置不是合法 JSON");
        }
    }

    private void validateWindow(OffsetDateTime openAt, OffsetDateTime closeAt) {
        if (openAt != null && closeAt != null && closeAt.isBefore(openAt)) {
            throw ApiException.badRequest("CONTEST_INVALID", "报名截止时间不能早于开始时间");
        }
    }

    private ContestView mapContest(ResultSet rs, int rowNum) throws SQLException {
        return new ContestView(rs.getObject("id", UUID.class), rs.getObject("season_term_id", UUID.class),
                rs.getString("type_code"), rs.getString("type_name"), rs.getString("name"),
                rs.getString("registration_mode"), rs.getString("batch"),
                offsetDateTime(rs, "registration_open_at"), offsetDateTime(rs, "registration_close_at"),
                rs.getString("fields_json"), rs.getString("eligibility_json"), rs.getString("status"),
                rs.getString("external_organizer"), instant(rs, "created_at"));
    }

    private RegistrationView mapRegistration(ResultSet rs, int rowNum) throws SQLException {
        return new RegistrationView(rs.getObject("id", UUID.class), rs.getObject("contest_id", UUID.class),
                rs.getString("subject_type"), rs.getObject("person_id", UUID.class), rs.getString("person_name"),
                rs.getObject("team_id", UUID.class), rs.getString("team_name"), rs.getString("batch"),
                rs.getString("status"), rs.getInt("version_no"), rs.getString("form_json"),
                rs.getString("note"), instant(rs, "submitted_at"), instant(rs, "reviewed_at"),
                instant(rs, "external_confirmed_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime offsetDateTime(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant().atOffset(java.time.ZoneOffset.UTC);
    }

    // ------------------------------------------------------------------ 视图与命令

    public record ContestTypeView(UUID id, String code, String name, String description, boolean active) {
    }

    public record SeasonView(UUID termId, String termCode, String termName, int roundCount, int xcpcRoundCount,
                             Integer teamSize, List<SeasonRound> rounds) {
    }

    public record SeasonRound(UUID id, String name, String contestTypeCode, String contestTypeName,
                              String registrationMode, String status, Instant registrationOpenAt,
                              Instant registrationCloseAt, long registrationCount, long pendingExternalCount,
                              long resultCount) {
    }

    public record ContestView(UUID id, UUID seasonTermId, String contestTypeCode, String contestTypeName,
                              String name, String registrationMode, String batch,
                              OffsetDateTime registrationOpenAt, OffsetDateTime registrationCloseAt,
                              String fieldsJson, String eligibilityJson, String status,
                              String externalOrganizer, Instant createdAt) {
    }

    public record CreateCommand(UUID seasonTermId, String contestTypeCode, String name, String registrationMode,
                                String batch, OffsetDateTime registrationOpenAt,
                                OffsetDateTime registrationCloseAt, String fieldsJson, String eligibilityJson,
                                String externalOrganizer, String reason) {
    }

    public record UpdateCommand(String name, String batch, OffsetDateTime registrationOpenAt,
                                OffsetDateTime registrationCloseAt, String fieldsJson, String eligibilityJson,
                                String status, String externalOrganizer, String reason) {
    }

    public record RegisterCommand(UUID personId, UUID teamId, String formJson, String note, String reason) {
    }

    public record RegistrationView(UUID id, UUID contestId, String subjectType, UUID personId, String personName,
                                   UUID teamId, String teamName, String batch, String status, int versionNo,
                                   String formJson, String note, Instant submittedAt, Instant reviewedAt,
                                   Instant externalConfirmedAt) {
    }

    public record SnapshotMember(UUID personId, String personName, String grade, String role, int versionNo,
                                 Instant snapshotAt) {
    }

    public record RegistrationStats(Map<String, Long> byStatus, long total, long teamCount, long personCount) {
    }

    public record ReviewCommand(String decision, String comment) {
    }

    public record ExternalConfirmCommand(boolean confirmed, String note) {
    }
}