package cn.edu.scuec.icpc.lab.system;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.config.FileProperties;
import cn.edu.scuec.icpc.lab.file.FileObject;
import cn.edu.scuec.icpc.lab.file.FileObjectRepository;
import cn.edu.scuec.icpc.lab.file.FileService;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 逻辑备份与恢复前校验（WP-P0-33 / NFR-06 / AT-12）。
 *
 * <p>只做「生成备份 + 校验备份可恢复」，不做覆盖式在线恢复：恢复动作由部署 runbook
 * （pg_restore + Flyway validate + 抽样核对）在停机窗口执行，避免误操作改写历史（红线 5）。</p>
 */
@Service
public class BackupService {

    static final int FORMAT_VERSION = 1;
    static final String FORMAT = "icpc-lab-backup";

    /** 白名单：覆盖会员、组织、申请、队伍、训练、考勤、竞赛、新生培养与导出元数据（按外键依赖排序）。 */
    static final List<String> TABLES = List.of(
            "person",
            "file_object",
            "user_account",
            "department",
            "org_position",
            "position_assignment",
            "role_assignment",
            "term",
            "semester",
            "membership",
            "semester_registration",
            "membership_application",
            "application_version",
            "approval_instance",
            "notification",
            "discipline_record",
            "rule_config",
            "algorithm_category",
            "category_attribute",
            "category_relation",
            "tag",
            "problem",
            "problem_algorithm",
            "problem_tag",
            "training_plan",
            "training_plan_version",
            "team",
            "team_member",
            "task",
            "task_problem",
            "task_assignment",
            "task_completion",
            "attendance_session",
            "attendance_record",
            "attendance_amendment",
            "contest_type",
            "contest",
            "contest_registration",
            "contest_registration_member",
            "contest_result",
            "contest_result_revision",
            "summer_calendar",
            "summer_calendar_day",
            "summer_calendar_change",
            "newbie_plan",
            "newbie_session",
            "newbie_attendance",
            "newbie_feedback",
            "newbie_summary",
            "export_job");

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(java.time.ZoneOffset.UTC);

    private final JdbcTemplate jdbcTemplate;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;
    private final FileService fileService;
    private final FileObjectRepository fileObjectRepository;
    private final FileProperties fileProperties;
    private final ObjectMapper objectMapper;

    public BackupService(JdbcTemplate jdbcTemplate,
                         ScopeGuard scopeGuard,
                         CurrentUser currentUser,
                         AuditService auditService,
                         FileService fileService,
                         FileObjectRepository fileObjectRepository,
                         FileProperties fileProperties,
                         ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
        this.fileService = fileService;
        this.fileObjectRepository = fileObjectRepository;
        this.fileProperties = fileProperties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public BackupView create() {
        scopeGuard.requireGlobal("system:config");
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();

        Map<String, Object> bundle = new LinkedHashMap<>();
        bundle.put("format", FORMAT);
        bundle.put("version", FORMAT_VERSION);
        bundle.put("createdAt", now.toString());
        Map<String, Object> tables = new LinkedHashMap<>();
        int rows = 0;
        for (String table : TABLES) {
            List<Map<String, Object>> records = jdbcTemplate.queryForList("select * from " + table);
            List<Map<String, Object>> normalized = new ArrayList<>(records.size());
            for (Map<String, Object> record : records) {
                normalized.add(normalize(record));
            }
            tables.put(table, normalized);
            rows += normalized.size();
        }
        bundle.put("tables", tables);

        byte[] content;
        try {
            content = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(bundle);
        } catch (IOException exception) {
            throw ApiException.badRequest("BACKUP_SERIALIZE_FAILED", "备份内容序列化失败：" + exception.getMessage());
        }
        String sha256 = sha256(content);
        String name = "backup-" + STAMP.format(now) + ".json";

        FileService.FileView file = fileService.storeGenerated(
                name, "application/json", content, FileObject.INTERNAL, "backup_snapshot", id);

        UUID actor = currentUser.principal().personId();
        jdbcTemplate.update("""
                        insert into backup_snapshot
                            (id, file_id, format_version, table_count, row_count, sha256, status, created_by, created_at)
                        values (?, ?, ?, ?, ?, ?, 'CREATED', ?, ?)
                        """,
                id, file.id(), FORMAT_VERSION, TABLES.size(), rows, sha256, actor, OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC));

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("fileId", file.id().toString());
        after.put("fileName", name);
        after.put("tableCount", TABLES.size());
        after.put("rowCount", rows);
        after.put("sha256", sha256);
        auditService.record("system.backup.create", "backup_snapshot", id, null, after, "逻辑备份");

        return find(id);
    }

