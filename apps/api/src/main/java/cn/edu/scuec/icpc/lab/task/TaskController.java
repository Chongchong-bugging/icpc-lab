package cn.edu.scuec.icpc.lab.task;

import cn.edu.scuec.icpc.lab.common.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 任务接口（WP-P0-15 / FR-10 / FR-11 / AT-03）：创建 → 下发 → 提交 → 核验；完成率口径可配。
 */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('task:read')")
    public PageResponse<TaskService.TaskView> list(
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) UUID planId,
            @RequestParam(required = false) Integer weekNo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return taskService.list(kind, planId, weekNo, page, size);
    }

    @GetMapping("/completion-rate")
    @PreAuthorize("hasAuthority('task:read')")
    public TaskService.CompletionRateView completionRate(
            @RequestParam String assigneeType,
            @RequestParam UUID assigneeId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        return taskService.completionRate(assigneeType, assigneeId, from, to);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('task:read')")
    public TaskService.TaskView get(@PathVariable UUID id) {
        return taskService.get(id);
    }

    @GetMapping("/{id}/assignments")
    @PreAuthorize("hasAuthority('task:read')")
    public List<TaskService.AssignmentView> assignments(@PathVariable UUID id) {
        return taskService.assignments(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('task:write')")
    public TaskService.TaskView create(@RequestBody TaskService.CreateCommand command) {
        return taskService.create(command);
    }

    @PostMapping("/winter-template")
    @PreAuthorize("hasAuthority('task:write')")
    public List<TaskService.TaskView> winterTemplate(@RequestBody TaskService.WinterTemplateCommand command) {
        return taskService.winterTemplate(command);
    }

    @PostMapping("/{id}/assign")
    @PreAuthorize("hasAuthority('task:assign')")
    public List<TaskService.AssignmentView> assign(@PathVariable UUID id,
                                                   @RequestBody TaskService.AssignCommand command) {
        return taskService.assign(id, command);
    }
}