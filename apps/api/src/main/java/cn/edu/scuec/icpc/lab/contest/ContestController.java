package cn.edu.scuec.icpc.lab.contest;

import cn.edu.scuec.icpc.lab.common.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 竞赛与报名接口（WP-P0-22 / FR-23/24/26 / AT-08）。
 * 每个路由显式声明权限点（TECH-10）；数据范围过滤在 Service 的 SQL 内完成（TECH-11）。
 */
@RestController
@RequestMapping("/api/v1")
public class ContestController {

    private final ContestService contestService;

    public ContestController(ContestService contestService) {
        this.contestService = contestService;
    }

    @GetMapping("/contest-types")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<ContestService.ContestTypeView> types() {
        return contestService.types();
    }

    @GetMapping("/contests")
    @PreAuthorize("hasAuthority('contest:read')")
    public PageResponse<ContestService.ContestView> list(
            @RequestParam(required = false) UUID termId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return contestService.list(termId, status, page, size);
    }

    @GetMapping("/contest-seasons/{termId}")
    @PreAuthorize("hasAuthority('contest:read')")
    public ContestService.SeasonView season(@PathVariable UUID termId) {
        return contestService.season(termId);
    }

    @GetMapping("/contests/{id}")
    @PreAuthorize("hasAuthority('contest:read')")
    public ContestService.ContestView get(@PathVariable UUID id) {
        return contestService.get(id);
    }

    @PostMapping("/contests")
    @PreAuthorize("hasAuthority('contest:write')")
    public ContestService.ContestView create(@RequestBody ContestService.CreateCommand command) {
        return contestService.create(command);
    }

    @PutMapping("/contests/{id}")
    @PreAuthorize("hasAuthority('contest:write')")
    public ContestService.ContestView update(@PathVariable UUID id,
                                             @RequestBody ContestService.UpdateCommand command) {
        return contestService.update(id, command);
    }

    @PostMapping("/contests/{id}/registrations")
    @PreAuthorize("hasAuthority('registration:create')")
    public ContestService.RegistrationView register(@PathVariable UUID id,
                                                    @RequestBody ContestService.RegisterCommand command) {
        return contestService.register(id, command);
    }

    @GetMapping("/registrations/{id}")
    @PreAuthorize("hasAuthority('registration:create')")
    public ContestService.RegistrationView registration(@PathVariable UUID id) {
        return contestService.detail(id);
    }

    @GetMapping("/registrations/mine")
    @PreAuthorize("hasAuthority('registration:create')")
    public PageResponse<ContestService.RegistrationView> mine(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return contestService.mine(page, size);
    }

    @GetMapping("/contests/{id}/registrations")
    @PreAuthorize("hasAuthority('registration:review')")
    public PageResponse<ContestService.RegistrationView> registrations(
            @PathVariable UUID id,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return contestService.listRegistrations(id, status, page, size);
    }

    @PostMapping("/registrations/{id}/review")
    @PreAuthorize("hasAuthority('registration:review')")
    public ContestService.RegistrationView review(@PathVariable UUID id,
                                                  @RequestBody ContestService.ReviewCommand command) {
        return contestService.review(id, command);
    }

    @PostMapping("/registrations/{id}/external-confirm")
    @PreAuthorize("hasAuthority('registration:review')")
    public ContestService.RegistrationView externalConfirm(
            @PathVariable UUID id,
            @RequestBody ContestService.ExternalConfirmCommand command) {
        return contestService.externalConfirm(id, command);
    }

    @PostMapping("/registrations/{id}/withdraw")
    @PreAuthorize("hasAuthority('registration:create')")
    public ContestService.RegistrationView withdraw(@PathVariable UUID id,
                                                    @RequestBody(required = false) WithdrawCommand command) {
        return contestService.withdraw(id, command == null ? null : command.reason());
    }

    @PostMapping("/registrations/{id}/supplement")
    @PreAuthorize("hasAuthority('registration:create')")
    public ContestService.RegistrationView supplement(@PathVariable UUID id,
                                                     @RequestBody ContestService.SupplementCommand command) {
        return contestService.supplement(id, command);
    }

    @GetMapping("/registrations/{id}/revisions")
    @PreAuthorize("hasAuthority('registration:create')")
    public List<ContestService.RevisionView> revisions(@PathVariable UUID id) {
        return contestService.revisions(id);
    }
    @GetMapping("/registrations/{id}/members")
    @PreAuthorize("hasAuthority('registration:create')")
    public List<ContestService.SnapshotMember> members(@PathVariable UUID id) {
        return contestService.snapshot(id);
    }

    @GetMapping("/contests/{id}/registration-stats")
    @PreAuthorize("hasAuthority('registration:review')")
    public ContestService.RegistrationStats stats(@PathVariable UUID id) {
        return contestService.stats(id);
    }

    public record WithdrawCommand(String reason) {
    }
}