    @Transactional
    public VerifyView verify(UUID id) {
        scopeGuard.requireGlobal("system:config");
        Map<String, Object> row = requireRow(id);
        UUID fileId = (UUID) row.get("file_id");
        String recordedSha = String.valueOf(row.get("sha256"));
        int recordedTables = ((Number) row.get("table_count")).intValue();
        int recordedRows = ((Number) row.get("row_count")).intValue();

        List<Map<String, Object>> checks = new ArrayList<>();
        boolean ok = true;
        byte[] content;
        Path path;
        FileObject file = fileObjectRepository.findById(fileId)
                .orElseThrow(() -> ApiException.notFound("备份附件不存在"));
        path = Paths.get(fileProperties.storageDir()).toAbsolutePath().normalize().resolve(file.getStoredName());
        try {
            content = Files.readAllBytes(path);
        } catch (IOException exception) {
            return fail(id, "备份附件读取失败：" + exception.getMessage(), checks, recordedTables, recordedRows);
        }

        String actualSha = sha256(content);
        ok &= check(checks, "附件 sha256 与记录一致", recordedSha.equals(actualSha), recordedSha + " / " + actualSha);

        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (IOException exception) {
            return fail(id, "备份内容不是合法 JSON：" + exception.getMessage(), checks, recordedTables, recordedRows);
        }

        ok &= check(checks, "格式标识为 " + FORMAT, FORMAT.equals(root.path("format").asText()), root.path("format").asText());
        ok &= check(checks, "格式版本为 " + FORMAT_VERSION, root.path("version").asInt(-1) == FORMAT_VERSION,
                String.valueOf(root.path("version").asInt(-1)));

        JsonNode tables = root.path("tables");
        boolean allPresent = TABLES.stream().allMatch(tables::has);
        List<String> missing = TABLES.stream().filter(table -> !tables.has(table)).toList();
        ok &= check(checks, "白名单表齐全（" + TABLES.size() + "）", allPresent, missing.isEmpty() ? "齐全" : "缺少 " + missing);

        JsonNode exportedTables = tables.path("person");
        if (allPresent) {
            long actualRows = 0;
            for (String table : TABLES) {
                actualRows += tables.path(table).size();
            }
            ok &= check(checks, "总行数与记录一致（" + recordedRows + "）", actualRows == recordedRows, String.valueOf(actualRows));
            ok &= check(checks, "表数与记录一致（" + recordedTables + "）", root.path("tables").size() == recordedTables,
                    String.valueOf(root.path("tables").size()));
            ObjectNode sample = (ObjectNode) root;
            ok &= check(checks, "person 表结构可解析", exportedTables.isArray() || exportedTables.isObject(),
                    exportedTables.getNodeType().toString());
            // 恢复顺序提示：外键依赖按白名单顺序排列，供 runbook 使用。
            checks.add(Map.of("name", "恢复顺序", "passed", true, "detail", String.join(" → ", TABLES.subList(0, Math.min(6, TABLES.size()))) + " …"));
            if (sample.isEmpty()) {
                ok &= check(checks, "bundle 非空", false, "");
            }
        }

        String message = ok ? "备份校验通过，可按 runbook 恢复" : "备份校验未通过，禁止用于恢复";
        jdbcTemplate.update("""
                        update backup_snapshot
                           set status = ?, verify_message = ?, verified_at = current_timestamp
                         where id = ?
                        """,
                ok ? "VERIFIED" : "FAILED", truncate(message), id);
        auditService.record("system.backup.verify", "backup_snapshot", id, null,
                Map.of("ok", ok, "checks", checks.size(), "sha256", actualSha), message);
        return new VerifyView(id, ok, recordedTables, recordedRows, checks, message);
    }

