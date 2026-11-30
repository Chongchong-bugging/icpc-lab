package cn.edu.scuec.icpc.lab.problem;

import cn.edu.scuec.icpc.lab.common.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * 题目接口（FR-06）。读 problem:read，写 problem:write（权限矩阵 §3）。
 */
@RestController
@RequestMapping("/api/v1/problems")
public class ProblemController {

    private final ProblemService problemService;

    public ProblemController(ProblemService problemService) {
        this.problemService = problemService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('problem:read')")
    public PageResponse<ProblemService.ProblemView> list(
            @RequestParam(required = false) String source,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID tagId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return problemService.list(source, categoryId, tagId, keyword, active, page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('problem:read')")
    public ProblemService.ProblemView get(@PathVariable UUID id) {
        return problemService.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemService.ProblemView create(@RequestBody ProblemService.SaveCommand command) {
        return problemService.create(command);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemService.ProblemView update(@PathVariable UUID id,
                                             @RequestBody ProblemService.SaveCommand command) {
        return problemService.update(id, command);
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemService.ProblemView deactivate(@PathVariable UUID id,
                                                 @RequestBody(required = false) DeactivateRequest request) {
        return problemService.deactivate(id, request == null ? null : request.reason());
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemService.ProblemView submit(@PathVariable UUID id) {
        return problemService.submit(id);
    }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemService.ProblemView review(@PathVariable UUID id,
                                                 @RequestBody ProblemService.ReviewCommand command) {
        return problemService.review(id, command);
    }

    @GetMapping("/{id}/versions")
    @PreAuthorize("hasAuthority('problem:read')")
    public java.util.List<ProblemService.VersionView> versions(@PathVariable UUID id) {
        return problemService.versions(id);
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('problem:read')")
    public PageResponse<ProblemService.ProblemView> search(
            @RequestParam(required = false) java.util.List<UUID> categoryIds,
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) Boolean hasSolution,
            @RequestParam(required = false) Boolean completed,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) UUID personId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return problemService.search(categoryIds, difficulty, source, hasSolution, completed, keyword, active,
                personId, page, size);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('problem:read')")
    public ProblemService.StatsView stats(
            @RequestParam(required = false) UUID termId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID personId) {
        return problemService.stats(termId, categoryId, personId);
    }

    @GetMapping("/stats/persons")
    @PreAuthorize("hasAuthority('problem:read')")
    public java.util.List<ProblemService.PersonStat> personStats(
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID termId) {
        if (categoryId == null) {
            throw cn.edu.scuec.icpc.lab.common.ApiException.badRequest("STATS_CATEGORY_REQUIRED",
                    "人员统计必须指定算法分类");
        }
        return problemService.personStats(categoryId, termId);
    }

    @GetMapping("/views")
    @PreAuthorize("hasAuthority('problem:read')")
    public java.util.List<ProblemService.SavedView> views() {
        return problemService.savedViews();
    }

    @PostMapping("/views")
    @PreAuthorize("hasAuthority('problem:read')")
    public ProblemService.SavedView saveView(@RequestBody ProblemService.SaveViewCommand command) {
        return problemService.saveView(command);
    }

    @DeleteMapping("/views/{id}")
    @PreAuthorize("hasAuthority('problem:read')")
    public org.springframework.http.ResponseEntity<Void> deleteView(@PathVariable UUID id) {
        problemService.deleteView(id);
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/export.csv", produces = "text/csv; charset=utf-8")
    @PreAuthorize("hasAuthority('problem:read')")
    public org.springframework.http.ResponseEntity<String> export(
            @RequestParam(required = false) java.util.List<UUID> categoryIds,
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) Boolean hasSolution,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean active) {
        String csv = problemService.exportCsv(categoryIds, difficulty, source, hasSolution, keyword, active);
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"problems.csv\"")
                .header("X-Exported-Rows", String.valueOf(csv.lines().count() - 1))
                .body(csv);
    }

    public record DeactivateRequest(String reason) {
    }
}