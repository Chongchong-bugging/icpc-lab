package cn.edu.scuec.icpc.lab.system;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 逻辑备份与恢复前校验（WP-P0-33 / NFR-06 / AT-12）。系统管理员专属，技术权限与业务审批分离。
 */
@RestController
@RequestMapping("/api/v1/system/backups")
public class BackupController {

    private final BackupService backupService;

    public BackupController(BackupService backupService) {
        this.backupService = backupService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:config')")
    public List<BackupService.BackupView> list() {
        return backupService.list();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:config')")
    public BackupService.BackupView create() {
        return backupService.create();
    }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasAuthority('system:config')")
    public BackupService.VerifyView verify(@PathVariable UUID id) {
        return backupService.verify(id);
    }
}