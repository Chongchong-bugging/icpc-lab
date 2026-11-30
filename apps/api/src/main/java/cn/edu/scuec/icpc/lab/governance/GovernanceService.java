package cn.edu.scuec.icpc.lab.governance;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** FR-34 会议纪要、换届候选、公示与投票结果备案。 */
@Service
public class GovernanceService {

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;

    public GovernanceService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                             AuditService auditService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
    }

    // ---- 会议 ----

    public List<MeetingView> meetings(UUID termId) {
        scopeGuard.requireAnyScope("report:read");
        List<Object> args = new ArrayList<>();
        String sql = """
                select m.*, t.code as term_code, p.name as creator_name
                  from meeting m join term t on t.id = m.term_id
                  join person p on p.id = m.created_by
                 where 1 = 1
                """;
        if (termId != null) {
            sql += " and m.term_id = ?";
            args.add(termId);
        }
        sql += " order by m.held_at desc limit 100";
        return jdbc.query(sql, (rs, row) -> new MeetingView(
                rs.getObject("id", UUID.class), rs.getString("term_code"), rs.getString("title"),
                instant(rs, "held_at"), rs.getString("location"), rs.getString("minutes"),
                rs.getString("creator_name")), args.toArray());
    }

    @Transactional
    public MeetingView createMeeting(MeetingCommand command) {
        scopeGuard.requireAnyScope("member:write");
        if (command.termId() == null || command.title() == null || command.title().isBlank()) {
            throw ApiException.badRequest("MEETING_INVALID", "学期与会议名称必填");
        }
        if (command.minutes() == null || command.minutes().isBlank()) {
            throw ApiException.badRequest("MEETING_INVALID", "必须填写会议纪要");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into meeting (id, term_id, title, held_at, location, minutes, created_by)
                values (?, ?, ?, ?, ?, ?, ?)
                """, id, command.termId(), command.title(),
                command.heldAt() == null ? OffsetDateTime.now(ZoneOffset.UTC) : command.heldAt(),
                command.location(), command.minutes(), actorId());
        auditService.record("governance.meeting.create", "meeting", id, null,
                Map.of("title", command.title()), null);
        return meetings(command.termId()).stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    // ---- 换届选举 ----

    public List<ElectionView> elections(UUID termId) {
        scopeGuard.requireAnyScope("report:read");
        return loadElections(termId);
    }

    private List<ElectionView> loadElections(UUID termId) {
        List<Object> args = new ArrayList<>();
        String sql = """
                select e.*, t.code as term_code,
                       (select count(*) from election_candidate c where c.election_id = e.id) as candidates,
                       (select count(*) from election_ballot b where b.election_id = e.id) as ballots
                  from election e join term t on t.id = e.term_id
                 where 1 = 1
                """;
        if (termId != null) {
            sql += " and e.term_id = ?";
            args.add(termId);
        }
        sql += " order by e.created_at desc limit 50";
        return jdbc.query(sql, (rs, row) -> new ElectionView(
                rs.getObject("id", UUID.class), rs.getString("term_code"), rs.getString("title"),
                rs.getString("status"), instant(rs, "opens_at"), instant(rs, "closes_at"),
                rs.getString("note"), rs.getLong("candidates"), rs.getLong("ballots")), args.toArray());
    }

    @Transactional
    public ElectionView createElection(ElectionCommand command) {
        scopeGuard.requireAnyScope("member:write");
        if (command.termId() == null || command.title() == null || command.title().isBlank()) {
            throw ApiException.badRequest("ELECTION_INVALID", "学期与换届名称必填");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into election (id, term_id, title, note, created_by)
                values (?, ?, ?, ?, ?)
                """, id, command.termId(), command.title(), command.note(), actorId());
        auditService.record("governance.election.create", "election", id, null,
                Map.of("title", command.title()), null);
        return elections(command.termId()).stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public ElectionView publish(UUID electionId) {
        scopeGuard.requireAnyScope("member:write");
        ElectionView election = requireElection(electionId);
        if (!"DRAFT".equals(election.status())) {
            throw ApiException.conflict("ELECTION_STATE_INVALID", "只有草稿可以公示");
        }
        jdbc.update("""
                update election set status = 'PUBLISHED', opens_at = coalesce(opens_at, current_timestamp)
                 where id = ?
                """, electionId);
        auditService.record("governance.election.publish", "election", electionId,
                Map.of("status", "DRAFT"), Map.of("status", "PUBLISHED"), null);
        return requireElection(electionId);
    }

    @Transactional
    public List<CandidateView> addCandidate(UUID electionId, CandidateCommand command) {
        scopeGuard.requireAnyScope("member:write");
        ElectionView election = requireElection(electionId);
        if (!"DRAFT".equals(election.status())) {
            throw ApiException.conflict("ELECTION_STATE_INVALID", "候选人只能在公示前登记");
        }
        if (command.personId() == null) {
            throw ApiException.badRequest("ELECTION_CANDIDATE_INVALID", "候选人必填");
        }
        try {
            jdbc.update("insert into election_candidate (id, election_id, person_id, statement)"
                    + " values (?, ?, ?, ?)", UUID.randomUUID(), electionId, command.personId(),
                    command.statement());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("ELECTION_CANDIDATE_EXISTS", "候选人已登记");
        }
        auditService.record("governance.election.candidate", "election", electionId, null,
                Map.of("personId", command.personId().toString()), null);
        return candidates(electionId);
    }

    public List<CandidateView> candidates(UUID electionId) {
        return loadCandidates(electionId);
    }

    private List<CandidateView> loadCandidates(UUID electionId) {
        requireElection(electionId);
        return jdbc.query("""
                select c.id, c.person_id, p.name, c.statement,
                       (select count(*) from election_ballot b where b.candidate_id = c.id) as votes
                  from election_candidate c join person p on p.id = c.person_id
                 where c.election_id = ? order by p.name
                """, (rs, row) -> new CandidateView(rs.getObject("id", UUID.class),
                rs.getObject("person_id", UUID.class), rs.getString("name"),
                rs.getString("statement"), rs.getLong("votes")), electionId);
    }

    @Transactional
    public CandidateView vote(UUID electionId, VoteCommand command) {
        scopeGuard.requireAnyScope("member:read");
        ElectionView election = requireElection(electionId);
        if (!"PUBLISHED".equals(election.status())) {
            throw ApiException.conflict("ELECTION_VOTE_CLOSED", "当前不在投票期");
        }
        if (command.candidateId() == null) {
            throw ApiException.badRequest("ELECTION_VOTE_INVALID", "必须选择候选人");
        }
        if (count("select count(*) from election_candidate where id = ? and election_id = ?",
                command.candidateId(), electionId) == 0) {
            throw ApiException.badRequest("ELECTION_VOTE_INVALID", "候选人不在本场换届中");
        }
        try {
            jdbc.update("insert into election_ballot (id, election_id, candidate_id, voter_person_id)"
                    + " values (?, ?, ?, ?)", UUID.randomUUID(), electionId, command.candidateId(),
                    actorId());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("ELECTION_BALLOT_EXISTS", "每人只能投一票");
        }
        return loadCandidates(electionId).stream()
                .filter(c -> c.id().equals(command.candidateId())).findFirst().orElseThrow();
    }

    @Transactional
    public ElectionView close(UUID electionId) {
        scopeGuard.requireAnyScope("member:write");
        ElectionView election = requireElection(electionId);
        if (!"PUBLISHED".equals(election.status())) {
            throw ApiException.conflict("ELECTION_STATE_INVALID", "只有投票中的换届可以结束");
        }
        List<CandidateView> candidates = candidates(electionId);
        List<CandidateView> ranked = new ArrayList<>(candidates);
        ranked.sort((a, b) -> Long.compare(b.votes(), a.votes()));
        int rank = 1;
        for (CandidateView candidate : ranked) {
            int updated = jdbc.update("update election_result set votes = ?, ranked = ?"
                    + " where election_id = ? and candidate_id = ?",
                    candidate.votes(), rank, electionId, candidate.id());
            if (updated == 0) {
                jdbc.update("insert into election_result (id, election_id, candidate_id, votes, ranked)"
                        + " values (?, ?, ?, ?, ?)",
                        UUID.randomUUID(), electionId, candidate.id(), candidate.votes(), rank);
            }
            rank++;
        }
        jdbc.update("update election set status = 'CLOSED', closes_at = current_timestamp where id = ?",
                electionId);
        auditService.record("governance.election.close", "election", electionId,
                Map.of("status", "PUBLISHED"), Map.of("status", "CLOSED", "ranked", ranked.size()), null);
        return requireElection(electionId);
    }

    public List<ResultView> results(UUID electionId) {
        requireElection(electionId);
        return jdbc.query("""
                select r.*, p.name from election_result r
                  join election_candidate c on c.id = r.candidate_id
                  join person p on p.id = c.person_id
                 where r.election_id = ? order by r.ranked
                """, (rs, row) -> new ResultView(rs.getObject("candidate_id", UUID.class),
                rs.getString("name"), rs.getInt("votes"), rs.getInt("ranked")), electionId);
    }

    // ---- helpers ----

    private ElectionView requireElection(UUID id) {
        return loadElections(null).stream().filter(e -> e.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("换届不存在"));
    }

    private UUID actorId() {
        return currentUser.principal().personId();
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private static Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    public record MeetingCommand(UUID termId, String title, OffsetDateTime heldAt, String location,
                                 String minutes) {
    }

    public record ElectionCommand(UUID termId, String title, String note) {
    }

    public record CandidateCommand(UUID personId, String statement) {
    }

    public record VoteCommand(UUID candidateId) {
    }

    public record MeetingView(UUID id, String termCode, String title, Instant heldAt, String location,
                              String minutes, String creatorName) {
    }

    public record ElectionView(UUID id, String termCode, String title, String status, Instant opensAt,
                               Instant closesAt, String note, long candidates, long ballots) {
    }

    public record CandidateView(UUID id, UUID personId, String name, String statement, long votes) {
    }

    public record ResultView(UUID candidateId, String name, int votes, int ranked) {
    }
}