package cn.edu.scuec.icpc.lab.summer;

import cn.edu.scuec.icpc.lab.common.PageResponse;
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

/** 暑训日历接口（WP-P0-20；FR-21；AT-07）。 */
@RestController
@RequestMapping("/api/v1/summer-calendars")
public class SummerCalendarController {

    private final SummerCalendarService service;

    public SummerCalendarController(SummerCalendarService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('plan:read')")
    PageResponse<SummerCalendarService.CalendarSummary> list(
            @RequestParam(required = false) UUID termId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(termId, page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('plan:read')")
    SummerCalendarService.CalendarView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping("/{id}/days")
    @PreAuthorize("hasAuthority('plan:read')")
    List<SummerCalendarService.DayView> days(@PathVariable UUID id) {
        return service.days(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('plan:write')")
    SummerCalendarService.CalendarView create(
            @RequestBody SummerCalendarService.CreateCommand command) {
        return service.create(command);
    }

    @PutMapping("/{id}/days/{dayId}")
    @PreAuthorize("hasAuthority('plan:write')")
    SummerCalendarService.DayView changeDay(@PathVariable UUID id, @PathVariable UUID dayId,
                                            @RequestBody SummerCalendarService.ChangeCommand command) {
        return service.changeDay(id, dayId, command);
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('plan:publish')")
    SummerCalendarService.CalendarView publish(@PathVariable UUID id) {
        return service.publish(id);
    }
}