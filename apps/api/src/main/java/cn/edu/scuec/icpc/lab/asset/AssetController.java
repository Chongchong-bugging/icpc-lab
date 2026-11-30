package cn.edu.scuec.icpc.lab.asset;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** FR-32 资产台账与盘点。 */
@RestController
@RequestMapping("/api/v1/assets")
public class AssetController {

    private final AssetService service;

    public AssetController(AssetService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('report:read')")
    public List<AssetService.AssetView> list(@RequestParam(required = false) String status,
                                             @RequestParam(required = false) String keyword) {
        return service.list(status, keyword);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('report:read')")
    public AssetService.AssetView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('member:write')")
    public AssetService.AssetView create(@RequestBody AssetService.AssetCommand command) {
        return service.create(command);
    }

    @PostMapping("/{id}/transfer")
    @PreAuthorize("hasAuthority('member:write')")
    public AssetService.AssetView transfer(@PathVariable UUID id,
                                           @RequestBody AssetService.TransferCommand command) {
        return service.transfer(id, command);
    }

    @GetMapping("/{id}/maintenance")
    @PreAuthorize("hasAuthority('report:read')")
    public List<AssetService.MaintenanceView> maintenance(@PathVariable UUID id) {
        return service.maintenance(id);
    }

    @PostMapping("/{id}/maintenance")
    @PreAuthorize("hasAuthority('member:write')")
    public AssetService.MaintenanceView maintain(@PathVariable UUID id,
                                                 @RequestBody AssetService.MaintenanceCommand command) {
        return service.maintain(id, command);
    }

    @GetMapping("/inventories")
    @PreAuthorize("hasAuthority('report:read')")
    public List<AssetService.InventoryView> inventories(@RequestParam(required = false) UUID termId) {
        return service.inventories(termId);
    }

    @PostMapping("/inventories")
    @PreAuthorize("hasAuthority('member:write')")
    public AssetService.InventoryView openInventory(@RequestBody AssetService.InventoryCommand command) {
        return service.openInventory(command);
    }

    @PostMapping("/inventories/{id}/lines")
    @PreAuthorize("hasAuthority('member:write')")
    public AssetService.InventoryView recordLine(@PathVariable UUID id,
                                                 @RequestBody AssetService.LineCommand command) {
        return service.recordLine(id, command);
    }

    @PostMapping("/inventories/{id}/close")
    @PreAuthorize("hasAuthority('member:write')")
    public AssetService.InventoryView close(@PathVariable UUID id) {
        return service.closeInventory(id);
    }
}