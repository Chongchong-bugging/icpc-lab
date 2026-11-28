package cn.edu.scuec.icpc.lab.task;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 任务下发对象侧接口（WP-P0-15）：本人/本队提交，工作人员核验与免做。
 */
@RestController
@RequestMapping("/api/v1/assignments")
public class TaskAssignmentController {

    private final TaskService taskService;

    public TaskAssignmentController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('task:read')")
    public TaskService.AssignmentDetail get(@PathVariable UUID id) {
        return taskService.assignmentDetail(id);
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('task:read')")
    public TaskService.AssignmentDetail submit(@PathVariable UUID id,
                                               @RequestBody(required = false) TaskService.SubmitCommand command) {
        return taskService.submit(id, command == null ? new TaskService.SubmitCommand(null, null) : command);
    }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasAuthority('task:verify')")
    public TaskService.AssignmentDetail verify(@PathVariable UUID id,
                                               @RequestBody TaskService.VerifyCommand command) {
        return taskService.verify(id, command);
    }

    @PostMapping("/{id}/waive")
    @PreAuthorize("hasAuthority('task:assign')")
    public TaskService.AssignmentView waive(@PathVariable UUID id,
                                            @RequestBody(required = false) ReasonRequest request) {
        return taskService.waive(id, request == null ? null : request.reason());
    }

    public record ReasonRequest(String reason) {
    }
}