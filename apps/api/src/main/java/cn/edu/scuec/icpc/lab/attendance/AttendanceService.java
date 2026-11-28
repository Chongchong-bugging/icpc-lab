package cn.edu.scuec.icpc.lab.attendance;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.common.PageResponse;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.org.SemesterRepository;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import cn.edu.scuec.icpc.lab.trainingplan.TrainingPlanRepository;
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
 * 考勤（WP-P0-16 / FR-12 / BR-03 / DOM-14 / DOM-35）。
 * 签到幂等（同人同场次唯一）；修订先写 attendance_amendment（原因必填）再改记录；
 * 低出勤阈值均为 MANUAL 未确认 → 只生成通知/人工待办，绝不改会员状态（DOM-12 / DENY-04）。
 */
@Service
public class AttendanceService {

    private static final Set<String> STATES = Set.of(AttendanceRecord.PRESENT, AttendanceRecord.LATE,
            AttendanceRecord.LEAVE, AttendanceRecord.ABSENT);
    private static final Set<String> SOURCES = Set.of(AttendanceRecord.SOURCE_SELF, AttendanceRecord.SOURCE_MANUAL,
            AttendanceRecord.SOURCE_IMPORT);
    private static final List<String> UNCONFIRMED_KEYS = List.of("absence.consecutive_limit",
            "absence.three_times_window_days", "attendance.min_rate");

    private final AttendanceSessionRepository sessions;
    private final AttendanceRecordRepository records;
    private final AttendanceAmendmentRepository amendments;
    private final SemesterRepository semesters;
    private final TrainingPlanRepository plans;
    private final NotificationService notificationService;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;
    private final JdbcTemplate jdbc;

