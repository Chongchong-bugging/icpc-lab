package cn.edu.scuec.icpc.lab.season;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * P1-3 赛季报名与备战：内部排序与赛站名额（FR-27）、正赛备战与每周模拟赛（FR-28）。
 *
 * <p>红线：排序公式未确认（Q-08）前只登记人工名次与依据，不自动折算；名额只校验上限，不代替人工决策；
 * 每周模拟赛不足只提示（BR-17 提示项），不阻断训练与报名。权限复用既有 contest:read / contest:write，
 * 不新增权限码。</p>
 */
@Service
public class SeasonService {

    /** BR-17：正赛队伍每周至少 3 次模拟赛（只提示）。 */
    static final int RECOMMENDED_MOCKS_PER_WEEK = 3;

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;

    public SeasonService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                         AuditService auditService, NotificationService notificationService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    public record RankingView(UUID id, UUID termId, String name, String method, String ruleNote, String status,
                              String note, long entryCount, long selectedCount, List<EntryView> entries) {
    }

    public record EntryView(UUID id, UUID teamId, String teamName, Integer rankNo, Integer points,
                            boolean selected, String note) {
    }

    public record RankingCommand(UUID termId, String name, String ruleNote, String note) {
    }

    public record EntryCommand(UUID teamId, Integer rankNo, Integer points, Boolean selected, String note) {
    }

    public record QuotaView(UUID id, UUID termId, String station, int quota, String note) {
    }

    public record QuotaCommand(UUID termId, String station, Integer quota, String note) {
    }

    public record PreparationView(UUID id, UUID termId, UUID teamId, String teamName, String station, String status,
                                  String note, long mockCount, long mocksLast7Days, List<String> warnings) {
    }

    public record PreparationCommand(UUID termId, UUID teamId, String station, String note) {
    }

    public record MockView(UUID id, UUID termId, UUID teamId, String teamName, String name, Instant heldAt,
                           boolean completed, String formationNote, String scoreSummary, String reviewNote) {
    }

    public record MockCommand(UUID termId, UUID teamId, String name, Instant heldAt, Boolean completed,
                              String formationNote, String scoreSummary, String reviewNote) {
    }

    public record MaterialView(UUID id, UUID termId, String station, String title, String url, String note) {
    }

    public record MaterialCommand(UUID termId, String station, String title, String url, String note) {
    }

    public record SummaryView(UUID id, UUID termId, String station, String content, Instant createdAt) {
    }

    public record SummaryCommand(UUID termId, String station, String content) {
    }

    // ---------------------------------------------------------------- FR-27 排序

