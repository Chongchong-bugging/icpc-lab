package cn.edu.scuec.icpc.lab.team;

import cn.edu.scuec.icpc.lab.common.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * 队伍接口（WP-P0-19 / FR-19 / AT-06）：组队 → 提交 → 审批确认 → 公示；阵容区间留史。
 */
@RestController
@RequestMapping("/api/v1/teams")
public class TeamController {

    private final TeamService teamService;

    public TeamController(TeamService teamService) {
        this.teamService = teamService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('team:read')")
    public PageResponse<TeamService.TeamView> list(
            @RequestParam(required = false) UUID termId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return teamService.list(termId, status, page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('team:read')")
    public TeamService.TeamView get(@PathVariable UUID id) {
        return teamService.get(id);
    }

    @GetMapping("/{id}/members")
    @PreAuthorize("hasAuthority('team:read')")
    public List<TeamService.MemberView> members(@PathVariable UUID id) {
        return teamService.members(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('team:create')")
    public TeamService.TeamView create(@RequestBody TeamService.CreateCommand command) {
        return teamService.create(command);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('team:manage')")
    public TeamService.TeamView update(@PathVariable UUID id, @RequestBody TeamService.UpdateCommand command) {
        return teamService.update(id, command);
    }

    @PostMapping("/{id}/members")
    @PreAuthorize("hasAuthority('team:manage')")
    public TeamService.TeamView addMember(@PathVariable UUID id, @RequestBody TeamService.MemberCommand command) {
        return teamService.addMember(id, command);
    }

    @DeleteMapping("/{id}/members/{personId}")
    @PreAuthorize("hasAuthority('team:manage')")
    public TeamService.TeamView removeMember(@PathVariable UUID id, @PathVariable UUID personId,
                                             @RequestBody(required = false) ReasonRequest request) {
        return teamService.removeMember(id, personId, request == null ? null : request.reason());
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('team:create')")
    public TeamService.TeamView submit(@PathVariable UUID id,
                                       @RequestBody(required = false) ReasonRequest request) {
        return teamService.submit(id, request == null ? null : request.reason());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('team:approve')")
    public TeamService.TeamView approve(@PathVariable UUID id, @RequestBody DecisionRequest request) {
        return teamService.approve(id, request.decision(), request.comment());
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('team:approve')")
    public TeamService.TeamView publish(@PathVariable UUID id,
                                        @RequestBody(required = false) ReasonRequest request) {
        return teamService.publish(id, request == null ? null : request.reason());
    }

    public record ReasonRequest(String reason) {
    }

    public record DecisionRequest(String decision, String comment) {
    }
}