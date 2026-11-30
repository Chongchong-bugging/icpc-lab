package cn.edu.scuec.icpc.lab.ability;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 个人能力测评（FR-13）：本人查看自己的报告；导师/部长按 member:assess 查看他人并维护测评。 */
@RestController
@RequestMapping("/api/v1/ability")
public class AbilityController {

    private final AbilityService service;

    public AbilityController(AbilityService service) {
        this.service = service;
    }

    public record AssessRequest(LocalDate periodStart, LocalDate periodEnd, String method, String note) {
    }

    public record ManualScoreRequest(BigDecimal score, String evidence) {
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('profile:read:self')")
    public ResponseEntity<AbilityService.AbilityReport> mine(@RequestParam(required = false) UUID termId) {
        return ResponseEntity.ok(service.mine(termId));
    }

    @GetMapping("/persons/{personId}")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<AbilityService.AbilityReport> person(@PathVariable UUID personId, @RequestParam(required = false) UUID termId) {
        return ResponseEntity.ok(service.report(personId, termId));
    }

    @PostMapping("/assessments")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<AbilityService.AbilityReport> assess(@RequestParam UUID personId,
                                                               @RequestParam(required = false) UUID termId,
                                                               @RequestBody AssessRequest request) {
        return ResponseEntity.ok(service.assess(personId, termId,
                new AbilityService.AssessCommand(request.periodStart(), request.periodEnd(), request.method(),
                        request.note())));
    }

    @PutMapping("/assessments/{id}/scores/{dimensionId}")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<AbilityService.ScoreView> manualScore(@PathVariable UUID id,
                                                                @PathVariable UUID dimensionId,
                                                                @RequestBody ManualScoreRequest request) {
        return ResponseEntity.ok(service.manualScore(id, dimensionId,
                new AbilityService.ManualCommand(request.score(), request.evidence())));
    }

    @PostMapping("/assessments/{id}/confirm")
    @PreAuthorize("hasAuthority('member:assess')")
    public ResponseEntity<AbilityService.AbilityReport> confirm(@PathVariable UUID id,
                                                                @RequestBody(required = false) ConfirmRequest request) {
        return ResponseEntity.ok(service.confirm(id, request == null ? null : request.note()));
    }

    public record ConfirmRequest(String note) {
    }
}