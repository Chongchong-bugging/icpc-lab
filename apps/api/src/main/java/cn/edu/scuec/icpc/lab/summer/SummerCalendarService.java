package cn.edu.scuec.icpc.lab.summer;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.common.PageResponse;
import cn.edu.scuec.icpc.lab.notification.NotificationService;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.time.DayOfWeek;
import java.time.LocalDate;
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
 * 暑训日历（WP-P0-20；FR-21；BR-14/15/16；AT-07）。
 *
 * <p>BR-14 模板：周一至周六训练、周六下午集体活动、周日休息；起止日期必须人工填写（BR-16，不预置）；
 * 临时变更必须给出原因，只追加 {@code summer_calendar_change}，不覆盖历史。生成模板与公示是两个动作
 * （{@code DRAFT} → {@code PUBLISHED}），发布后学员才看到正式安排。
 */
@Service
public class SummerCalendarService {

    private static final String DRAFT = "DRAFT";
    private static final String PUBLISHED = "PUBLISHED";

    private static final String TRAINING = "TRAINING";
    private static final String REST = "REST";
    private static final String ACTIVITY = "ACTIVITY";

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;
    private final NotificationService notificationService;

    public SummerCalendarService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                                 AuditService auditService, NotificationService notificationService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    public PageResponse<CalendarSummary> list(UUID termId, int page, int size) {
        StringBuilder where = new StringBuilder(" where 1 = 1");
        List<Object> args = new ArrayList<>();
        if (termId != null) {
            where.append(" and c.term_id = ?");
            args.add(termId);
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Long total = jdbc.queryForObject("select count(*) from summer_calendar c" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add((long) safePage * safeSize);
        List<CalendarSummary> items = jdbc.query("""
                select c.id, c.term_id, c.name, c.start_date, c.end_date, c.status, c.published_at,
                       (select count(*) from summer_calendar_day d where d.calendar_id = c.id) as day_count
                from summer_calendar c
                """ + where + " order by c.start_date desc limit ? offset ?", this::mapSummary, pageArgs.toArray());
        return new PageResponse<>(items, safePage, safeSize, total == null ? 0 : total);
    }

    @Transactional
    public CalendarView create(CreateCommand command) {
        scopeGuard.requireGlobal("plan:write");
        if (command.termId() == null || command.startDate() == null || command.endDate() == null) {
            throw ApiException.badRequest("SUMMER_CALENDAR_INVALID", "学期与起止日期必填（BR-16 不预置日期）");
        }
        if (command.endDate().isBefore(command.startDate())) {
            throw ApiException.badRequest("SUMMER_CALENDAR_INVALID", "结束日期不能早于开始日期");
        }
        if (command.endDate().isAfter(command.startDate().plusMonths(6))) {
            throw ApiException.badRequest("SUMMER_CALENDAR_INVALID", "暑训周期不得超过 6 个月");
        }
        if (jdbc.queryForObject("select count(*) from term where id = ?", Integer.class, command.termId()) == 0) {
            throw ApiException.badRequest("SUMMER_CALENDAR_INVALID", "学期不存在");
        }
        String name = command.name() == null || command.name().isBlank()
                ? "暑训 " + command.startDate() + " ~ " + command.endDate() : command.name().trim();
        Integer duplicate = jdbc.queryForObject(
                "select count(*) from summer_calendar where term_id = ? and name = ?", Integer.class,
                command.termId(), name);
        if (duplicate != null && duplicate > 0) {
            throw ApiException.conflict("SUMMER_CALENDAR_EXISTS", "该学期已存在同名暑训日历");
        }

        UUID id = UUID.randomUUID();
        UUID actor = currentUser.principal().personId();
        jdbc.update("""
                insert into summer_calendar (id, term_id, name, start_date, end_date, status, note,
                    created_by, updated_by)
                values (?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?)
                """, id, command.termId(), name, command.startDate(), command.endDate(), command.note(), actor, actor);
        List<DayView> days = generateTemplate(id, command.startDate(), command.endDate());
        auditService.record("summer.calendar.create", "summer_calendar", id, null,
                Map.of("name", name, "startDate", command.startDate().toString(),
                        "endDate", command.endDate().toString(), "days", days.size()),
                command.note());
        return new CalendarView(id, command.termId(), name, command.startDate(), command.endDate(), DRAFT,
                null, days.size(), days);
    }

    public CalendarView get(UUID id) {
        Row row = load(id);
        return new CalendarView(row.id(), row.termId(), row.name(), row.startDate(), row.endDate(), row.status(),
                row.publishedAt(), days(id).size(), days(id));
    }

    public List<DayView> days(UUID calendarId) {
        load(calendarId);
        return jdbc.query("""
                select d.id, d.day_date, d.kind, d.afternoon_kind, d.title, d.note,
                       (select count(*) from summer_calendar_change ch where ch.day_id = d.id) as change_count
                from summer_calendar_day d where d.calendar_id = ? order by d.day_date
                """, (rs, i) -> new DayView(rs.getObject("id", UUID.class), rs.getObject("day_date", LocalDate.class),
                rs.getString("kind"), rs.getString("afternoon_kind"), rs.getString("title"), rs.getString("note"),
                rs.getInt("change_count")), calendarId);
    }

    @Transactional
    public DayView changeDay(UUID calendarId, UUID dayId, ChangeCommand command) {
        scopeGuard.requireGlobal("plan:write");
        if (command.reason() == null || command.reason().isBlank()) {
            throw ApiException.badRequest("SUMMER_CHANGE_REASON_REQUIRED", "临时变更必须填写原因（BR-14）");
        }
        Row calendar = load(calendarId);
        if (!PUBLISHED.equals(calendar.status()) && !DRAFT.equals(calendar.status())) {
            throw ApiException.conflict("SUMMER_CALENDAR_ARCHIVED", "已归档日历不可变更");
        }
        DayRow before = jdbc.query("""
                select id, day_date, kind, afternoon_kind, title, note from summer_calendar_day
                where id = ? and calendar_id = ?
                """, rs -> rs.next() ? new DayRow(rs.getObject("id", UUID.class),
                rs.getObject("day_date", LocalDate.class), rs.getString("kind"),
                rs.getString("afternoon_kind"), rs.getString("title"), rs.getString("note")) : null,
                dayId, calendarId);
        if (before == null) {
            throw ApiException.notFound("日历日不存在");
        }
        String kind = command.kind() == null || command.kind().isBlank() ? before.kind() : command.kind();
        if (!List.of(TRAINING, REST, ACTIVITY, "SHARING", "MAKEUP").contains(kind)) {
            throw ApiException.badRequest("SUMMER_DAY_KIND_INVALID", "未知日程类型：" + kind);
        }
        String afternoonKind = command.afternoonKind() != null
                ? (command.afternoonKind().isBlank() ? null : command.afternoonKind()) : before.afternoonKind();
        if (afternoonKind != null && !List.of(ACTIVITY, "SHARING").contains(afternoonKind)) {
            throw ApiException.badRequest("SUMMER_DAY_KIND_INVALID", "未知下午安排类型：" + afternoonKind);
        }
        String title = command.title() != null ? command.title() : before.title();
        String note = command.note() != null ? command.note() : before.note();
        UUID actor = currentUser.principal().personId();

        jdbc.update("""
                update summer_calendar_day set kind = ?, afternoon_kind = ?, title = ?, note = ?,
                    updated_at = current_timestamp
                where id = ?
                """, kind, afternoonKind, title, note, dayId);
        jdbc.update("""
                insert into summer_calendar_change (id, calendar_id, day_id, day_date,
                    before_kind, after_kind, before_afternoon_kind, after_afternoon_kind,
                    before_title, after_title, reason, changed_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), calendarId, dayId, before.dayDate(), before.kind(), kind,
                before.afternoonKind(), afternoonKind, before.title(), title, command.reason().trim(), actor);
        auditService.record("summer.day.change", "summer_calendar_day", dayId,
                Map.of("kind", before.kind(), "title", String.valueOf(before.title())),
                Map.of("kind", kind, "title", String.valueOf(title)), command.reason().trim());
        return days(calendarId).stream().filter(day -> day.id().equals(dayId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("日历日不存在"));
    }

    @Transactional
    public CalendarView publish(UUID id) {
        scopeGuard.requireGlobal("plan:publish");
        Row row = load(id);
        if (!DRAFT.equals(row.status())) {
            throw ApiException.conflict("SUMMER_CALENDAR_STATE_INVALID", "只有草稿日历可以发布");
        }
        jdbc.update("""
                update summer_calendar set status = 'PUBLISHED', published_at = current_timestamp,
                    updated_by = ?, updated_at = current_timestamp where id = ?
                """, currentUser.principal().personId(), id);
        auditService.record("summer.calendar.publish", "summer_calendar", id,
                Map.of("status", DRAFT), Map.of("status", PUBLISHED), null);
        notificationService.notifyPermissionHolders("plan:read", "SUMMER_CALENDAR",
                "暑训安排已发布", row.name() + "（" + row.startDate() + " ~ " + row.endDate() + "）",
                "summer_calendar", id);
        return get(id);
    }

    // ------------------------------------------------------------------ 内部

    /** BR-14：周一至周六训练，周六下午集体活动，周日休息。 */
    private List<DayView> generateTemplate(UUID calendarId, LocalDate start, LocalDate end) {
        List<DayView> days = new ArrayList<>();
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            boolean sunday = cursor.getDayOfWeek() == DayOfWeek.SUNDAY;
            String kind = sunday ? REST : TRAINING;
            String afternoonKind = cursor.getDayOfWeek() == DayOfWeek.SATURDAY ? ACTIVITY : null;
            String title = sunday ? "休息" : (afternoonKind != null ? "训练（下午集体活动）" : "训练");
            UUID dayId = UUID.randomUUID();
            jdbc.update("""
                    insert into summer_calendar_day (id, calendar_id, day_date, kind, afternoon_kind, title)
                    values (?, ?, ?, ?, ?, ?)
                    """, dayId, calendarId, cursor, kind, afternoonKind, title);
            days.add(new DayView(dayId, cursor, kind, afternoonKind, title, null, 0));
            cursor = cursor.plusDays(1);
        }
        return days;
    }

    private Row load(UUID id) {
        List<Row> rows = jdbc.query("""
                select id, term_id, name, start_date, end_date, status, published_at, note
                from summer_calendar where id = ?
                """, (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("name"), rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class), rs.getString("status"),
                rs.getObject("published_at", OffsetDateTime.class), rs.getString("note")), id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("暑训日历不存在");
        }
        return rows.get(0);
    }

    private CalendarSummary mapSummary(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new CalendarSummary(rs.getObject("id", UUID.class), rs.getObject("term_id", UUID.class),
                rs.getString("name"), rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class), rs.getString("status"),
                rs.getObject("published_at", OffsetDateTime.class), rs.getInt("day_count"));
    }

    private record Row(UUID id, UUID termId, String name, LocalDate startDate, LocalDate endDate,
                       String status, OffsetDateTime publishedAt, String note) {
    }

    private record DayRow(UUID id, LocalDate dayDate, String kind, String afternoonKind, String title,
                          String note) {
    }

    public record CreateCommand(UUID termId, String name, LocalDate startDate, LocalDate endDate, String note) {
    }

    public record ChangeCommand(String kind, String afternoonKind, String title, String note, String reason) {
    }

    public record CalendarSummary(UUID id, UUID termId, String name, LocalDate startDate, LocalDate endDate,
                                  String status, OffsetDateTime publishedAt, int dayCount) {
    }

    public record CalendarView(UUID id, UUID termId, String name, LocalDate startDate, LocalDate endDate,
                               String status, OffsetDateTime publishedAt, int dayCount, List<DayView> days) {
    }

    public record DayView(UUID id, LocalDate dayDate, String kind, String afternoonKind, String title,
                          String note, int changeCount) {
    }
}