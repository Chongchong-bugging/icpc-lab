package cn.edu.scuec.icpc.lab.season;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** P1-3 赛季排序、赛站名额与备战（FR-25 补正在 ContestController，此处覆盖 FR-27/FR-28）。 */
@RestController
@RequestMapping("/api/v1")
public class SeasonController {

    private final SeasonService seasonService;

    public SeasonController(SeasonService seasonService) {
        this.seasonService = seasonService;
    }

    @GetMapping("/season-rankings")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<SeasonService.RankingView> rankings(@RequestParam UUID termId) {
        return seasonService.rankings(termId);
    }

    @PostMapping("/season-rankings")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.RankingView createRanking(@RequestBody SeasonService.RankingCommand command) {
        return seasonService.createRanking(command);
    }

    @GetMapping("/season-rankings/{id}")
    @PreAuthorize("hasAuthority('contest:read')")
    public SeasonService.RankingView ranking(@PathVariable UUID id) {
        return seasonService.getRanking(id);
    }

    @PostMapping("/season-rankings/{id}/entries")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.RankingView addEntry(@PathVariable UUID id,
                                              @RequestBody SeasonService.EntryCommand command) {
        return seasonService.addEntry(id, command);
    }

    @PostMapping("/season-rankings/{id}/confirm")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.RankingView confirmRanking(@PathVariable UUID id,
                                                    @RequestBody(required = false) ReasonBody body) {
        return seasonService.confirmRanking(id, body == null ? null : body.reason());
    }

    public record ReasonBody(String reason) {
    }

    @GetMapping("/station-quotas")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<SeasonService.QuotaView> quotas(@RequestParam UUID termId) {
        return seasonService.quotas(termId);
    }

    @PostMapping("/station-quotas")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.QuotaView setQuota(@RequestBody SeasonService.QuotaCommand command) {
        return seasonService.setQuota(command);
    }

    @PostMapping("/station-quotas/allocate")
    @PreAuthorize("hasAuthority('contest:write')")
    public Map<String, Object> allocate(@RequestBody AllocateBody body) {
        return seasonService.allocate(body.termId(), body.station(), body.teamIds());
    }

    public record AllocateBody(UUID termId, String station, List<UUID> teamIds) {
    }

    @GetMapping("/season-preparations")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<SeasonService.PreparationView> preparations(@RequestParam UUID termId,
                                                            @RequestParam(required = false) UUID teamId) {
        return seasonService.preparations(termId, teamId);
    }

    @PutMapping("/season-preparations/{id}")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.PreparationView updatePreparation(@PathVariable UUID id,
                                                           @RequestBody StatusBody body) {
        return seasonService.updatePreparation(id, body.status(), body.note());
    }

    public record StatusBody(String status, String note) {
    }

    @GetMapping("/team-mocks")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<SeasonService.MockView> mocks(@RequestParam UUID termId,
                                              @RequestParam(required = false) UUID teamId) {
        return seasonService.mocks(termId, teamId);
    }

    @PostMapping("/team-mocks")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.MockView addMock(@RequestBody SeasonService.MockCommand command) {
        return seasonService.addMock(command);
    }

    @GetMapping("/station-materials")
    @PreAuthorize("hasAuthority('contest:read')")
    public List<SeasonService.MaterialView> materials(@RequestParam UUID termId,
                                                      @RequestParam(required = false) String station) {
        return seasonService.materials(termId, station);
    }

    @PostMapping("/station-materials")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.MaterialView addMaterial(@RequestBody SeasonService.MaterialCommand command) {
        return seasonService.addMaterial(command);
    }

    @PostMapping("/season-summaries")
    @PreAuthorize("hasAuthority('contest:write')")
    public SeasonService.SummaryView saveSummary(@RequestBody SeasonService.SummaryCommand command) {
        return seasonService.upsertSummary(command);
    }
}