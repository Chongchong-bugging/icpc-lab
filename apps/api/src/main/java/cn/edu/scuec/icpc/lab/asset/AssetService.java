package cn.edu.scuec.icpc.lab.asset;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** FR-32 资产台账、保管人、维护、盘点与交接。 */
@Service
public class AssetService {

    private static final Set<String> STATUS = Set.of("IN_USE", "IDLE", "REPAIR", "RETIRED");
    private static final Set<String> CATEGORIES = Set.of("EQUIPMENT", "FURNITURE", "BOOK", "CONSUMABLE", "OTHER");
    private static final Set<String> MAINTENANCE_KINDS = Set.of("REPAIR", "INSPECT", "TRANSFER");

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;

    public AssetService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                        AuditService auditService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
    }

    public List<AssetView> list(String status, String keyword) {
        scopeGuard.requireAnyScope("report:read");
        StringBuilder sql = new StringBuilder("""
                select a.*, p.name as holder_name, d.name as department_name
                  from asset a
                  left join person p on p.id = a.holder_person_id
                  left join department d on d.id = a.department_id
                 where 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" and a.status = ?");
            args.add(status);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (a.code like ? or a.name like ?)");
            args.add("%" + keyword + "%");
            args.add("%" + keyword + "%");
        }
        sql.append(" order by a.code limit 200");
        return jdbc.query(sql.toString(), (rs, row) -> view(rs), args.toArray());
    }

    public AssetView get(UUID id) {
        scopeGuard.requireAnyScope("report:read");
        return jdbc.query("""
                select a.*, p.name as holder_name, d.name as department_name
                  from asset a
                  left join person p on p.id = a.holder_person_id
                  left join department d on d.id = a.department_id
                 where a.id = ?
                """, (rs, row) -> view(rs), id).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("资产不存在"));
    }

    @Transactional
    public AssetView create(AssetCommand command) {
        scopeGuard.requireAnyScope("member:write");
        if (command.code() == null || command.code().isBlank()
                || command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("ASSET_INVALID", "资产编号与名称必填");
        }
        if (command.category() == null || !CATEGORIES.contains(command.category())) {
            throw ApiException.badRequest("ASSET_INVALID", "资产分类不合法");
        }
        if (count("select count(*) from asset where code = ?", command.code()) > 0) {
            throw ApiException.conflict("ASSET_CODE_EXISTS", "资产编号已存在");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into asset (id, code, name, category, status, holder_person_id, department_id,
                                   acquired_on, asset_value, note, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, command.code(), command.name(), command.category(),
                command.status() == null ? "IDLE" : command.status(),
                command.holderPersonId(), command.departmentId(), command.acquiredOn(),
                command.value(), command.note(), actorId());
        auditService.record("asset.create", "asset", id, null,
                Map.of("code", command.code(), "name", command.name()), null);
        return get(id);
    }

    @Transactional
    public AssetView transfer(UUID id, TransferCommand command) {
        scopeGuard.requireAnyScope("member:write");
        AssetView before = get(id);
        if (command.holderPersonId() != null
                && count("select count(*) from person where id = ?", command.holderPersonId()) == 0) {
            throw ApiException.badRequest("ASSET_HOLDER_INVALID", "保管人不存在");
        }
        if (command.status() != null && !STATUS.contains(command.status())) {
            throw ApiException.badRequest("ASSET_INVALID", "资产状态不合法");
        }
        jdbc.update("""
                update asset set holder_person_id = ?, status = coalesce(?, status),
                                 updated_at = current_timestamp
                 where id = ?
                """, command.holderPersonId(), command.status(), id);
        jdbc.update("""
                insert into asset_maintenance (id, asset_id, occurred_on, kind, note, created_by)
                values (?, ?, ?, 'TRANSFER', ?, ?)
                """, UUID.randomUUID(), id, LocalDate.now(),
                "交接：" + (command.note() == null ? "" : command.note()), actorId());
        auditService.record("asset.transfer", "asset", id,
                Map.of("holderPersonId", String.valueOf(before.holderPersonId()),
                        "status", before.status()),
                Map.of("holderPersonId", String.valueOf(command.holderPersonId())), command.note());
        return get(id);
    }

    @Transactional
    public MaintenanceView maintain(UUID assetId, MaintenanceCommand command) {
        scopeGuard.requireAnyScope("member:write");
        get(assetId);
        if (command.kind() == null || !MAINTENANCE_KINDS.contains(command.kind())) {
            throw ApiException.badRequest("ASSET_MAINTENANCE_INVALID", "维护类型不合法");
        }
        if (command.note() == null || command.note().isBlank()) {
            throw ApiException.badRequest("ASSET_MAINTENANCE_INVALID", "必须填写维护说明");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into asset_maintenance (id, asset_id, occurred_on, kind, note, created_by)
                values (?, ?, ?, ?, ?, ?)
                """, id, assetId, command.occurredOn() == null ? LocalDate.now() : command.occurredOn(),
                command.kind(), command.note(), actorId());
        if ("REPAIR".equals(command.kind())) {
            jdbc.update("update asset set status = 'REPAIR', updated_at = current_timestamp where id = ?",
                    assetId);
        }
        auditService.record("asset.maintain", "asset", assetId, null,
                Map.of("kind", command.kind()), command.note());
        return new MaintenanceView(id, assetId, command.kind(), command.note());
    }

    public List<MaintenanceView> maintenance(UUID assetId) {
        get(assetId);
        return jdbc.query("""
                select id, asset_id, kind, note, occurred_on from asset_maintenance
                 where asset_id = ? order by occurred_on desc limit 50
                """, (rs, row) -> new MaintenanceView(rs.getObject("id", UUID.class),
                rs.getObject("asset_id", UUID.class), rs.getString("kind"), rs.getString("note")), assetId);
    }

    @Transactional
    public InventoryView openInventory(InventoryCommand command) {
        scopeGuard.requireAnyScope("member:write");
        if (command.termId() == null || command.name() == null || command.name().isBlank()) {
            throw ApiException.badRequest("ASSET_INVENTORY_INVALID", "学期与盘点名称必填");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    insert into asset_inventory (id, term_id, name, started_on, created_by)
                    values (?, ?, ?, ?, ?)
                    """, id, command.termId(), command.name(),
                    command.startedOn() == null ? LocalDate.now() : command.startedOn(), actorId());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("ASSET_INVENTORY_EXISTS", "同学期同名盘点已存在");
        }
        auditService.record("asset.inventory.create", "asset_inventory", id, null,
                Map.of("name", command.name()), null);
        return inventories(command.termId()).stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow();
    }

    public List<InventoryView> inventories(UUID termId) {
        scopeGuard.requireAnyScope("report:read");
        List<Object> args = new ArrayList<>();
        String sql = """
                select i.*, t.code as term_code,
                       (select count(*) from asset_inventory_line l where l.inventory_id = i.id) as lines,
                       (select count(*) from asset_inventory_line l
                         where l.inventory_id = i.id and l.state <> 'PRESENT') as issues
                  from asset_inventory i join term t on t.id = i.term_id
                 where 1 = 1
                """;
        if (termId != null) {
            sql += " and i.term_id = ?";
            args.add(termId);
        }
        sql += " order by i.started_on desc limit 50";
        return jdbc.query(sql, (rs, row) -> new InventoryView(rs.getObject("id", UUID.class),
                rs.getString("term_code"), rs.getString("name"), rs.getString("status"),
                rs.getObject("started_on", LocalDate.class), rs.getObject("closed_on", LocalDate.class),
                rs.getLong("lines"), rs.getLong("issues")), args.toArray());
    }

    @Transactional
    public InventoryView recordLine(UUID inventoryId, LineCommand command) {
        scopeGuard.requireAnyScope("member:write");
        Map<String, Object> inventory = jdbc.queryForMap(
                "select * from asset_inventory where id = ?", inventoryId);
        if ("CLOSED".equals(inventory.get("status"))) {
            throw ApiException.conflict("ASSET_INVENTORY_CLOSED", "盘点已关闭，不能继续登记");
        }
        if (command.assetId() == null || command.state() == null
                || !List.of("PRESENT", "MISSING", "DAMAGED").contains(command.state())) {
            throw ApiException.badRequest("ASSET_INVENTORY_LINE_INVALID", "资产与盘点结果必填");
        }
        int updated = jdbc.update("""
                update asset_inventory_line
                   set state = ?, note = ?, checked_by = ?, checked_at = current_timestamp
                 where inventory_id = ? and asset_id = ?
                """, command.state(), command.note(), actorId(), inventoryId, command.assetId());
        if (updated == 0) {
            jdbc.update("""
                    insert into asset_inventory_line (id, inventory_id, asset_id, state, note,
                                                      checked_by, checked_at)
                    values (?, ?, ?, ?, ?, ?, current_timestamp)
                    """, UUID.randomUUID(), inventoryId, command.assetId(), command.state(),
                    command.note(), actorId());
        }
        if ("MISSING".equals(command.state())) {
            jdbc.update("update asset set status = 'RETIRED', updated_at = current_timestamp where id = ?",
                    command.assetId());
        }
        auditService.record("asset.inventory.line", "asset_inventory", inventoryId,
                null, Map.of("assetId", command.assetId().toString(), "state", command.state()), null);
        return inventories((UUID) inventory.get("term_id")).stream()
                .filter(i -> i.id().equals(inventoryId)).findFirst().orElseThrow();
    }

    @Transactional
    public InventoryView closeInventory(UUID inventoryId) {
        scopeGuard.requireAnyScope("member:write");
        Map<String, Object> inventory = jdbc.queryForMap(
                "select * from asset_inventory where id = ?", inventoryId);
        if ("CLOSED".equals(inventory.get("status"))) {
            throw ApiException.conflict("ASSET_INVENTORY_CLOSED", "盘点已关闭");
        }
        jdbc.update("update asset_inventory set status = 'CLOSED', closed_on = current_date where id = ?",
                inventoryId);
        auditService.record("asset.inventory.close", "asset_inventory", inventoryId, null,
                Map.of("status", "CLOSED"), null);
        return inventories((UUID) inventory.get("term_id")).stream()
                .filter(i -> i.id().equals(inventoryId)).findFirst().orElseThrow();
    }

    private AssetView view(java.sql.ResultSet rs) throws java.sql.SQLException {
        OffsetDateTime updated = rs.getObject("updated_at", OffsetDateTime.class);
        return new AssetView(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("category"), rs.getString("status"),
                rs.getObject("holder_person_id", UUID.class), rs.getString("holder_name"),
                rs.getObject("department_id", UUID.class), rs.getString("department_name"),
                rs.getObject("acquired_on", LocalDate.class), rs.getBigDecimal("asset_value"),
                rs.getString("note"), updated == null ? null : updated.toInstant());
    }

    private UUID actorId() {
        return currentUser.principal().personId();
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    public record AssetCommand(String code, String name, String category, String status,
                               UUID holderPersonId, UUID departmentId, LocalDate acquiredOn,
                               java.math.BigDecimal value, String note) {
    }

    public record TransferCommand(UUID holderPersonId, String status, String note) {
    }

    public record MaintenanceCommand(String kind, String note, LocalDate occurredOn) {
    }

    public record InventoryCommand(UUID termId, String name, LocalDate startedOn) {
    }

    public record LineCommand(UUID assetId, String state, String note) {
    }

    public record AssetView(UUID id, String code, String name, String category, String status,
                            UUID holderPersonId, String holderName, UUID departmentId,
                            String departmentName, LocalDate acquiredOn, java.math.BigDecimal value,
                            String note, java.time.Instant updatedAt) {
    }

    public record MaintenanceView(UUID id, UUID assetId, String kind, String note) {
    }

    public record InventoryView(UUID id, String termCode, String name, String status,
                                LocalDate startedOn, LocalDate closedOn, long lines, long issues) {
    }
}