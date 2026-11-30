package cn.edu.scuec.icpc.lab.mentorship;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 拔高/普及分组与双向师徒（FR-16）：分组、邀请、学生回应、协调确认与指导记录。 */
@RestController
@RequestMapping("/api/v1/mentorship")
public class MentorshipController {

    private final MentorshipService service;

    public MentorshipController(MentorshipService service) {
        this.service = service;
    }

    public record GroupRequest(UUID termId, String kind, String name, UUID mentorPersonId, Integer capacity,
                               String note, String reason) {
    }

    public record RequestCommand(UUID menteePersonId, String note) {
    }

    public record RespondRequest(String decision, String note) {
    }

    public record NoteRequest(String note) {
    }

    public record LogRequest(LocalDate occurredOn, String kind, String content) {
    }

    @GetMapping("/groups")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<MentorshipService.GroupView>> groups(@RequestParam(required = false) UUID termId,
                                                                    @RequestParam(required = false) String kind) {
        return ResponseEntity.ok(service.groups(termId, kind));
    }

    @PostMapping("/groups")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<MentorshipService.GroupView> createGroup(@RequestBody GroupRequest request) {
        return ResponseEntity.ok(service.createGroup(new MentorshipService.CreateGroupCommand(request.termId(),
                request.kind(), request.name(), request.mentorPersonId(), request.capacity(), request.note(),
                request.reason())));
    }

    @GetMapping("/assignments")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<MentorshipService.AssignmentView>> assignments(
            @RequestParam(required = false) UUID groupId) {
        return ResponseEntity.ok(service.assignments(groupId));
    }

    @PostMapping("/groups/{groupId}/assignments")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<MentorshipService.AssignmentView> request(@PathVariable UUID groupId,
                                                                    @RequestBody RequestCommand request) {
        return ResponseEntity.ok(service.request(groupId,
                new MentorshipService.RequestCommand(request.menteePersonId(), request.note())));
    }

    @PostMapping("/assignments/{id}/respond")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<MentorshipService.AssignmentView> respond(@PathVariable UUID id,
                                                                    @RequestBody RespondRequest request) {
        return ResponseEntity.ok(service.respond(id, request.decision(), request.note()));
    }

    @PostMapping("/assignments/{id}/confirm")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<MentorshipService.AssignmentView> confirm(@PathVariable UUID id,
                                                                    @RequestBody(required = false) NoteRequest request) {
        return ResponseEntity.ok(service.confirm(id, request == null ? null : request.note()));
    }

    @GetMapping("/assignments/{id}/logs")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<MentorshipService.LogView>> logs(@PathVariable UUID id) {
        return ResponseEntity.ok(service.logs(id));
    }

    @PostMapping("/assignments/{id}/logs")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<MentorshipService.LogView> addLog(@PathVariable UUID id, @RequestBody LogRequest request) {
        return ResponseEntity.ok(service.addLog(id,
                new MentorshipService.LogCommand(request.occurredOn(), request.kind(), request.content())));
    }
}