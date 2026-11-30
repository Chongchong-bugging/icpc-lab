package cn.edu.scuec.icpc.lab.mbti;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** FR-35 MBTI 记录（自愿、限可见、不作为能力依据）。 */
@RestController
@RequestMapping("/api/v1/mbti")
public class MbtiController {

    private final MbtiService service;

    public MbtiController(MbtiService service) {
        this.service = service;
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('profile:read:self')")
    public MbtiService.MbtiView mine() {
        return service.mine();
    }

    @PutMapping("/me")
    @PreAuthorize("hasAuthority('profile:read:self')")
    public MbtiService.MbtiView saveMe(@RequestBody MbtiService.SaveCommand command) {
        return service.saveMe(command);
    }

    @GetMapping("/persons/{personId}")
    @PreAuthorize("hasAuthority('member:read')")
    public MbtiService.MbtiView of(@PathVariable UUID personId) {
        return service.of(personId);
    }
}