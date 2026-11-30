package cn.edu.scuec.icpc.lab.finance;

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

/** FR-31 财务账簿、凭证、报销与共同审批、财务公示。 */
@RestController
@RequestMapping("/api/v1/finance")
public class FinanceController {

    private final FinanceService service;

    public FinanceController(FinanceService service) {
        this.service = service;
    }

    @GetMapping("/entries")
    @PreAuthorize("hasAuthority('report:read')")
    public List<FinanceService.EntryView> entries(@RequestParam(required = false) UUID termId,
                                                  @RequestParam(required = false) String status) {
        return service.entries(termId, status);
    }

    @GetMapping("/entries/{id}")
    @PreAuthorize("hasAuthority('report:read')")
    public FinanceService.EntryView entry(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping("/entries/{id}/approvals")
    @PreAuthorize("hasAuthority('report:read')")
    public List<FinanceService.ApprovalView> approvals(@PathVariable UUID id) {
        return service.approvals(id);
    }

    @PostMapping("/entries")
    @PreAuthorize("hasAuthority('profile:read:self')")
    public FinanceService.EntryView create(@RequestBody FinanceService.CreateCommand command) {
        return service.create(command);
    }

    @PostMapping("/entries/{id}/submit")
    @PreAuthorize("hasAuthority('profile:read:self')")
    public FinanceService.EntryView submit(@PathVariable UUID id) {
        return service.submit(id);
    }

    @PostMapping("/entries/{id}/decision")
    @PreAuthorize("hasAuthority('report:read')")
    public FinanceService.EntryView decide(@PathVariable UUID id,
                                           @RequestBody FinanceService.DecideCommand command) {
        return service.decide(id, command);
    }

    @GetMapping("/disclosures")
    @PreAuthorize("hasAuthority('report:read')")
    public List<FinanceService.DisclosureView> disclosures(@RequestParam(required = false) UUID termId) {
        return service.disclosures(termId);
    }

    @PostMapping("/disclosures")
    @PreAuthorize("hasAuthority('member:write')")
    public FinanceService.DisclosureView disclose(@RequestBody FinanceService.DisclosureCommand command) {
        return service.disclose(command);
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('report:read')")
    public FinanceService.SummaryView summary(@RequestParam(required = false) UUID termId) {
        return service.summary(termId);
    }
}