    public AttendanceService(AttendanceSessionRepository sessions, AttendanceRecordRepository records,
                             AttendanceAmendmentRepository amendments, SemesterRepository semesters,
                             TrainingPlanRepository plans, NotificationService notificationService,
                             ScopeGuard scopeGuard, CurrentUser currentUser, AuditService auditService,
                             JdbcTemplate jdbc) {
        this.sessions = sessions;
        this.records = records;
        this.amendments = amendments;
        this.semesters = semesters;
        this.plans = plans;
        this.notificationService = notificationService;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ 场次

    @Transactional(readOnly = true)
    public PageResponse<SessionView> listSessions(UUID semesterId, String status, int page, int size) {
        scopeGuard.requireAnyScope("attendance:read");
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        StringBuilder where = new StringBuilder(" where 1 = 1");
        List<Object> args = new ArrayList<>();
        if (semesterId != null) {
            where.append(" and semester_id = ?");
            args.add(semesterId);
        }
        if (status != null && !status.isBlank()) {
            String normalized = status.trim().toUpperCase();
            if (!Set.of(AttendanceSession.SCHEDULED, AttendanceSession.CLOSED).contains(normalized)) {
                throw ApiException.badRequest("ATTENDANCE_STATUS_INVALID", "场次状态只能是 SCHEDULED/CLOSED");
            }
            where.append(" and status = ?");
            args.add(normalized);
        }
        Long total = jdbc.queryForObject("select count(*) from attendance_session" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add((long) safePage * safeSize);
        List<SessionView> items = jdbc.query("select id, plan_id, semester_id, title, start_at, end_at,"
                        + " planned_minutes, location, status, created_at from attendance_session" + where
                        + " order by start_at desc, id limit ? offset ?",
                (rs, rowNum) -> new SessionView(rs.getObject("id", UUID.class), rs.getObject("plan_id", UUID.class),
                        rs.getObject("semester_id", UUID.class), rs.getString("title"),
                        rs.getTimestamp("start_at").toInstant(), rs.getTimestamp("end_at").toInstant(),
                        rs.getInt("planned_minutes"), rs.getString("location"), rs.getString("status"),
                        rs.getTimestamp("created_at").toInstant()),
                pageArgs.toArray());
        return new PageResponse<>(items, safePage, safeSize, total == null ? 0 : total);
    }

    @Transactional
    public SessionView createSession(CreateSessionCommand command) {
        scopeGuard.requireGlobal("attendance:write");
        if (command.title() == null || command.title().isBlank()) {
            throw ApiException.badRequest("ATTENDANCE_TITLE_REQUIRED", "场次标题不能为空");
        }
        if (command.startAt() == null || command.endAt() == null || !command.endAt().isAfter(command.startAt())) {
            throw ApiException.badRequest("ATTENDANCE_TIME_INVALID", "结束时间必须晚于开始时间");
        }
        if (command.plannedMinutes() == null || command.plannedMinutes() <= 0) {
            throw ApiException.badRequest("ATTENDANCE_MINUTES_INVALID", "计划时长必须为正整数");
        }
        if (command.semesterId() != null && !semesters.existsById(command.semesterId())) {
            throw ApiException.badRequest("SEMESTER_NOT_FOUND", "教学学期不存在");
        }
        if (command.planId() != null && !plans.existsById(command.planId())) {
            throw ApiException.badRequest("PLAN_NOT_FOUND", "训练计划不存在");
        }
        UUID actor = currentUser.principal().personId();
        AttendanceSession session = new AttendanceSession();
        session.setPlanId(command.planId());
        session.setSemesterId(command.semesterId());
        session.setTitle(command.title().trim());
        session.setStartAt(command.startAt());
        session.setEndAt(command.endAt());
        session.setPlannedMinutes(command.plannedMinutes());
        session.setLocation(command.location());
        session.setCreatedBy(actor);
        session.setUpdatedBy(actor);
        sessions.saveAndFlush(session);
        auditService.record("attendance.session_create", "attendance_session", session.getId(), null,
                Map.of("title", session.getTitle(), "plannedMinutes", session.getPlannedMinutes()), command.reason());
        return sessionView(session);
    }

    @Transactional
    public SessionView closeSession(UUID sessionId, String reason) {
        scopeGuard.requireGlobal("attendance:write");
        AttendanceSession session = requireSession(sessionId);
        if (AttendanceSession.CLOSED.equals(session.getStatus())) {
            throw ApiException.conflict("ATTENDANCE_SESSION_CLOSED", "场次已结束");
        }
        session.setStatus(AttendanceSession.CLOSED);
        session.setUpdatedBy(currentUser.principal().personId());
        sessions.saveAndFlush(session);
        // BR-03：阈值未确认（MANUAL）→ 只生成人工审议待办通知，绝不自动处罚/改会员状态。
        List<ReviewCandidate> candidates = reviewCandidates(session);
        if (!candidates.isEmpty()) {
            notificationService.notifyPermissionHolders("attendance:write", "ATTENDANCE_REVIEW",
                    "低出勤人工审议待办：" + session.getTitle(),
                    "存在缺勤记录的人员 " + candidates.size() + " 名；阈值未确认，仅提示，请人工审议（不得自动除名）。",
                    "ATTENDANCE_SESSION", sessionId);
        }
        auditService.record("attendance.close", "attendance_session", sessionId,
                Map.of("status", AttendanceSession.SCHEDULED),
                Map.of("status", AttendanceSession.CLOSED, "reviewCandidates", candidates.size()), reason);
        return sessionView(session);
    }

    // ------------------------------------------------------------------ 记录

    @Transactional(readOnly = true)
    public List<RecordView> records(UUID sessionId) {
        scopeGuard.requireAnyScope("attendance:read");
        requireSession(sessionId);
        StringBuilder where = new StringBuilder(" where session_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(sessionId);
        if (!scopeGuard.hasGlobal("attendance:read")) {
            // TECH-11：非 GLOBAL 只看本人考勤，SQL 层过滤。
            where.append(" and person_id = ?");
            args.add(currentUser.principal().personId());
        }
        return jdbc.query("select id, session_id, person_id, state, checked_in_at, checked_minutes,"
                        + " self_reported_minutes, source, note from attendance_record" + where
                        + " order by created_at, id",
                (rs, rowNum) -> new RecordView(rs.getObject("id", UUID.class), rs.getObject("session_id", UUID.class),
                        rs.getObject("person_id", UUID.class), rs.getString("state"),
                        rs.getTimestamp("checked_in_at") == null ? null : rs.getTimestamp("checked_in_at").toInstant(),
                        (Integer) rs.getObject("checked_minutes"), (Integer) rs.getObject("self_reported_minutes"),
                        rs.getString("source"), rs.getString("note")),
                args.toArray());
    }

    /**
     * 双模式录入：本人签到（source=SELF，PRESENT/LATE，幂等返回原记录）；
     * 工作人员补录/代签（GLOBAL attendance:write，任意状态，重复 409）。
     */
    @Transactional
    public RecordView record(UUID sessionId, RecordCommand command) {
        scopeGuard.requireAnyScope("attendance:read");
        AttendanceSession session = requireSession(sessionId);
        if (AttendanceSession.CLOSED.equals(session.getStatus())) {
            throw ApiException.conflict("ATTENDANCE_SESSION_CLOSED", "场次已结束，不可再录入（修订走 amend）");
        }
        UUID actor = currentUser.principal().personId();
        UUID target = command.personId() == null ? actor : command.personId();
        boolean self = target.equals(actor);
        if (!self) {
            scopeGuard.requireGlobal("attendance:write");
        }
        String state = command.state() == null ? AttendanceRecord.PRESENT : command.state().trim().toUpperCase();
        if (!STATES.contains(state)) {
            throw ApiException.badRequest("ATTENDANCE_STATE_INVALID", "考勤状态只能是 PRESENT/LATE/LEAVE/ABSENT");
        }
        if (self && !AttendanceRecord.PRESENT.equals(state) && !AttendanceRecord.LATE.equals(state)) {
            throw ApiException.badRequest("ATTENDANCE_STATE_INVALID", "本人签到只能是 PRESENT/LATE，请假/缺勤由工作人员登记");
        }
        String source = self ? AttendanceRecord.SOURCE_SELF
                : (command.source() == null ? AttendanceRecord.SOURCE_MANUAL : command.source().trim().toUpperCase());
        if (!SOURCES.contains(source)) {
            throw ApiException.badRequest("ATTENDANCE_SOURCE_INVALID", "来源只能是 SELF/MANUAL/IMPORT");
        }
        if (command.checkedMinutes() != null && command.checkedMinutes() < 0
                || command.selfReportedMinutes() != null && command.selfReportedMinutes() < 0) {
            throw ApiException.badRequest("ATTENDANCE_MINUTES_INVALID", "时长不能为负");
        }
        AttendanceRecord existing = records.findBySessionIdAndPersonId(sessionId, target).orElse(null);
        if (existing != null) {
            if (self) {
                return recordView(existing);
            }
            throw ApiException.conflict("ATTENDANCE_RECORD_EXISTS", "该人员本场次已有考勤记录");
        }
        if (!jdbc.queryForList("select id from person where id = ?", UUID.class, target).isEmpty()) {
            AttendanceRecord record = new AttendanceRecord();
            record.setSessionId(sessionId);
            record.setPersonId(target);
            record.setState(state);
            record.setCheckedInAt(command.checkedInAt() == null ? Instant.now() : command.checkedInAt());
            record.setCheckedMinutes(command.checkedMinutes());
            record.setSelfReportedMinutes(command.selfReportedMinutes());
            record.setSource(source);
            record.setNote(command.note());
            record.setCreatedBy(actor);
            records.saveAndFlush(record);
            auditService.record(self ? "attendance.checkin" : "attendance.record", "attendance_record", record.getId(),
                    null, Map.of("sessionId", sessionId.toString(), "personId", target.toString(), "state", state),
                    command.reason());
            return recordView(record);
        }
        throw ApiException.badRequest("PERSON_NOT_FOUND", "人员不存在");
    }

    /** DOM-14：先写修订记录（原因 + 前后值），再更新考勤记录；修订只追加。 */
    @Transactional
    public RecordView amend(UUID recordId, AmendCommand command) {
        scopeGuard.requireGlobal("attendance:amend");
        if (command.reason() == null || command.reason().isBlank()) {
            throw ApiException.badRequest("ATTENDANCE_AMEND_REASON_REQUIRED", "考勤修订必须填写原因");
        }
        AttendanceRecord record = records.findById(recordId)
                .orElseThrow(() -> ApiException.notFound("考勤记录不存在"));
        String newState = command.state() == null ? record.getState() : command.state().trim().toUpperCase();
        if (!STATES.contains(newState)) {
            throw ApiException.badRequest("ATTENDANCE_STATE_INVALID", "考勤状态只能是 PRESENT/LATE/LEAVE/ABSENT");
        }
        Integer newChecked = command.checkedMinutes() == null ? record.getCheckedMinutes() : command.checkedMinutes();
        Integer newSelfReported = command.selfReportedMinutes() == null
                ? record.getSelfReportedMinutes() : command.selfReportedMinutes();
        if (newChecked != null && newChecked < 0 || newSelfReported != null && newSelfReported < 0) {
            throw ApiException.badRequest("ATTENDANCE_MINUTES_INVALID", "时长不能为负");
        }
        boolean changed = !newState.equals(record.getState())
                || !java.util.Objects.equals(newChecked, record.getCheckedMinutes())
                || !java.util.Objects.equals(newSelfReported, record.getSelfReportedMinutes())
                || (command.note() != null && !command.note().equals(record.getNote()));
        if (!changed) {
            throw ApiException.badRequest("ATTENDANCE_AMEND_EMPTY", "修订必须至少变更一项内容");
        }
        Map<String, Object> before = Map.of("state", record.getState(),
                "checkedMinutes", record.getCheckedMinutes() == null ? -1 : record.getCheckedMinutes());
        // 先写修订（只追加），再改记录 —— 顺序不可颠倒（DOM-14 / DOM-27）。
        AttendanceAmendment amendment = new AttendanceAmendment();
        amendment.setRecordId(recordId);
        amendment.setBeforeState(record.getState());
        amendment.setAfterState(newState);
        amendment.setBeforeCheckedMinutes(record.getCheckedMinutes());
        amendment.setAfterCheckedMinutes(newChecked);
        amendment.setReason(command.reason().trim());
        amendment.setAmendedBy(currentUser.principal().personId());
        amendments.saveAndFlush(amendment);

        record.setState(newState);
        record.setCheckedMinutes(newChecked);
        record.setSelfReportedMinutes(newSelfReported);
        if (command.note() != null) {
            record.setNote(command.note());
        }
        records.saveAndFlush(record);
        auditService.record("attendance.amend", "attendance_record", recordId, before,
                Map.of("state", newState, "checkedMinutes", newChecked == null ? -1 : newChecked), command.reason());
        return recordView(record);
    }

    @Transactional(readOnly = true)
    public List<AmendmentView> amendments(UUID recordId) {
        scopeGuard.requireAnyScope("attendance:read");
        AttendanceRecord record = records.findById(recordId)
                .orElseThrow(() -> ApiException.notFound("考勤记录不存在"));
        if (!scopeGuard.hasGlobal("attendance:read")
                && !record.getPersonId().equals(currentUser.principal().personId())) {
            throw ApiException.forbidden("FORBIDDEN", "超出数据范围");
        }
        return amendments.findByRecordIdOrderByAmendedAtAscCreatedAtAsc(recordId).stream()
                .map(a -> new AmendmentView(a.getId(), a.getBeforeState(), a.getAfterState(),
                        a.getBeforeCheckedMinutes(), a.getAfterCheckedMinutes(), a.getReason(), a.getAmendedBy(),
                        a.getAmendedAt()))
                .toList();
    }

    // ------------------------------------------------------------------ 统计（只提示，不处罚）

    /** 汇总需 GLOBAL attendance:read（聚合他人数据）；三时长分列（DOM-35）；manualPending 标注阈值未确认。 */
    @Transactional(readOnly = true)
    public SessionSummary summary(UUID sessionId) {
        scopeGuard.requireGlobal("attendance:read");
        AttendanceSession session = requireSession(sessionId);
        Map<String, Long> counts = new java.util.HashMap<>();
        jdbc.query("select state, count(*) as cnt from attendance_record where session_id = ? group by state",
                rs -> {
                    counts.put(rs.getString("state"), rs.getLong("cnt"));
                }, sessionId);
        long present = counts.getOrDefault(AttendanceRecord.PRESENT, 0L);
        long late = counts.getOrDefault(AttendanceRecord.LATE, 0L);
        long leave = counts.getOrDefault(AttendanceRecord.LEAVE, 0L);
        long absent = counts.getOrDefault(AttendanceRecord.ABSENT, 0L);
        long total = present + late + leave + absent;
        Double rate = total == 0 ? null : Math.round((present + late) * 10000.0 / total) / 10000.0;
        Map<String, Object> minutes = jdbc.queryForMap(
                "select coalesce(sum(checked_minutes), 0) as checked, coalesce(sum(self_reported_minutes), 0)"
                        + " as self_reported from attendance_record where session_id = ?", sessionId);
        List<ReviewCandidate> candidates = reviewCandidates(session);
        return new SessionSummary(sessionId, session.getTitle(), session.getStatus(), session.getPlannedMinutes(),
                total, present, late, leave, absent, rate,
                ((Number) minutes.get("checked")).longValue(), ((Number) minutes.get("self_reported")).longValue(),
                manualPending(), candidates);
    }

    /** 阈值未确认（MANUAL/空值）→ true：任何低出勤判定都只能人工审议（BR-03 / DOM-12）。 */
    private boolean manualPending() {
        for (String key : UNCONFIRMED_KEYS) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "select rule_value, mode from rule_config where rule_key = ?", key);
            if (rows.isEmpty() || !"BLOCK".equals(rows.get(0).get("mode")) || rows.get(0).get("rule_value") == null) {
                return true;
            }
        }
        return false;
    }

    /** 缺勤证据名单（学期范围；无学期则本场次）：只作为人工审议材料，不触发任何自动处理。 */
    private List<ReviewCandidate> reviewCandidates(AttendanceSession session) {
        String scope = session.getSemesterId() != null ? "s.semester_id = ?" : "s.id = ?";
        Object scopeArg = session.getSemesterId() != null ? session.getSemesterId() : session.getId();
        return jdbc.query("select ar.person_id, p.name as person_name,"
                + " sum(case when ar.state = 'ABSENT' then 1 else 0 end) as absent_count,"
                + " count(*) as total_count,"
                + " sum(case when ar.state in ('PRESENT', 'LATE') then 1 else 0 end) as attended_count"
                + " from attendance_record ar"
                + " join attendance_session s on s.id = ar.session_id"
                + " join person p on p.id = ar.person_id"
                + " where " + scope
                + " group by ar.person_id, p.name"
                + " having sum(case when ar.state = 'ABSENT' then 1 else 0 end) > 0"
                + " order by absent_count desc, ar.person_id",
                (rs, rowNum) -> {
                    long totalCount = rs.getLong("total_count");
                    long attended = rs.getLong("attended_count");
                    Double personRate = totalCount == 0 ? null : Math.round(attended * 10000.0 / totalCount) / 10000.0;
                    return new ReviewCandidate(rs.getObject("person_id", UUID.class), rs.getString("person_name"),
                            rs.getLong("absent_count"), personRate);
                }, scopeArg);
    }

    // ------------------------------------------------------------------ 内部

    private AttendanceSession requireSession(UUID id) {
        return sessions.findById(id).orElseThrow(() -> ApiException.notFound("训练场次不存在"));
    }

    private SessionView sessionView(AttendanceSession session) {
        return new SessionView(session.getId(), session.getPlanId(), session.getSemesterId(), session.getTitle(),
                session.getStartAt(), session.getEndAt(), session.getPlannedMinutes(), session.getLocation(),
                session.getStatus(), session.getCreatedAt());
    }

    private RecordView recordView(AttendanceRecord record) {
        return new RecordView(record.getId(), record.getSessionId(), record.getPersonId(), record.getState(),
                record.getCheckedInAt(), record.getCheckedMinutes(), record.getSelfReportedMinutes(),
                record.getSource(), record.getNote());
    }

    // ------------------------------------------------------------------ 请求与视图

    public record CreateSessionCommand(UUID planId, UUID semesterId, String title, Instant startAt, Instant endAt,
                                       Integer plannedMinutes, String location, String reason) {
    }

    public record RecordCommand(UUID personId, String state, Instant checkedInAt, Integer checkedMinutes,
                                Integer selfReportedMinutes, String source, String note, String reason) {
    }

    public record AmendCommand(String state, Integer checkedMinutes, Integer selfReportedMinutes, String note,
                               String reason) {
    }

    public record SessionView(UUID id, UUID planId, UUID semesterId, String title, Instant startAt, Instant endAt,
                              int plannedMinutes, String location, String status, Instant createdAt) {
    }

    public record RecordView(UUID id, UUID sessionId, UUID personId, String state, Instant checkedInAt,
                             Integer checkedMinutes, Integer selfReportedMinutes, String source, String note) {
    }

    public record AmendmentView(UUID id, String beforeState, String afterState, Integer beforeCheckedMinutes,
                                Integer afterCheckedMinutes, String reason, UUID amendedBy, Instant amendedAt) {
    }

    public record ReviewCandidate(UUID personId, String personName, long absentCount, Double attendanceRate) {
    }

    public record SessionSummary(UUID sessionId, String title, String status, int plannedMinutes, long totalRecords,
                                 long presentCount, long lateCount, long leaveCount, long absentCount,
                                 Double attendanceRate, long checkedMinutesTotal, long selfReportedMinutesTotal,
                                 boolean manualPending, List<ReviewCandidate> reviewCandidates) {
    }
}