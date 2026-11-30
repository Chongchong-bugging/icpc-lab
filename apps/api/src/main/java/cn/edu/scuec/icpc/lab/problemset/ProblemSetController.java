package cn.edu.scuec.icpc.lab.problemset;

import java.util.List;
import java.util.UUID;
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

/** 题单与训练资料（FR-08）。 */
@RestController
@RequestMapping("/api/v1/problem-sets")
public class ProblemSetController {

    private final ProblemSetService service;

    public ProblemSetController(ProblemSetService service) {
        this.service = service;
    }

    public record PublishBody(String reason) {}

    @GetMapping
    @PreAuthorize("hasAuthority('problem:read')")
    public List<ProblemSetService.SetView> list(@RequestParam(required = false) UUID termId) {
        return service.list(termId);
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAuthority('problem:read')")
    public List<ProblemSetService.SetView> mine() {
        return service.mine();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('problem:read')")
    public ProblemSetService.SetView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping("/{id}/versions")
    @PreAuthorize("hasAuthority('problem:read')")
    public List<ProblemSetService.VersionView> versions(@PathVariable UUID id) {
        return service.versions(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemSetService.SetView create(@RequestBody ProblemSetService.CreateCommand command) {
        return service.create(command);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemSetService.SetView update(
            @PathVariable UUID id, @RequestBody ProblemSetService.UpdateCommand command) {
        return service.update(id, command);
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemSetService.SetView publish(
            @PathVariable UUID id, @RequestBody(required = false) PublishBody body) {
        return service.publish(id, body == null ? null : body.reason());
    }

    @PostMapping("/{id}/assignments")
    @PreAuthorize("hasAuthority('problem:write')")
    public ProblemSetService.AssignmentView assign(
            @PathVariable UUID id, @RequestBody ProblemSetService.AssignCommand command) {
        return service.assign(id, command);
    }

    @DeleteMapping("/{id}/assignments/{assignmentId}")
    @PreAuthorize("hasAuthority('problem:write')")
    public void unassign(@PathVariable UUID id, @PathVariable UUID assignmentId) {
        service.unassign(id, assignmentId);
    }
}