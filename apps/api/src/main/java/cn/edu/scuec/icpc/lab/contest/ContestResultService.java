package cn.edu.scuec.icpc.lab.contest;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 校赛/赛事成绩与奖项（WP-P0-21；FR-23；DOM-14/15/34）。
 *
 * <p>成绩先落 {@code DRAFT}，{@code result:verify} 发布后才算正式成绩；正式成绩再修改必须给出原因，
 * 修订只追加 {@code contest_result_revision}（保留前后值），原记录不覆盖（DOM-14）。
 *
 * <p>奖项统计（DOM-34）：团队奖项按「奖项」去重（一项奖只计 1 项），获奖人员另列人次；
 * 排名 {@code rank_no} 由人工登记，不按未确认的排序公式自动折算（Q-08）。
 */
@Service
public class ContestResultService {

    private static final String DRAFT = "DRAFT";
    private static final String PUBLISHED = "PUBLISHED";
    private static final List<String> ELIGIBLE_REGISTRATION_STATUS = List.of("PENDING_EXTERNAL", "CONFIRMED");

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public ContestResultService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                                AuditService auditService, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public List<ResultView> list(UUID contestId) {
        requireContest(contestId);
        return jdbc.query("""
                select r.*, p.name as person_name, t.name as team_name
                from contest_result r
                left join contest_registration reg on reg.id = r.registration_id
                left join person p on p.id = reg.person_id
                left join team t on t.id = reg.team_id
                where r.contest_id = ?
                order by r.rank_no nulls last, r.score desc nulls last, r.subject_key
                """, this::mapResult, contestId);
    }

    @Transactional
    public ResultView entry(UUID contestId, EntryCommand command) {
        scopeGuard.requireGlobal("result:write");
        requireContest(contestId);
        Registration reg = requireRegistration(contestId, command.registrationId());
        if (!ELIGIBLE_REGISTRATION_STATUS.contains(reg.status())) {
            throw ApiException.conflict("RESULT_REGISTRATION_NOT_APPROVED",
                    "只有校内审核通过的报名才能登记成绩");
        }
        if (command.rankNo() != null && command.rankNo() < 1) {
            throw ApiException.badRequest("RESULT_RANK_INVALID", "名次必须大于等于 1");
        }
        if (command.score() != null && command.score().signum() < 0) {
            throw ApiException.badRequest("RESULT_SCORE_INVALID", "分数不能为负");
        }
        assertEvidence(command.evidenceFileId());

        ResultView existing = find(contestId, reg.subjectKey());
        if (existing == null) {
            ResultView created = insert(contestId, reg, command);
            auditService.record("result.create", "contest_result", created.id(), null, snapshot(created),
                    command.reason());
            return created;
        }
        if (existing.status().equals(DRAFT) && command.reason() == null) {
            // 草稿阶段允许直接修订，不必留因；已发布成绩必须留因（DOM-14）。
            return update(contestId, existing, command, null);
        }
        if (command.reason() == null || command.reason().isBlank()) {
            throw ApiException.badRequest("RESULT_REVISION_REASON_REQUIRED",
                    "修改正式成绩必须填写原因（DOM-14）");
        }
        return update(contestId, existing, command, command.reason().trim());
    }

    @Transactional
    public ImportResult importRows(UUID contestId, List<EntryCommand> rows) {
        scopeGuard.requireGlobal("result:write");
        requireContest(contestId);
        if (rows == null || rows.isEmpty()) {
            throw ApiException.badRequest("RESULT_IMPORT_EMPTY", "导入内容为空");
        }
        List<Map<String, Object>> errors = new ArrayList<>();
        List<Registration> registrations = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            EntryCommand row = rows.get(i);
            try {
                Registration reg = requireRegistration(contestId, row.registrationId());
                if (!ELIGIBLE_REGISTRATION_STATUS.contains(reg.status())) {
                    throw ApiException.conflict("RESULT_REGISTRATION_NOT_APPROVED", "报名未通过校内审核");
                }
                if (row.rankNo() != null && row.rankNo() < 1) {
                    throw ApiException.badRequest("RESULT_RANK_INVALID", "名次必须大于等于 1");
                }
                assertEvidence(row.evidenceFileId());
                registrations.add(reg);
            } catch (ApiException ex) {
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("row", i);
                error.put("registrationId", row.registrationId());
                error.put("code", ex.code());
                error.put("message", ex.getMessage());
                errors.add(error);
            }
        }
        if (!errors.isEmpty()) {
            // 先校验后写（NFR-05）：有错误行则整体不落库，返回错误行供修正。
            throw ApiException.badRequest("RESULT_IMPORT_INVALID",
                    "导入存在 " + errors.size() + " 行错误，未写入任何数据：" + errors);
        }

