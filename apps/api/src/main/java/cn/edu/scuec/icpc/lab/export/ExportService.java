package cn.edu.scuec.icpc.lab.export;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.file.FileObject;
import cn.edu.scuec.icpc.lab.file.FileService;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.security.AccountPrincipal;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 报表导出（B4 WP-P0-25 / FR-30 / DATA-12 / DATA-13）。
 *
 * <p>红线与口径：
 * <ul>
 *   <li>导出单独授权：申请 {@code export:request}、审批 {@code export:approve}、下载 {@code export:download}（DATA-12）；</li>
 *   <li>与页面同源同权限：报表查询权限为 {@code report:read}，范围过滤在 SQL 内完成（DATA-13 / TECH-11）；</li>
 *   <li>申请人不得自批（I-07）；非本人申请需全局 {@code export:download} 才可下载；</li>
 *   <li>申请时冻结数据范围与筛选条件，生成后记录行数并审计（DATA-12）。</li>
 * </ul>
 *
 * <p>生成时机：审批通过后首次下载时惰性生成（本仓库无调度器；生产可替换为异步队列，见 Q-B4-13）。
 */
@Service
public class ExportService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final java.util.regex.Pattern FILTER_DATE =
            java.util.regex.Pattern.compile("\"(%s)\"\\s*:\\s*\"(\\d{4}-\\d{2}-\\d{2})\"");

    private final Map<String, Report> reports = buildReports();

    private final JdbcTemplate jdbcTemplate;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final FileService fileService;
    private final ObjectMapper objectMapper;

    public ExportService(JdbcTemplate jdbcTemplate, CurrentUser currentUser, ScopeGuard scopeGuard,
                         AuditService auditService, NotificationService notificationService,
                         FileService fileService, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.fileService = fileService;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------ 申请 / 审批

    @Transactional
    public JobView request(RequestCommand command) {
        scopeGuard.requireAnyScope("report:read");
        if (command == null || command.jobType() == null || command.jobType().isBlank()) {
            throw ApiException.badRequest("EXPORT_JOB_TYPE_REQUIRED", "必须指定报表类型");
        }
        String jobType = command.jobType().toUpperCase(Locale.ROOT);
        Report report = reports.get(jobType);
        if (report == null) {
            throw ApiException.badRequest("EXPORT_JOB_TYPE_UNSUPPORTED", "不支持的报表类型：" + jobType);
        }
        String format = command.format() == null ? "CSV" : command.format().toUpperCase(Locale.ROOT);
        if (!"CSV".equals(format)) {
            throw ApiException.badRequest("EXPORT_FORMAT_UNSUPPORTED",
                    "当前仅支持 CSV 导出（XLSX 待引入 POI，见 Q-B4-14）");
        }
        String filtersJson = normalizeFilters(command.filtersJson());
        AccountPrincipal principal = currentUser.principal();
        boolean global = scopeGuard.hasGlobal("report:read");
        String scopeJson = global
                ? "{\"global\":true}"
                : "{\"personId\":\"" + principal.personId() + "\"}";

        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                insert into export_job (id, job_type, format, filters_json, scope_json, status,
                                        requested_by, requested_at, created_by, updated_by)
                values (?, ?, ?, ?, ?, 'PENDING', ?, current_timestamp, ?, ?)
                """, id, jobType, format, filtersJson, scopeJson,
                principal.personId(), principal.personId(), principal.personId());
        auditService.record("export.request", "export_job", id, null,
                Map.of("jobType", jobType, "format", format,
                        "filters", filtersJson == null ? "" : filtersJson, "scope", scopeJson), null);
        notificationService.notifyPermissionHolders("export:approve", "EXPORT_REQUEST",
                "新的导出申请", "报表 " + report.title() + " 等待审批", "export_job", id);
        return jobView(id);
    }

    @Transactional
    public JobView approve(UUID id) {
        scopeGuard.requireGlobal("export:approve");
        Map<String, Object> row = requireRow(id);
        scopeGuard.assertNotSelf(toUuid(row.get("requested_by")));
        requireStatus(row, "PENDING", "只能审批待处理（PENDING）的导出申请");
        AccountPrincipal principal = currentUser.principal();
        jdbcTemplate.update("""
                update export_job
                   set status = 'APPROVED', approved_by = ?, approved_at = current_timestamp, updated_by = ?
                 where id = ?
                """, principal.personId(), principal.personId(), id);
        auditService.record("export.approve", "export_job", id, null,
                Map.of("jobType", String.valueOf(row.get("job_type")), "format", String.valueOf(row.get("format"))),
                null);
        notificationService.notify(toUuid(row.get("requested_by")), "EXPORT_APPROVED",
                "导出申请已批准", "报表已批准，可下载", "export_job", id);
        return jobView(id);
    }

    @Transactional
    public JobView reject(UUID id, String reason) {
        scopeGuard.requireGlobal("export:approve");
        Map<String, Object> row = requireRow(id);
        scopeGuard.assertNotSelf(toUuid(row.get("requested_by")));
        requireStatus(row, "PENDING", "只能驳回待处理（PENDING）的导出申请");
        if (reason == null || reason.isBlank()) {
            throw ApiException.badRequest("EXPORT_REJECT_REASON_REQUIRED", "驳回必须填写原因");
        }
        AccountPrincipal principal = currentUser.principal();
        jdbcTemplate.update("""
                update export_job
                   set status = 'REJECTED', reject_reason = ?, approved_by = ?, approved_at = current_timestamp,
                       updated_by = ?
                 where id = ?
                """, reason.trim(), principal.personId(), principal.personId(), id);
        auditService.record("export.reject", "export_job", id, null,
                Map.of("jobType", String.valueOf(row.get("job_type")), "reason", reason.trim()), reason.trim());
        notificationService.notify(toUuid(row.get("requested_by")), "EXPORT_REJECTED",
                "导出申请被驳回", reason.trim(), "export_job", id);
        return jobView(id);
    }

    // ------------------------------------------------------------------ 下载（惰性生成）

    @Transactional
    public DownloadView download(UUID id) {
        scopeGuard.requireAnyScope("export:download");
        Map<String, Object> row = requireRow(id);
        UUID requester = toUuid(row.get("requested_by"));
        AccountPrincipal principal = currentUser.principal();
        if (!principal.personId().equals(requester) && !scopeGuard.hasGlobal("export:download")) {
            throw ApiException.forbidden("FORBIDDEN", "只能下载本人申请的导出文件");
        }
        String status = String.valueOf(row.get("status"));
        switch (status) {
            case "REJECTED" -> throw ApiException.conflict("EXPORT_REJECTED", "申请已被驳回，不能下载");
            case "PENDING" -> throw ApiException.conflict("EXPORT_NOT_APPROVED", "申请尚未批准，不能下载");
            case "FAILED" -> throw ApiException.conflict("EXPORT_FAILED", "上次生成失败，请重新申请");
            default -> {
            }
        }
        if ("APPROVED".equals(status)) {
            generate(id, row);
            row = requireRow(id);
        }
        FileService.FileView file = fileService.view(toUuid(row.get("file_id")));
        long rowCount = row.get("row_count") == null ? 0 : ((Number) row.get("row_count")).longValue();
        auditService.record("export.download", "export_job", id, null,
                Map.of("jobType", String.valueOf(row.get("job_type")), "rowCount", rowCount,
                        "fileId", String.valueOf(row.get("file_id"))), null);
        return new DownloadView(id, String.valueOf(row.get("job_type")), "COMPLETED", rowCount,
                file.id(), file.originalName(), file.downloadUrl());
    }

    private void generate(UUID id, Map<String, Object> row) {
        String jobType = String.valueOf(row.get("job_type"));
        Report report = reports.get(jobType);
        try {
            JsonNode scope = objectMapper.readTree(String.valueOf(row.get("scope_json")));
            boolean global = scope.path("global").asBoolean(false);
            List<Object> args = new ArrayList<>();
            String filterClause = "";
            String filters = row.get("filters_json") == null ? null : String.valueOf(row.get("filters_json"));
            if (report.dateFiltered() && filters != null) {
                LocalDate from = filterDate(filters, "from");
                LocalDate to = filterDate(filters, "to");
                if (from != null) {
                    filterClause += " and s.start_at >= ?";
                    args.add(from.atStartOfDay().atOffset(ZoneOffset.UTC));
                }
                if (to != null) {
                    filterClause += " and s.start_at < ?";
                    args.add(to.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC));
                }
            }
            String sql = report.sql();
            if (!global) {
                UUID personId = UUID.fromString(scope.path("personId").asText());
                sql += report.scopeClause();
                for (int i = 0; i < report.scopeArgCount(); i++) {
                    args.add(personId);
                }
            }
            sql = sql + filterClause;
            RowMapper<List<Object>> mapper = report.mapper();
            List<List<Object>> rows = jdbcTemplate.query(sql, mapper, args.toArray());
            byte[] content = csv(report.headers(), rows);
            String filename = "export-" + jobType.toLowerCase(Locale.ROOT) + "-" + id + ".csv";
            FileService.FileView file = fileService.storeGenerated(filename, "text/csv;charset=utf-8", content,
                    FileObject.SCOPED, "export_job", id);
            jdbcTemplate.update("""
                    update export_job
                       set status = 'COMPLETED', file_id = ?, row_count = ?, finished_at = current_timestamp,
                           updated_by = ?
                     where id = ?
                    """, file.id(), rows.size(), currentUser.principal().personId(), id);
            auditService.record("export.generate", "export_job", id, null,
                    Map.of("jobType", jobType, "rowCount", rows.size(), "fileId", String.valueOf(file.id()),
                            "filters", filters == null ? "" : filters), null);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            String message = truncate(ex.getMessage(), 500);
            jdbcTemplate.update("""
                    update export_job
                       set status = 'FAILED', error_message = ?, finished_at = current_timestamp, updated_by = ?
                     where id = ?
                    """, message, currentUser.principal().personId(), id);
            auditService.record("export.fail", "export_job", id, null,
                    Map.of("jobType", jobType, "error", message == null ? "" : message), null);
            throw ex instanceof com.fasterxml.jackson.core.JsonProcessingException jex
                    ? new IllegalStateException("导出范围快照损坏", jex)
                    : (RuntimeException) ex;
        }
    }

    // ------------------------------------------------------------------ 查询视图

    @Transactional(readOnly = true)
    public List<JobView> mine() {
        scopeGuard.requireAnyScope("report:read");
        return jdbcTemplate.query("select * from export_job where requested_by = ? order by requested_at desc",
                (rs, i) -> mapJob(rs), currentUser.principal().personId());
    }

    @Transactional(readOnly = true)
    public List<JobView> list(String status) {
        scopeGuard.requireAnyScope("report:read");
        if (status == null || status.isBlank()) {
            return jdbcTemplate.query("select * from export_job order by requested_at desc",
                    (rs, i) -> mapJob(rs));
        }
        return jdbcTemplate.query("select * from export_job where status = ? order by requested_at desc",
                (rs, i) -> mapJob(rs), status.toUpperCase(Locale.ROOT));
    }

    @Transactional(readOnly = true)
    public JobView view(UUID id) {
        scopeGuard.requireAnyScope("report:read");
        Map<String, Object> row = requireRow(id);
        UUID requester = toUuid(row.get("requested_by"));
        boolean canSee = currentUser.principal().personId().equals(requester)
                || scopeGuard.hasGlobal("export:approve") || scopeGuard.hasGlobal("export:download");
        if (!canSee) {
            throw ApiException.forbidden("FORBIDDEN", "只能查看本人的导出申请");
        }
        return jobFromRow(row);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> catalog() {
        scopeGuard.requireAnyScope("report:read");
        List<Map<String, Object>> items = new ArrayList<>();
        reports.forEach((code, report) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("jobType", code);
            item.put("title", report.title());
            item.put("headers", report.headers());
            item.put("formats", List.of("CSV"));
            items.add(item);
        });
        items.sort((a, b) -> String.valueOf(a.get("jobType")).compareTo(String.valueOf(b.get("jobType"))));
        return items;
    }

    // ------------------------------------------------------------------ 内部

    private JobView jobView(UUID id) {
        return jobFromRow(requireRow(id));
    }

    private static JobView jobFromRow(Map<String, Object> row) {
        return new JobView(toUuid(row.get("id")), String.valueOf(row.get("job_type")), String.valueOf(row.get("format")),
                row.get("filters_json") == null ? null : String.valueOf(row.get("filters_json")),
                String.valueOf(row.get("status")), toUuid(row.get("requested_by")),
                toInstant(row.get("requested_at")), toUuid(row.get("approved_by")),
                toInstant(row.get("approved_at")),
                row.get("reject_reason") == null ? null : String.valueOf(row.get("reject_reason")),
                row.get("row_count") == null ? null : ((Number) row.get("row_count")).intValue(),
                toUuid(row.get("file_id")),
                row.get("error_message") == null ? null : String.valueOf(row.get("error_message")),
                toInstant(row.get("finished_at")));
    }

    private JobView mapJob(java.sql.ResultSet rs) {
        try {
            return new JobView(toUuid(rs.getObject("id")), rs.getString("job_type"), rs.getString("format"),
                    rs.getString("filters_json"), rs.getString("status"), toUuid(rs.getObject("requested_by")),
                    toInstant(rs.getObject("requested_at")), toUuid(rs.getObject("approved_by")),
                    toInstant(rs.getObject("approved_at")), rs.getString("reject_reason"),
                    rs.getObject("row_count") == null ? null : ((Number) rs.getObject("row_count")).intValue(),
                    toUuid(rs.getObject("file_id")), rs.getString("error_message"),
                    toInstant(rs.getObject("finished_at")));
        } catch (java.sql.SQLException ex) {
            throw new IllegalStateException("读取导出作业失败", ex);
        }
    }

    private Map<String, Object> requireRow(UUID id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("select * from export_job where id = ?", id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("导出申请不存在");
        }
        return rows.get(0);
    }

    private static void requireStatus(Map<String, Object> row, String expected, String message) {
        if (!expected.equals(String.valueOf(row.get("status")))) {
            throw ApiException.conflict("EXPORT_JOB_STATE_INVALID", message);
        }
    }

    private static String normalizeFilters(String filtersJson) {
        if (filtersJson == null || filtersJson.isBlank()) {
            return null;
        }
        String trimmed = filtersJson.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw ApiException.badRequest("EXPORT_FILTER_INVALID", "筛选条件必须是 JSON 对象");
        }
        // 数据范围只能由服务端冻结，客户端自报范围一律拒绝（TECH-11 / DATA-13）。
        if (trimmed.contains("\"scope\"") || trimmed.contains("\"global\"") || trimmed.contains("\"personId\"")) {
            throw ApiException.badRequest("EXPORT_FILTER_INVALID", "筛选条件不得包含数据范围字段");
        }
        return trimmed;
    }

    private static LocalDate filterDate(String filtersJson, String key) {
        java.util.regex.Matcher matcher = FILTER_DATE.matcher(filtersJson);
        java.util.regex.Matcher scoped = java.util.regex.Pattern
                .compile("\"" + key + "\"\\s*:\\s*\"(\\d{4}-\\d{2}-\\d{2})\"").matcher(filtersJson);
        if (!scoped.find()) {
            return null;
        }
        try {
            return LocalDate.parse(scoped.group(1));
        } catch (RuntimeException ex) {
            throw ApiException.badRequest("EXPORT_FILTER_INVALID", "日期筛选必须为 yyyy-MM-dd");
        }
    }

    private static byte[] csv(List<String> headers, List<List<Object>> rows) {
        StringBuilder builder = new StringBuilder("\uFEFF");
        builder.append(join(headers)).append("\r\n");
        for (List<Object> row : rows) {
            builder.append(join(row)).append("\r\n");
        }
        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String join(List<?> cells) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(cell(cells.get(i)));
        }
        return builder.toString();
    }

    private static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String text;
        if (value instanceof OffsetDateTime odt) {
            text = odt.atZoneSameInstant(ZoneOffset.UTC).format(TS);
        } else if (value instanceof Instant instant) {
            text = instant.atZone(ZoneOffset.UTC).format(TS);
        } else if (value instanceof BigDecimal decimal) {
            text = decimal.stripTrailingZeros().toPlainString();
        } else {
            text = String.valueOf(value);
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    private static UUID toUuid(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof UUID uuid ? uuid : UUID.fromString(String.valueOf(value));
    }

    private static Instant toInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof java.time.LocalDateTime local) {
            return local.toInstant(ZoneOffset.UTC);
        }
        return Instant.parse(String.valueOf(value));
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    private Map<String, Report> buildReports() {
        Map<String, Report> map = new LinkedHashMap<>();
        map.put("MEMBERS", new Report("会员名单",
                List.of("学号", "姓名", "性别", "部门", "年级", "会员类型", "状态", "考核"),
                """
                select p.student_no, p.name, p.gender, d.name, p.grade, m.type, m.lifecycle, m.assessment
                  from membership m
                  join person p on p.id = m.person_id
                  left join department d on d.id = p.department_id
                 where m.active_key is not null
                """,
                " and m.person_id = ?", 1, false,
                (rs, i) -> Arrays.asList(rs.getObject(1), rs.getObject(2), rs.getObject(3), rs.getObject(4),
                        rs.getObject(5), rs.getObject(6), rs.getObject(7), rs.getObject(8))));
        map.put("TEAMS", new Report("队伍名单",
                List.of("队伍编号", "队伍名称", "状态", "赛季", "在队人数", "创建时间"),
                """
                select t.code, t.name, t.status, t.season_term_id,
                       (select count(*) from team_member tm where tm.team_id = t.id and tm.left_at is null),
                       t.created_at
                  from team t
                 where 1 = 1
                """,
                " and t.id in (select team_id from team_member where person_id = ? and left_at is null)",
                1, false,
                (rs, i) -> Arrays.asList(rs.getObject(1), rs.getObject(2), rs.getObject(3), rs.getObject(4),
                        rs.getObject(5), rs.getObject(6))));
        map.put("ATTENDANCE", new Report("训练签到",
                List.of("训练时间", "训练主题", "学号", "姓名", "出勤状态", "实到分钟", "自报分钟", "来源"),
                """
                select s.start_at, s.title, p.student_no, p.name, r.state, r.checked_minutes,
                       r.self_reported_minutes, r.source
                  from attendance_record r
                  join attendance_session s on s.id = r.session_id
                  join person p on p.id = r.person_id
                 where 1 = 1
                """,
                " and r.person_id = ?", 1, true,
                (rs, i) -> Arrays.asList(rs.getObject(1), rs.getObject(2), rs.getObject(3), rs.getObject(4),
                        rs.getObject(5), rs.getObject(6), rs.getObject(7), rs.getObject(8))));
        map.put("RESULTS", new Report("成绩与奖项",
                List.of("赛事", "对象", "名次", "分数", "奖项", "奖项等级", "状态"),
                """
                select c.name, coalesce(p.name, t.name), r.rank_no, r.score, r.award, r.award_level, r.status
                  from contest_result r
                  join contest c on c.id = r.contest_id
                  left join contest_registration g on g.id = r.registration_id
                  left join person p on p.id = g.person_id
                  left join team t on t.id = g.team_id
                 where 1 = 1
                """,
                " and (g.person_id = ? or g.team_id in"
                        + " (select team_id from team_member where person_id = ? and left_at is null))",
                2, false,
                (rs, i) -> Arrays.asList(rs.getObject(1), rs.getObject(2), rs.getObject(3), rs.getObject(4),
                        rs.getObject(5), rs.getObject(6), rs.getObject(7))));
        return map;
    }

    private record Report(String title, List<String> headers, String sql, String scopeClause,
                          int scopeArgCount, boolean dateFiltered, RowMapper<List<Object>> mapper) {
    }

    public record RequestCommand(String jobType, String format, String filtersJson) {
    }

    public record JobView(UUID id, String jobType, String format, String filtersJson, String status,
                          UUID requestedBy, Instant requestedAt, UUID approvedBy, Instant approvedAt,
                          String rejectReason, Integer rowCount, UUID fileId, String errorMessage,
                          Instant finishedAt) {
    }

    public record DownloadView(UUID id, String jobType, String status, long rowCount,
                               UUID fileId, String originalName, String downloadUrl) {
    }
}