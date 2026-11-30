package cn.edu.scuec.icpc.lab.activity;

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

/** FR-33 对外活动与校方批准登记。 */
@RestController
@RequestMapping("/api/v1/activities")
public class ActivityController {

    private final ActivityService service;

    public ActivityController(ActivityService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('report:read')")
    public List<ActivityService.ActivityView> list(@RequestParam(required = false) UUID termId,
                                                   @RequestParam(required = false) String status) {
        return service.list(termId, status);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('report:read')")
    public ActivityService.ActivityView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('member:write')")
    public ActivityService.ActivityView create(@RequestBody ActivityService.ActivityCommand command) {
        return service.create(command);
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('member:write')")
    public ActivityService.ActivityView submit(@PathVariable UUID id) {
        return service.submit(id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('member:write')")
    public ActivityService.ActivityView approve(@PathVariable UUID id,
                                                @RequestBody ActivityService.ApproveCommand command) {
        return service.approve(id, command);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('member:write')")
    public ActivityService.ActivityView reject(@PathVariable UUID id,
                                               @RequestBody ReasonBody body) {
        return service.reject(id, body.reason());
    }

    @PostMapping("/{id}/finish")
    @PreAuthorize("hasAuthority('member:write')")
    public ActivityService.ActivityView finish(@PathVariable UUID id,
                                               @RequestBody ActivityService.FinishCommand command) {
        return service.finish(id, command);
    }

    public record ReasonBody(String reason) {
    }
}