package cn.edu.scuec.icpc.lab.teamwork;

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

/** FR-20 团队分工/能力报告，FR-22 团队模拟赛（阵容、会议、复盘与检查清单）。 */
@RestController
@RequestMapping("/api/v1")
public class TeamWorkController {

    private final TeamWorkService service;

    public TeamWorkController(TeamWorkService service) {
        this.service = service;
    }

    @GetMapping("/teams/{teamId}/divisions")
    @PreAuthorize("hasAuthority('team:read')")
    public List<TeamWorkService.DivisionView> divisions(@PathVariable UUID teamId) {
        return service.divisions(teamId);
    }

    @PostMapping("/teams/{teamId}/divisions")
    @PreAuthorize("hasAuthority('team:manage')")
    public List<TeamWorkService.DivisionView> assignDivision(
            @PathVariable UUID teamId, @RequestBody TeamWorkService.DivisionCommand command) {
        return service.assignDivision(teamId, command);
    }

    @GetMapping("/teams/{teamId}/report")
    @PreAuthorize("hasAuthority('team:read')")
    public TeamWorkService.TeamReport report(@PathVariable UUID teamId) {
        return service.report(teamId);
    }

    @GetMapping("/team-mock-sessions")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<TeamWorkService.MockView> mocks(
            @RequestParam(required = false) UUID termId, @RequestParam(required = false) UUID teamId) {
        return service.mocks(termId, teamId);
    }

    @PostMapping("/team-mock-sessions")
    @PreAuthorize("hasAuthority('contest:write')")
    public TeamWorkService.MockView createMock(@RequestBody TeamWorkService.MockCommand command) {
        return service.createMock(command);
    }

    @PutMapping("/team-mock-sessions/{id}/notes")
    @PreAuthorize("hasAuthority('contest:write')")
    public TeamWorkService.MockView updateNotes(
            @PathVariable UUID id, @RequestBody TeamWorkService.MockNotesCommand command) {
        return service.updateNotes(id, command);
    }
}