    public List<RankingView> rankings(UUID termId) {
        scopeGuard.requireAnyScope("contest:read");
        List<RankingView> rows = jdbc.query("""
                select id, term_id, name, method, rule_note, status, note
                  from season_ranking where term_id = ?
                 order by created_at desc
                """, (rs, i) -> new RankingView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("name"), rs.getString("method"), rs.getString("rule_note"), rs.getString("status"),
                rs.getString("note"), 0, 0, List.of()), termId);
        List<RankingView> result = new ArrayList<>();
        for (RankingView row : rows) {
            List<EntryView> entries = entries(row.id());
            long selected = entries.stream().filter(EntryView::selected).count();
            result.add(new RankingView(row.id(), row.termId(), row.name(), row.method(), row.ruleNote(), row.status(),
                    row.note(), entries.size(), selected, entries));
        }
        return result;
    }

    @Transactional
    public RankingView createRanking(RankingCommand command) {
        scopeGuard.requireGlobal("contest:write");
        requireTerm(command.termId());
        if (command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("SEASON_RANKING_INVALID", "排序名称不能为空");
        }
        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        try {
            jdbc.update("""
                    insert into season_ranking (id, term_id, name, method, rule_note, status, note, created_by,
                        created_at, updated_at)
                    values (?, ?, ?, 'MANUAL', ?, 'DRAFT', ?, ?, current_timestamp, current_timestamp)
                    """, id, command.termId(), command.name().trim(), command.ruleNote(), command.note(), actor);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("SEASON_RANKING_EXISTS", "同一赛季已有同名排序");
        }
        auditService.record("season.ranking.create", "season_ranking", id, null,
                Map.of("name", command.name().trim(), "termId", command.termId().toString()),
                "赛季内部排序（人工登记名次，公式未确认）");
        return getRanking(id);
    }

    public RankingView getRanking(UUID id) {
        return rankings(termOfRanking(id)).stream().filter(r -> r.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("排序不存在"));
    }

    @Transactional
    public RankingView addEntry(UUID rankingId, EntryCommand command) {
        scopeGuard.requireGlobal("contest:write");
        RankingView ranking = getRanking(rankingId);
        if (!"DRAFT".equals(ranking.status())) {
            throw ApiException.conflict("SEASON_RANKING_CONFIRMED", "排序已确认，不能继续登记");
        }
        if (command.teamId() == null) {
            throw ApiException.badRequest("SEASON_RANKING_INVALID", "必须指定队伍");
        }
        if (command.rankNo() != null && command.rankNo() < 1) {
            throw ApiException.badRequest("SEASON_RANKING_INVALID", "名次必须为正整数");
        }
        requireTeam(command.teamId());
        UUID actor = currentUser.principal().personId();
        try {
            jdbc.update("""
                    insert into season_ranking_entry (id, ranking_id, team_id, rank_no, points, selected, note,
                        created_by, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                    """, UUID.randomUUID(), rankingId, command.teamId(), command.rankNo(), command.points(),
                    Boolean.TRUE.equals(command.selected()), command.note(), actor);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("SEASON_RANKING_ENTRY_EXISTS", "该队伍已在排序中");
        }
        auditService.record("season.ranking.entry", "season_ranking", rankingId, null,
                Map.of("teamId", command.teamId().toString(), "rankNo", String.valueOf(command.rankNo())),
                "登记内部排序（人工依据待确认）");
        return getRanking(rankingId);
    }

    @Transactional
    public RankingView confirmRanking(UUID id, String reason) {
        scopeGuard.requireGlobal("contest:write");
        RankingView ranking = getRanking(id);
        if (!"DRAFT".equals(ranking.status())) {
            throw ApiException.conflict("SEASON_RANKING_CONFIRMED", "排序已确认或归档");
        }
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                update season_ranking set status = 'CONFIRMED', confirmed_by = ?, confirmed_at = current_timestamp,
                    note = coalesce(?, note), updated_at = current_timestamp where id = ?
                """, actor, reason, id);
        auditService.record("season.ranking.confirm", "season_ranking", id,
                Map.of("status", "DRAFT"), Map.of("status", "CONFIRMED"), reason);
        return getRanking(id);
    }

    private List<EntryView> entries(UUID rankingId) {
        return jdbc.query("""
                select e.id, e.team_id, t.name as team_name, e.rank_no, e.points, e.selected, e.note
                  from season_ranking_entry e join team t on t.id = e.team_id
                 where e.ranking_id = ? order by coalesce(e.rank_no, 9999), e.created_at
                """, (rs, i) -> new EntryView(rs.getObject("id", UUID.class), rs.getObject("team_id", UUID.class),
                rs.getString("team_name"), rs.getObject("rank_no", Integer.class),
                rs.getObject("points", Integer.class), rs.getBoolean("selected"), rs.getString("note")), rankingId);
    }

    private UUID termOfRanking(UUID rankingId) {
        List<UUID> rows = jdbc.query("select term_id from season_ranking where id = ?",
                (rs, i) -> rs.getObject("term_id", UUID.class), rankingId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("排序不存在");
        }
        return rows.get(0);
    }

    // ---------------------------------------------------------------- FR-27 名额

    public List<QuotaView> quotas(UUID termId) {
        scopeGuard.requireAnyScope("contest:read");
        return jdbc.query("""
                select id, term_id, station, quota, note from station_quota where term_id = ? order by station
                """, (rs, i) -> new QuotaView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("station"), rs.getInt("quota"), rs.getString("note")), termId);
    }

    @Transactional
    public QuotaView setQuota(QuotaCommand command) {
        scopeGuard.requireGlobal("contest:write");
        requireTerm(command.termId());
        if (command.station() == null || command.station().isBlank()) {
            throw ApiException.badRequest("STATION_QUOTA_INVALID", "赛站名称不能为空");
        }
        int quota = command.quota() == null ? 1 : command.quota();
        if (quota < 0) {
            throw ApiException.badRequest("STATION_QUOTA_INVALID", "名额不能为负");
        }
        UUID actor = currentUser.principal().personId();
        List<UUID> existing = jdbc.query("""
                select id from station_quota where term_id = ? and station = ?
                """, (rs, i) -> rs.getObject("id", UUID.class), command.termId(), command.station().trim());
        if (existing.isEmpty()) {
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    insert into station_quota (id, term_id, station, quota, note, created_by, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                    """, id, command.termId(), command.station().trim(), quota, command.note(), actor);
            auditService.record("season.quota.create", "station_quota", id, null,
                    Map.of("station", command.station().trim(), "quota", String.valueOf(quota)), command.note());
            return quotas(command.termId()).stream().filter(q -> q.id().equals(id)).findFirst()
                    .orElseThrow(() -> ApiException.notFound("赛站名额不存在"));
        }
        UUID id = existing.get(0);
        Integer before = jdbc.queryForObject("select quota from station_quota where id = ?", Integer.class, id);
        jdbc.update("""
                update station_quota set quota = ?, note = coalesce(?, note), updated_at = current_timestamp
                 where id = ?
                """, quota, command.note(), id);
        auditService.record("season.quota.update", "station_quota", id,
                Map.of("quota", String.valueOf(before)), Map.of("quota", String.valueOf(quota)), command.note());
        return quotas(command.termId()).stream().filter(q -> q.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("赛站名额不存在"));
    }

    /** 分配名额：选中的队伍数不得超名额（人工决策仍由负责人完成，系统只校验上限）。 */
    @Transactional
    public Map<String, Object> allocate(UUID termId, String station, List<UUID> teamIds) {
        scopeGuard.requireGlobal("contest:write");
        Integer quota = quotaOf(termId, station);
        if (quota == null) {
            throw ApiException.notFound("赛站名额未设置");
        }
        List<UUID> teams = teamIds == null ? List.of() : teamIds.stream().distinct().toList();
        if (teams.size() > quota) {
            throw ApiException.conflict("STATION_QUOTA_EXCEEDED", "分配队伍数超过赛站名额（" + quota + "）");
        }
        UUID actor = currentUser.principal().personId();
        for (UUID teamId : teams) {
            requireTeam(teamId);
            jdbc.update("""
                    insert into season_preparation (id, term_id, team_id, station, status, created_by,
                        created_at, updated_at)
                    values (?, ?, ?, ?, 'PREPARING', ?, current_timestamp, current_timestamp)
                    """, UUID.randomUUID(), termId, teamId, station, actor);
        }
        auditService.record("season.quota.allocate", "station_quota", null,
                null, Map.of("station", station, "teams", teams.size()), "按名额分配赛站");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("station", station);
        out.put("quota", quota);
        out.put("allocated", teams.size());
        return out;
    }

    private Integer quotaOf(UUID termId, String station) {
        List<Integer> rows = jdbc.query("select quota from station_quota where term_id = ? and station = ?",
                (rs, i) -> rs.getInt("quota"), termId, station);
        return rows.isEmpty() ? null : rows.get(0);
    }

    // ---------------------------------------------------------------- FR-28 备战

    public List<PreparationView> preparations(UUID termId, UUID teamId) {
        scopeGuard.requireAnyScope("contest:read");
        String sql = """
                select p.id, p.term_id, p.team_id, t.name as team_name, p.station, p.status, p.note
                  from season_preparation p join team t on t.id = p.team_id
                 where p.term_id = ? and (? is null or p.team_id = ?)
                 order by p.station, t.name
                """;
        List<PreparationView> rows = jdbc.query(sql, (rs, i) -> new PreparationView(rs.getObject("id", UUID.class),
                rs.getObject("term_id", UUID.class), rs.getObject("team_id", UUID.class), rs.getString("team_name"),
                rs.getString("station"), rs.getString("status"), rs.getString("note"), 0, 0, List.of()),
                termId, teamId, teamId);
        List<PreparationView> result = new ArrayList<>();
        for (PreparationView row : rows) {
            long total = count("select count(*) from team_mock where team_id = ? and term_id = ?",
                    row.teamId(), termId);
            long recent = count("""
                    select count(*) from team_mock where team_id = ? and term_id = ?
                     and held_at >= current_timestamp - interval '7' day
                    """, row.teamId(), termId);
            List<String> warnings = new ArrayList<>();
            if (recent < RECOMMENDED_MOCKS_PER_WEEK) {
                warnings.add("近 7 天模拟赛 " + recent + " 次，少于建议的每周 " + RECOMMENDED_MOCKS_PER_WEEK
                        + " 次（仅提示，不阻断）");
            }
            result.add(new PreparationView(row.id(), row.termId(), row.teamId(), row.teamName(), row.station(),
                    row.status(), row.note(), total, recent, warnings));
        }
        return result;
    }

    @Transactional
    public PreparationView updatePreparation(UUID id, String status, String note) {
        scopeGuard.requireGlobal("contest:write");
        if (status != null && !List.of("PREPARING", "READY", "FINISHED").contains(status)) {
            throw ApiException.badRequest("SEASON_PREPARATION_INVALID", "状态只能是 PREPARING/READY/FINISHED");
        }
        String before = jdbc.queryForObject("select status from season_preparation where id = ?", String.class, id);
        jdbc.update("""
                update season_preparation set status = coalesce(?, status), note = coalesce(?, note),
                    updated_at = current_timestamp where id = ?
                """, status, note, id);
        auditService.record("season.preparation.update", "season_preparation", id,
                Map.of("status", before), Map.of("status", status == null ? before : status), note);
        UUID termId = jdbc.queryForObject("select term_id from season_preparation where id = ?", UUID.class, id);
        return preparations(termId, null).stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("备战记录不存在"));
    }

    @Transactional
    public MockView addMock(MockCommand command) {
        scopeGuard.requireGlobal("contest:write");
        requireTerm(command.termId());
        if (command.teamId() == null || command.name() == null || command.name().isBlank()
                || command.heldAt() == null) {
            throw ApiException.badRequest("TEAM_MOCK_INVALID", "模拟赛队伍、名称与时间必填");
        }
        requireTeam(command.teamId());
        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                insert into team_mock (id, term_id, team_id, name, held_at, completed, formation_note, score_summary,
                    review_note, created_by, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                """, id, command.termId(), command.teamId(), command.name().trim(), timestamp(command.heldAt()),
                Boolean.TRUE.equals(command.completed()), command.formationNote(), command.scoreSummary(),
                command.reviewNote(), actor);
        auditService.record("season.mock.create", "team_mock", id, null,
                Map.of("name", command.name().trim(), "completed", String.valueOf(command.completed())),
                "记录团队模拟赛（关联复盘）");
        return mocks(command.termId(), command.teamId()).stream().filter(m -> m.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("模拟赛记录不存在"));
    }

    public List<MockView> mocks(UUID termId, UUID teamId) {
        scopeGuard.requireAnyScope("contest:read");
        return jdbc.query("""
                select m.id, m.term_id, m.team_id, t.name as team_name, m.name, m.held_at, m.completed,
                       m.formation_note, m.score_summary, m.review_note
                  from team_mock m join team t on t.id = m.team_id
                 where m.term_id = ? and (? is null or m.team_id = ?)
                 order by m.held_at desc
                """, (rs, i) -> new MockView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getObject("team_id", UUID.class), rs.getString("team_name"), rs.getString("name"),
                instant(rs, "held_at"), rs.getBoolean("completed"), rs.getString("formation_note"),
                rs.getString("score_summary"), rs.getString("review_note")), termId, teamId, teamId);
    }

    @Transactional
    public MaterialView addMaterial(MaterialCommand command) {
        scopeGuard.requireGlobal("contest:write");
        requireTerm(command.termId());
        if (command.station() == null || command.station().isBlank()
                || command.title() == null || command.title().isBlank()) {
            throw ApiException.badRequest("STATION_MATERIAL_INVALID", "赛站与标题必填");
        }
        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                insert into station_material (id, term_id, station, title, url, note, created_by, created_at)
                values (?, ?, ?, ?, ?, ?, ?, current_timestamp)
                """, id, command.termId(), command.station().trim(), command.title().trim(), command.url(),
                command.note(), actor);
        auditService.record("season.material.create", "station_material", id, null,
                Map.of("station", command.station().trim(), "title", command.title().trim()), null);
        return materials(command.termId(), command.station()).stream().filter(m -> m.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("赛站资料不存在"));
    }

    public List<MaterialView> materials(UUID termId, String station) {
        scopeGuard.requireAnyScope("contest:read");
        return jdbc.query("""
                select id, term_id, station, title, url, note from station_material
                 where term_id = ? and (? is null or station = ?) order by station, created_at
                """, (rs, i) -> new MaterialView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("station"), rs.getString("title"), rs.getString("url"), rs.getString("note")),
                termId, station, station);
    }

    @Transactional
    public SummaryView upsertSummary(SummaryCommand command) {
        scopeGuard.requireGlobal("contest:write");
        requireTerm(command.termId());
        if (command.station() == null || command.station().isBlank()) {
            throw ApiException.badRequest("SEASON_SUMMARY_INVALID", "赛站必填");
        }
        if (command.content() == null || command.content().isBlank()) {
            throw ApiException.badRequest("SEASON_SUMMARY_INVALID", "总结内容不能为空");
        }
        UUID actor = currentUser.principal().personId();
        List<UUID> existing = jdbc.query("""
                select id from season_summary where term_id = ? and station = ?
                """, (rs, i) -> rs.getObject("id", UUID.class), command.termId(), command.station().trim());
        UUID id;
        if (existing.isEmpty()) {
            id = UUID.randomUUID();
            jdbc.update("""
                    insert into season_summary (id, term_id, station, content, created_by, created_at)
                    values (?, ?, ?, ?, ?, current_timestamp)
                    """, id, command.termId(), command.station().trim(), command.content(), actor);
        } else {
            id = existing.get(0);
            jdbc.update("update season_summary set content = ? where id = ?", command.content(), id);
        }
        auditService.record("season.summary.save", "season_summary", id, null,
                Map.of("station", command.station().trim(), "length", String.valueOf(command.content().length())),
                "赛后总结归档");
        return summary(command.termId(), command.station());
    }

    public SummaryView summary(UUID termId, String station) {
        scopeGuard.requireAnyScope("contest:read");
        List<SummaryView> rows = jdbc.query("""
                select id, term_id, station, content, created_at from season_summary
                 where term_id = ? and station = ?
                """, (rs, i) -> new SummaryView(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("station"), rs.getString("content"), instant(rs, "created_at")),
                termId, station.trim());
        if (rows.isEmpty()) {
            throw ApiException.notFound("赛站总结不存在");
        }
        return rows.get(0);
    }

    // ---------------------------------------------------------------- helpers

    private void requireTerm(UUID termId) {
        if (termId == null) {
            throw ApiException.badRequest("TERM_REQUIRED", "缺少学期参数");
        }
        Long count = jdbc.queryForObject("select count(*) from term where id = ?", Long.class, termId);
        if (count == null || count == 0) {
            throw ApiException.notFound("学期不存在");
        }
    }

    private void requireTeam(UUID teamId) {
        Long count = jdbc.queryForObject("select count(*) from team where id = ?", Long.class, teamId);
        if (count == null || count == 0) {
            throw ApiException.notFound("队伍不存在");
        }
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private static java.sql.Timestamp timestamp(Instant instant) {
        return java.sql.Timestamp.from(instant);
    }

    private static Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        java.time.OffsetDateTime value = rs.getObject(column, java.time.OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    static BigDecimal points(Integer value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }

    static Duration span(LocalDate from, LocalDate to) {
        return Duration.ofDays(java.time.temporal.ChronoUnit.DAYS.between(from, to));
    }
}