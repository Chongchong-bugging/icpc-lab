package cn.edu.scuec.icpc.lab.governance;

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

/** FR-34 会议纪要与换届选举。 */
@RestController
@RequestMapping("/api/v1/governance")
public class GovernanceController {

    private final GovernanceService service;

    public GovernanceController(GovernanceService service) {
        this.service = service;
    }

    @GetMapping("/meetings")
    @PreAuthorize("hasAuthority('report:read')")
    public List<GovernanceService.MeetingView> meetings(@RequestParam(required = false) UUID termId) {
        return service.meetings(termId);
    }

    @PostMapping("/meetings")
    @PreAuthorize("hasAuthority('member:write')")
    public GovernanceService.MeetingView createMeeting(
            @RequestBody GovernanceService.MeetingCommand command) {
        return service.createMeeting(command);
    }

    @GetMapping("/elections")
    @PreAuthorize("hasAuthority('report:read')")
    public List<GovernanceService.ElectionView> elections(@RequestParam(required = false) UUID termId) {
        return service.elections(termId);
    }

    @PostMapping("/elections")
    @PreAuthorize("hasAuthority('member:write')")
    public GovernanceService.ElectionView createElection(
            @RequestBody GovernanceService.ElectionCommand command) {
        return service.createElection(command);
    }

    @PostMapping("/elections/{id}/publish")
    @PreAuthorize("hasAuthority('member:write')")
    public GovernanceService.ElectionView publish(@PathVariable UUID id) {
        return service.publish(id);
    }

    @GetMapping("/elections/{id}/candidates")
    @PreAuthorize("hasAuthority('report:read')")
    public List<GovernanceService.CandidateView> candidates(@PathVariable UUID id) {
        return service.candidates(id);
    }

    @PostMapping("/elections/{id}/candidates")
    @PreAuthorize("hasAuthority('member:write')")
    public List<GovernanceService.CandidateView> addCandidate(
            @PathVariable UUID id, @RequestBody GovernanceService.CandidateCommand command) {
        return service.addCandidate(id, command);
    }

    @PostMapping("/elections/{id}/ballots")
    @PreAuthorize("hasAuthority('member:read')")
    public GovernanceService.CandidateView vote(@PathVariable UUID id,
                                                @RequestBody GovernanceService.VoteCommand command) {
        return service.vote(id, command);
    }

    @PostMapping("/elections/{id}/close")
    @PreAuthorize("hasAuthority('member:write')")
    public GovernanceService.ElectionView close(@PathVariable UUID id) {
        return service.close(id);
    }

    @GetMapping("/elections/{id}/results")
    @PreAuthorize("hasAuthority('report:read')")
    public List<GovernanceService.ResultView> results(@PathVariable UUID id) {
        return service.results(id);
    }
}