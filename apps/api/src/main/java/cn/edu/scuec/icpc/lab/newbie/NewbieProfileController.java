package cn.edu.scuec.icpc.lab.newbie;

import java.math.BigDecimal;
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

/** 新生综合评价、内部选拔、潜力档案与非竞赛发展记录（FR-16 / FR-17）。 */
@RestController
@RequestMapping("/api/v1")
public class NewbieProfileController {

    private final NewbieProfileService service;

    public NewbieProfileController(NewbieProfileService service) {
        this.service = service;
    }

    public record EvaluateRequest(UUID termId, String potentialLevel, String comment, String department) {
    }

    public record SelectionRequest(UUID termId, String name, LocalDate heldOn, String note) {
    }

    public record EntryRequest(UUID personId, Integer rankNo, BigDecimal score, String note) {
    }

    public record ConfirmRequest(boolean applyRecommended, String note) {
    }

    public record DevelopmentRequest(UUID termId, String department, String category, String content,
                                     LocalDate recordDate) {
    }

    @GetMapping("/newbie-evaluations")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<NewbieProfileService.EvaluationView>> evaluations(@RequestParam UUID personId,
                                                                                 @RequestParam(required = false) UUID termId) {
        return ResponseEntity.ok(service.evaluations(personId, termId));
    }

    @PostMapping("/newbies/{personId}/evaluations")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<NewbieProfileService.EvaluationView> evaluate(@PathVariable UUID personId,
                                                                        @RequestBody EvaluateRequest request) {
        return ResponseEntity.ok(service.evaluate(personId, new NewbieProfileService.EvaluateCommand(
                request.termId(), request.potentialLevel(), request.comment(), request.department())));
    }

    @GetMapping("/newbies/{personId}/potential")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<NewbieProfileService.PotentialView> potential(@PathVariable UUID personId,
                                                                        @RequestParam UUID termId) {
        return ResponseEntity.ok(service.potential(personId, termId));
    }

    @GetMapping("/newbie-selections")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<NewbieProfileService.SelectionView>> selections(
            @RequestParam(required = false) UUID termId) {
        return ResponseEntity.ok(service.selections(termId));
    }

    @PostMapping("/newbie-selections")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<NewbieProfileService.SelectionView> createSelection(@RequestBody SelectionRequest request) {
        return ResponseEntity.ok(service.createSelection(new NewbieProfileService.CreateSelectionCommand(
                request.termId(), request.name(), request.heldOn(), request.note())));
    }

    @PostMapping("/newbie-selections/{id}/entries")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<NewbieProfileService.SelectionView> addEntry(@PathVariable UUID id,
                                                                       @RequestBody EntryRequest request) {
        return ResponseEntity.ok(service.addEntry(id, new NewbieProfileService.EntryCommand(request.personId(),
                request.rankNo(), request.score(), request.note())));
    }

    @PostMapping("/newbie-selections/{id}/confirm")
    @PreAuthorize("hasAuthority('member:write')")
    public ResponseEntity<NewbieProfileService.SelectionView> confirm(@PathVariable UUID id,
                                                                      @RequestBody ConfirmRequest request) {
        return ResponseEntity.ok(service.confirmSelection(id, request.applyRecommended(), request.note()));
    }

    @GetMapping("/newbies/{personId}/developments")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<NewbieProfileService.DevelopmentView>> developments(@PathVariable UUID personId,
                                                                                   @RequestParam(required = false) UUID termId) {
        return ResponseEntity.ok(service.developments(personId, termId));
    }

    @PostMapping("/newbies/{personId}/developments")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<NewbieProfileService.DevelopmentView> addDevelopment(@PathVariable UUID personId,
                                                                               @RequestBody DevelopmentRequest request) {
        return ResponseEntity.ok(service.addDevelopment(personId, new NewbieProfileService.DevelopmentCommand(
                request.termId(), request.department(), request.category(), request.content(),
                request.recordDate())));
    }
}