package cn.edu.scuec.icpc.lab.contest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 校赛/赛事成绩、奖项与修订（WP-P0-21；FR-23；DOM-14/34）。 */
@RestController
@RequestMapping("/api/v1/contests/{contestId}/results")
public class ContestResultController {

    private final ContestResultService resultService;

    public ContestResultController(ContestResultService resultService) {
        this.resultService = resultService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('contest:read')")
    public List<ContestResultService.ResultView> list(@PathVariable UUID contestId) {
        return resultService.list(contestId);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('result:write')")
    public ContestResultService.ResultView entry(@PathVariable UUID contestId,
                                                 @Valid @RequestBody ContestResultService.EntryCommand command) {
        return resultService.entry(contestId, command);
    }

    @PostMapping("/import")
    @PreAuthorize("hasAuthority('result:write')")
    public ContestResultService.ImportResult importResults(@PathVariable UUID contestId,
                                                           @Valid @RequestBody ImportCommand command) {
        return resultService.importRows(contestId, command.rows());
    }

    @PostMapping("/publish")
    @PreAuthorize("hasAuthority('result:verify')")
    public ContestResultService.PublishView publish(@PathVariable UUID contestId) {
        return resultService.publish(contestId);
    }

    @GetMapping("/awards")
    @PreAuthorize("hasAuthority('contest:read')")
    public ContestResultService.AwardSummary awards(@PathVariable UUID contestId) {
        return resultService.awards(contestId);
    }

    @GetMapping("/{resultId}/revisions")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<ContestResultService.RevisionView> revisions(@PathVariable UUID contestId,
                                                             @PathVariable UUID resultId) {
        return resultService.revisions(resultId);
    }

    public record ImportCommand(@NotEmpty List<ContestResultService.EntryCommand> rows) {
    }
}