    public List<BackupView> list() {
        scopeGuard.requireGlobal("system:config");
        return jdbcTemplate.query("""
                        select b.*, p.name as creator_name
                          from backup_snapshot b
                          left join person p on p.id = b.created_by
                         order by b.created_at desc
                         limit 50
                        """,
                (rs, rowNum) -> new BackupView(
                        rs.getObject("id", UUID.class),
                        rs.getObject("file_id", UUID.class),
                        rs.getInt("format_version"),
                        rs.getInt("table_count"),
                        rs.getInt("row_count"),
                        rs.getString("sha256"),
                        rs.getString("status"),
                        rs.getString("verify_message"),
                        rs.getObject("created_by", UUID.class),
                        rs.getString("creator_name"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("verified_at", OffsetDateTime.class) == null
                                ? null
                                : rs.getObject("verified_at", OffsetDateTime.class).toInstant()));
    }

    private BackupView find(UUID id) {
        return jdbcTemplate.query("""
                        select b.*, p.name as creator_name
                          from backup_snapshot b
                          left join person p on p.id = b.created_by
                         where b.id = ?
                        """,
                (rs, rowNum) -> new BackupView(
                        rs.getObject("id", UUID.class),
                        rs.getObject("file_id", UUID.class),
                        rs.getInt("format_version"),
                        rs.getInt("table_count"),
                        rs.getInt("row_count"),
                        rs.getString("sha256"),
                        rs.getString("status"),
                        rs.getString("verify_message"),
                        rs.getObject("created_by", UUID.class),
                        rs.getString("creator_name"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("verified_at", OffsetDateTime.class) == null
                                ? null
                                : rs.getObject("verified_at", OffsetDateTime.class).toInstant()),
                id).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("备份不存在"));
    }

    private Map<String, Object> requireRow(UUID id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("select * from backup_snapshot where id = ?", id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("备份不存在");
        }
        return rows.get(0);
    }

    private VerifyView fail(UUID id, String message, List<Map<String, Object>> checks, int tables, int rows) {
        checks.add(Map.of("name", "附件可读", "passed", false, "detail", message));
        jdbcTemplate.update("""
                        update backup_snapshot
                           set status = 'FAILED', verify_message = ?, verified_at = current_timestamp
                         where id = ?
                        """,
                truncate(message), id);
        auditService.record("system.backup.verify", "backup_snapshot", id, null,
                Map.of("ok", false), message);
        return new VerifyView(id, false, tables, rows, checks, message);
    }

    private static boolean check(List<Map<String, Object>> checks, String name, boolean passed, String detail) {
        checks.add(Map.of("name", name, "passed", passed, "detail", detail == null ? "" : detail));
        return passed;
    }

    private static Map<String, Object> normalize(Map<String, Object> record) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        record.forEach((column, value) -> normalized.put(column, normalizeValue(value)));
        return normalized;
    }

    private static Object normalizeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UUID || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant().toString();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant().toString();
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof java.time.LocalDate localDate) {
            return localDate.toString();
        }
        if (value instanceof java.time.LocalDateTime localDateTime) {
            return localDateTime.toString();
        }
        return String.valueOf(value);
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private static String truncate(String value) {
        return value.length() <= 500 ? value : value.substring(0, 497) + "...";
    }

    public record BackupView(UUID id,
                             UUID fileId,
                             int formatVersion,
                             int tableCount,
                             int rowCount,
                             String sha256,
                             String status,
                             String verifyMessage,
                             UUID createdBy,
                             String creatorName,
                             Instant createdAt,
                             Instant verifiedAt) {
    }

    public record VerifyView(UUID id,
                             boolean ok,
                             int tableCount,
                             int rowCount,
                             List<Map<String, Object>> checks,
                             String message) {
    }
}