        int inserted = 0;
        int updated = 0;
        int unchanged = 0;
        for (int i = 0; i < rows.size(); i++) {
            EntryCommand row = rows.get(i);
            Registration reg = registrations.get(i);
            ResultView existing = find(contestId, reg.subjectKey());
            if (existing == null) {
                insert(contestId, reg, row);
                inserted++;
                continue;
            }
            if (sameValues(existing, row)) {
                unchanged++;
                continue;
            }
            if (existing.status().equals(PUBLISHED) && (row.reason() == null || row.reason().isBlank())) {
                throw ApiException.badRequest("RESULT_REVISION_REASON_REQUIRED",
                        "导入会修改已发布的正式成绩，必须逐行填写原因（DOM-14）");
            }
            update(contestId, existing, row, row.reason());
            updated++;
        }
        Map<String, Object> summary = Map.of("inserted", inserted, "updated", updated, "unchanged", unchanged);
        auditService.record("result.import", "contest", contestId, null, summary, "批量导入成绩");
        return new ImportResult(rows.size(), inserted, updated, unchanged);
    }

    @Transactional
    public PublishView publish(UUID contestId) {
        scopeGuard.requireGlobal("result:verify");
        requireContest(contestId);
        Integer draft = jdbc.queryForObject(
                "select count(*) from contest_result where contest_id = ? and status = 'DRAFT'",
                Integer.class, contestId);
        if (draft == null || draft == 0) {
            throw ApiException.conflict("RESULT_NOTHING_TO_PUBLISH", "没有待发布的成绩");
        }
        jdbc.update("""
                update contest_result set status = 'PUBLISHED', published_at = current_timestamp,
                    updated_by = ?, updated_at = current_timestamp
                where contest_id = ? and status = 'DRAFT'
                """, currentUser.principal().personId(), contestId);
        auditService.record("result.publish", "contest", contestId, Map.of("draft", draft),
                Map.of("published", draft), "发布正式成绩");
        return new PublishView(draft, list(contestId));
    }

    /** DOM-34：奖项按奖项去重（团队 1 项）、人员另列人次。 */
    public AwardSummary awards(UUID contestId) {
        requireContest(contestId);
        List<ResultView> results = list(contestId);
        Map<String, AwardLine> grouped = new LinkedHashMap<>();
        long personTimes = 0;
        long teamAwards = 0;
        for (ResultView result : results) {
            if (result.award() == null || result.award().isBlank()) {
                continue;
            }
            long people = result.subjectType().equals("TEAM") ? memberCount(result.id()) : 1;
            if (result.subjectType().equals("TEAM")) {
                teamAwards++;
            }
            personTimes += people;
            String key = result.awardLevel() == null ? result.award() : result.award() + "|" + result.awardLevel();
            AwardLine line = grouped.get(key);
            if (line == null) {
                grouped.put(key, new AwardLine(result.award(), result.awardLevel(), 1, people));
            } else {
                grouped.put(key, new AwardLine(line.award(), line.level(), line.count() + 1,
                        line.personTimes() + people));
            }
        }
        long totalAwards = grouped.values().stream().mapToLong(AwardLine::count).sum();
        return new AwardSummary(new ArrayList<>(grouped.values()), totalAwards, teamAwards, personTimes);
    }

    public List<RevisionView> revisions(UUID resultId) {
        ResultView result = findById(resultId);
        return jdbc.query("""
                select id, result_id, revision_no, before_json, after_json, reason, changed_by, changed_at
                from contest_result_revision where result_id = ? order by revision_no
                """, (rs, i) -> new RevisionView(rs.getObject("id", UUID.class),
                rs.getObject("result_id", UUID.class), rs.getInt("revision_no"), rs.getString("before_json"),
                rs.getString("after_json"), rs.getString("reason"), rs.getObject("changed_by", UUID.class),
                rs.getObject("changed_at", java.time.OffsetDateTime.class)), resultId);
    }

    // ------------------------------------------------------------------ 内部

    private ResultView insert(UUID contestId, Registration reg, EntryCommand command) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into contest_result (id, contest_id, registration_id, subject_key, subject_type,
                    rank_no, score, award, award_level, evidence_file_id, revision, status, created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 'DRAFT', ?, ?)
                """, id, contestId, reg.id(), reg.subjectKey(), reg.subjectType(), command.rankNo(),
                command.score(), command.award(), command.awardLevel(), command.evidenceFileId(),
                currentUser.principal().personId(), currentUser.principal().personId());
        return findById(id);
    }

    private ResultView update(UUID contestId, ResultView before, EntryCommand command, String reason) {
        Integer rankNo = command.rankNo() != null ? command.rankNo() : before.rankNo();
        BigDecimal score = command.score() != null ? command.score() : before.score();
        String award = command.award() != null ? command.award() : before.award();
        String awardLevel = command.awardLevel() != null ? command.awardLevel() : before.awardLevel();
        UUID evidence = command.evidenceFileId() != null ? command.evidenceFileId() : before.evidenceFileId();
        int nextRevision = before.revision() + 1;
        jdbc.update("""
                update contest_result set rank_no = ?, score = ?, award = ?, award_level = ?,
                    evidence_file_id = ?, revision = ?, updated_by = ?, updated_at = current_timestamp
                where id = ?
                """, rankNo, score, award, awardLevel, evidence, nextRevision,
                currentUser.principal().personId(), before.id());
        if (reason != null) {
            jdbc.update("""
                    insert into contest_result_revision (id, result_id, revision_no, before_json, after_json,
                        reason, changed_by)
                    values (?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), before.id(), before.revision(), toJson(snapshot(before)),
                    toJson(Map.of("rankNo", String.valueOf(rankNo), "score", String.valueOf(score),
                            "award", String.valueOf(award), "awardLevel", String.valueOf(awardLevel))),
                    reason, currentUser.principal().personId());
        }
        ResultView after = findById(before.id());
        auditService.record("result.revise", "contest_result", before.id(), snapshot(before), snapshot(after), reason);
        return after;
    }

    private boolean sameValues(ResultView before, EntryCommand command) {
        if (command.rankNo() != null && !command.rankNo().equals(before.rankNo())) {
            return false;
        }
        if (command.score() != null && (before.score() == null || command.score().compareTo(before.score()) != 0)) {
            return false;
        }
        if (command.award() != null && !command.award().equals(before.award())) {
            return false;
        }
        if (command.awardLevel() != null && !command.awardLevel().equals(before.awardLevel())) {
            return false;
        }
        return command.evidenceFileId() == null || command.evidenceFileId().equals(before.evidenceFileId());
    }

    /** 成绩证据必须是已上传附件（FR-26「成绩和证据」；不存在则拒绝，避免 FK 500）。 */
    private void assertEvidence(UUID evidenceFileId) {
        if (evidenceFileId == null) {
            return;
        }
        Integer count = jdbc.queryForObject("select count(*) from file_object where id = ?", Integer.class,
                evidenceFileId);
        if (count == null || count == 0) {
            throw ApiException.badRequest("EVIDENCE_FILE_NOT_FOUND", "成绩证据文件不存在，请先上传附件");
        }
    }

    private Registration requireRegistration(UUID contestId, UUID registrationId) {
        if (registrationId == null) {
            throw ApiException.badRequest("RESULT_REGISTRATION_REQUIRED", "登记成绩必须指定报名记录");
        }
        List<Registration> rows = jdbc.query("""
                select id, contest_id, subject_key, subject_type, status from contest_registration
                where id = ? and contest_id = ?
                """, (rs, i) -> new Registration(rs.getObject("id", UUID.class),
                rs.getObject("contest_id", UUID.class), rs.getString("subject_key"),
                rs.getString("subject_type"), rs.getString("status")), registrationId, contestId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("报名记录不存在");
        }
        return rows.get(0);
    }

    private ResultView find(UUID contestId, String subjectKey) {
        List<ResultView> rows = jdbc.query("""
                select r.*, p.name as person_name, t.name as team_name
                from contest_result r
                left join contest_registration reg on reg.id = r.registration_id
                left join person p on p.id = reg.person_id
                left join team t on t.id = reg.team_id
                where r.contest_id = ? and r.subject_key = ?
                """, this::mapResult, contestId, subjectKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private ResultView findById(UUID id) {
        List<ResultView> rows = jdbc.query("""
                select r.*, p.name as person_name, t.name as team_name
                from contest_result r
                left join contest_registration reg on reg.id = r.registration_id
                left join person p on p.id = reg.person_id
                left join team t on t.id = reg.team_id
                where r.id = ?
                """, this::mapResult, id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("成绩记录不存在");
        }
        return rows.get(0);
    }

    private void requireContest(UUID contestId) {
        Integer count = jdbc.queryForObject("select count(*) from contest where id = ?", Integer.class, contestId);
        if (count == null || count == 0) {
            throw ApiException.notFound("赛事不存在");
        }
    }

    private long memberCount(UUID resultId) {
        Long count = jdbc.queryForObject("""
                select count(*) from contest_registration_member m
                join contest_result r on r.registration_id = m.registration_id and m.version_no =
                    (select version_no from contest_registration where id = r.registration_id)
                where r.id = ?
                """, Long.class, resultId);
        return count == null ? 0 : count;
    }

    private Map<String, Object> snapshot(ResultView view) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("subjectKey", view.subjectKey());
        map.put("rankNo", view.rankNo());
        map.put("score", view.score());
        map.put("award", view.award());
        map.put("awardLevel", view.awardLevel());
        map.put("revision", view.revision());
        map.put("status", view.status());
        return map;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("成绩快照序列化失败", ex);
        }
    }

    private ResultView mapResult(ResultSet rs, int i) throws SQLException {
        return new ResultView(rs.getObject("id", UUID.class), rs.getObject("contest_id", UUID.class),
                rs.getObject("registration_id", UUID.class), rs.getString("subject_key"),
                rs.getString("subject_type"), (Integer) rs.getObject("rank_no"),
                rs.getBigDecimal("score"), rs.getString("award"), rs.getString("award_level"),
                rs.getObject("evidence_file_id", UUID.class), rs.getInt("revision"), rs.getString("status"),
                rs.getObject("published_at", java.time.OffsetDateTime.class),
                rs.getString("person_name"), rs.getString("team_name"));
    }

    private record Registration(UUID id, UUID contestId, String subjectKey, String subjectType, String status) {
    }

    public record EntryCommand(UUID registrationId, Integer rankNo, BigDecimal score, String award,
                               String awardLevel, UUID evidenceFileId, String reason) {
    }

    public record ResultView(UUID id, UUID contestId, UUID registrationId, String subjectKey, String subjectType,
                             Integer rankNo, BigDecimal score, String award, String awardLevel,
                             UUID evidenceFileId, int revision, String status,
                             java.time.OffsetDateTime publishedAt, String personName, String teamName) {
    }

    public record ImportResult(int rows, int inserted, int updated, int unchanged) {
    }

    public record PublishView(int published, List<ResultView> results) {
    }

    public record AwardLine(String award, String level, long count, long personTimes) {
    }

    public record AwardSummary(List<AwardLine> lines, long totalAwards, long teamAwards, long personTimes) {
    }

    public record RevisionView(UUID id, UUID resultId, int revisionNo, String beforeJson, String afterJson,
                               String reason, UUID changedBy, java.time.OffsetDateTime changedAt) {
    }
}