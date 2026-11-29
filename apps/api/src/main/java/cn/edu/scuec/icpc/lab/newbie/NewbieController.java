package cn.edu.scuec.icpc.lab.newbie;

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

/** 新生培养（FR-15）。权限复用 plan:read / plan:write / plan:approve，不新增权限码。 */
@RestController
@RequestMapping("/api/v1")
public class NewbieController {

    private final NewbieService service;

    public NewbieController(NewbieService service) {
        this.service = service;
    }

    @GetMapping("/newbie-plans")
    @PreAuthorize("hasAuthority('plan:read')")
    public List<NewbieService.PlanView> plans(@RequestParam(required = false) UUID termId) {
        return service.list(termId);
    }

    @PostMapping("/newbie-plans")
    @PreAuthorize("hasAuthority('plan:write')")
    public NewbieService.PlanView create(@RequestBody NewbieService.CreateCommand command) {
        return service.create(command);
    }

    @GetMapping("/newbie-plans/{id}")
    @PreAuthorize("hasAuthority('plan:read')")
    public NewbieService.PlanView plan(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/newbie-plans/{id}/submit")
    @PreAuthorize("hasAuthority('plan:write')")
    public NewbieService.PlanView submit(@PathVariable UUID id) {
        return service.submit(id);
    }

    @PostMapping("/newbie-plans/{id}/approve")
    @PreAuthorize("hasAuthority('plan:approve')")
    public NewbieService.PlanView approve(@PathVariable UUID id, @RequestBody Decision command) {
        return service.approve(id, command.decision(), command.comment());
    }

    @GetMapping("/newbie-plans/{id}/sessions")
    @PreAuthorize("hasAuthority('plan:read')")
    public List<NewbieService.SessionView> sessions(@PathVariable UUID id) {
        return service.sessions(id);
    }

    @PostMapping("/newbie-plans/{id}/sessions")
    @PreAuthorize("hasAuthority('plan:write')")
    public NewbieService.SessionView addSession(@PathVariable UUID id,
                                                @RequestBody NewbieService.SessionCommand command) {
        return service.addSession(id, command);
    }

    @PutMapping("/newbie-sessions/{id}")
    @PreAuthorize("hasAuthority('plan:write')")
    public NewbieService.SessionView updateSession(@PathVariable UUID id,
                                                   @RequestBody NewbieService.SessionCommand command) {
        return service.updateSession(id, command);
    }

    @PostMapping("/newbie-sessions/{id}/attendance")
    @PreAuthorize("hasAuthority('plan:write')")
    public NewbieService.AttendanceView attendance(@PathVariable UUID id,
                                                   @RequestBody NewbieService.AttendanceCommand command) {
        return service.attendance(id, command);
    }

    @PostMapping("/newbie-sessions/{id}/attendance/self")
    @PreAuthorize("hasAuthority('plan:read')")
    public NewbieService.AttendanceView selfAttendance(@PathVariable UUID id) {
        return service.selfAttendance(id);
    }

    @PostMapping("/newbie-sessions/{id}/feedback")
    @PreAuthorize("hasAuthority('plan:read')")
    public NewbieService.FeedbackView feedback(@PathVariable UUID id, @RequestBody TextCommand command) {
        return service.feedback(id, command.content());
    }

    @PostMapping("/newbie-sessions/{id}/summary")
    @PreAuthorize("hasAuthority('plan:write')")
    public NewbieService.SummaryView summary(@PathVariable UUID id, @RequestBody TextCommand command) {
        return service.summary(id, command.content());
    }

    @GetMapping("/newbie-plans/{id}/stats")
    @PreAuthorize("hasAuthority('plan:read')")
    public NewbieService.StatsView stats(@PathVariable UUID id) {
        return service.stats(id);
    }

    public record Decision(String decision, String comment) {
    }

    public record TextCommand(String content) {
    }
}