package cn.edu.scuec.icpc.lab.review;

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

/** 月度/学期考核（FR-14）：规则版本、考核运行与确认。 */
@RestController
@RequestMapping("/api/v1/assessment")
public class AssessmentController {

    private final AssessmentService service;

    public AssessmentController(AssessmentService service) {
        this.service = service;
    }

    public record RuleRequest(UUID termId, String name, String ruleJson, boolean newVersion, String reason) {
    }

    public record ReasonRequest(String reason) {
    }

    public record NoteRequest(String note) {
    }

    @GetMapping("/rules")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<AssessmentService.RuleView>> rules(@RequestParam(required = false) UUID termId) {
        return ResponseEntity.ok(service.rules(termId));
    }

    @PostMapping("/rules")
    @PreAuthorize("hasAuthority('member:write')")
    public ResponseEntity<AssessmentService.RuleView> createRule(@RequestBody RuleRequest request) {
        return ResponseEntity.ok(service.createRule(new AssessmentService.CreateRuleCommand(request.termId(),
                request.name(), request.ruleJson(), request.newVersion(), request.reason())));
    }

    @PostMapping("/rules/{id}/publish")
    @PreAuthorize("hasAuthority('member:write')")
    public ResponseEntity<AssessmentService.RuleView> publish(@PathVariable UUID id,
                                                              @RequestBody(required = false) ReasonRequest request) {
        return ResponseEntity.ok(service.publishRule(id, request == null ? null : request.reason()));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<List<AssessmentService.RunView>> runs(@RequestParam(required = false) UUID semesterId) {
        return ResponseEntity.ok(service.runs(semesterId));
    }

    @GetMapping("/runs/{id}")
    @PreAuthorize("hasAuthority('member:read')")
    public ResponseEntity<AssessmentService.RunDetail> run(@PathVariable UUID id) {
        return ResponseEntity.ok(service.run(id));
    }

    @PostMapping("/runs")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<AssessmentService.RunDetail> generate(@RequestParam UUID ruleId,
                                                                @RequestParam UUID semesterId,
                                                                @RequestParam(required = false) String periodType,
                                                                @RequestParam(required = false) LocalDate start,
                                                                @RequestParam(required = false) LocalDate end,
                                                                @RequestBody(required = false) NoteRequest request) {
        return ResponseEntity.ok(service.generate(ruleId, semesterId, periodType, start, end,
                request == null ? null : request.note()));
    }

    @PostMapping("/runs/{id}/confirm")
    @PreAuthorize("hasAuthority('member:write')")
    public ResponseEntity<AssessmentService.RunDetail> confirm(@PathVariable UUID id,
                                                               @RequestBody(required = false) NoteRequest request) {
        return ResponseEntity.ok(service.confirm(id, request == null ? null : request.note()));
    }
}