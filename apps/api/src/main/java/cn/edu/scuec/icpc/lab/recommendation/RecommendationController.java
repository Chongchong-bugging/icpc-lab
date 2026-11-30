package cn.edu.scuec.icpc.lab.recommendation;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** FR-36 训练题推荐（薄弱项 + 完成情况 + 人工调整）。 */
@RestController
@RequestMapping("/api/v1/recommendations")
public class RecommendationController {

    private final RecommendationService service;

    public RecommendationController(RecommendationService service) {
        this.service = service;
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('profile:read:self')")
    public RecommendationService.RecommendationView mine(@RequestParam(defaultValue = "10") int limit) {
        return service.recommendMine(limit);
    }

    @GetMapping("/persons/{personId}")
    @PreAuthorize("hasAuthority('report:read')")
    public RecommendationService.RecommendationView recommend(@PathVariable UUID personId,
                                                              @RequestParam(defaultValue = "10") int limit) {
        return service.recommend(personId, limit);
    }

    @PostMapping("/adjustments")
    @PreAuthorize("hasAuthority('problem:write')")
    public Map<String, Object> adjust(@RequestBody RecommendationService.AdjustCommand command) {
        return service.adjust(command);
    }

    @GetMapping("/me/adjustments")
    @PreAuthorize("hasAuthority('profile:read:self')")
    public List<Map<String, Object>> myAdjustments() {
        return service.adjustments(service.actor());
    }

    @GetMapping("/persons/{personId}/adjustments")
    @PreAuthorize("hasAuthority('problem:write')")
    public List<Map<String, Object>> adjustments(@PathVariable UUID personId) {
        return service.adjustments(personId);
    }
}