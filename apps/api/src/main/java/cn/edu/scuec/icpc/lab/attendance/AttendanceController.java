package cn.edu.scuec.icpc.lab.attendance;

import cn.edu.scuec.icpc.lab.common.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * 考勤接口（WP-P0-16 / FR-12 / BR-03）：场次 → 签到/补录 → 结束 → 汇总；修订留因。
 */
@RestController
@RequestMapping("/api/v1")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @GetMapping("/attendance-sessions")
    @PreAuthorize("hasAuthority('attendance:read')")
    public PageResponse<AttendanceService.SessionView> listSessions(
            @RequestParam(required = false) UUID semesterId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return attendanceService.listSessions(semesterId, status, page, size);
    }

    @PostMapping("/attendance-sessions")
    @PreAuthorize("hasAuthority('attendance:write')")
    public AttendanceService.SessionView createSession(@RequestBody AttendanceService.CreateSessionCommand command) {
        return attendanceService.createSession(command);
    }

    @GetMapping("/attendance-sessions/{id}/records")
    @PreAuthorize("hasAuthority('attendance:read')")
    public List<AttendanceService.RecordView> records(@PathVariable UUID id) {
        return attendanceService.records(id);
    }

    @PostMapping("/attendance-sessions/{id}/records")
    @PreAuthorize("hasAuthority('attendance:read')")
    public AttendanceService.RecordView record(@PathVariable UUID id,
                                               @RequestBody AttendanceService.RecordCommand command) {
        return attendanceService.record(id, command);
    }

    @PostMapping("/attendance-sessions/{id}/close")
    @PreAuthorize("hasAuthority('attendance:write')")
    public AttendanceService.SessionView close(@PathVariable UUID id,
                                               @RequestBody(required = false) ReasonRequest request) {
        return attendanceService.closeSession(id, request == null ? null : request.reason());
    }

    @GetMapping("/attendance-sessions/{id}/summary")
    @PreAuthorize("hasAuthority('attendance:read')")
    public AttendanceService.SessionSummary summary(@PathVariable UUID id) {
        return attendanceService.summary(id);
    }

    @PostMapping("/attendance-records/{id}/amend")
    @PreAuthorize("hasAuthority('attendance:amend')")
    public AttendanceService.RecordView amend(@PathVariable UUID id,
                                              @RequestBody AttendanceService.AmendCommand command) {
        return attendanceService.amend(id, command);
    }

    @GetMapping("/attendance-records/{id}/amendments")
    @PreAuthorize("hasAuthority('attendance:read')")
    public List<AttendanceService.AmendmentView> amendments(@PathVariable UUID id) {
        return attendanceService.amendments(id);
    }

    public record ReasonRequest(String reason) {
    }
}