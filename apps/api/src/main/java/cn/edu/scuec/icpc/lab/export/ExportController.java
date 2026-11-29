package cn.edu.scuec.icpc.lab.export;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 报表导出接口（B4 WP-P0-25 / FR-30 / DATA-12 / DATA-13）。
 * 申请 / 审批 / 下载三段权限分离；每个路由显式声明权限点（TECH-10）。
 */
@RestController
@RequestMapping("/api/v1/exports")
public class ExportController {

    private final ExportService exportService;

    public ExportController(ExportService exportService) {
        this.exportService = exportService;
    }

    /** 可导出报表目录（列与格式），供前端生成申请表单。 */
    @GetMapping("/catalog")
    @PreAuthorize("hasAuthority('report:read')")
    public List<Map<String, Object>> catalog() {
        return exportService.catalog();
    }

    @GetMapping
    @PreAuthorize("hasAuthority('report:read')")
    public List<ExportService.JobView> mine() {
        return exportService.mine();
    }

    @GetMapping("/all")
    @PreAuthorize("hasAuthority('export:approve')")
    public List<ExportService.JobView> all(@RequestParam(required = false) String status) {
        return exportService.list(status);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('report:read')")
    public ExportService.JobView get(@PathVariable UUID id) {
        return exportService.view(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('export:request')")
    public ExportService.JobView request(@RequestBody ExportService.RequestCommand command) {
        return exportService.request(command);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('export:approve')")
    public ExportService.JobView approve(@PathVariable UUID id) {
        return exportService.approve(id);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('export:approve')")
    public ExportService.JobView reject(@PathVariable UUID id, @RequestBody RejectCommand command) {
        return exportService.reject(id, command == null ? null : command.reason());
    }

    /** 审批通过后首次下载触发惰性生成；返回 file_object 的短时签名下载链接。 */
    @GetMapping("/{id}/download")
    @PreAuthorize("hasAuthority('export:download')")
    public ExportService.DownloadView download(@PathVariable UUID id) {
        return exportService.download(id);
    }

    public record RejectCommand(String reason) {
    }
}