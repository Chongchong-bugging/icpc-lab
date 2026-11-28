package cn.edu.scuec.icpc.lab.attendance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * 考勤修订（WP-P0-16 / DOM-14 / DOM-27）。只追加，无更新/删除入口；
 * reason 必填，前后值完整保留。
 */
@Entity
@Table(name = "attendance_amendment")
public class AttendanceAmendment {

    @Id
    private UUID id;

    @Column(name = "record_id", nullable = false)
    private UUID recordId;

    @Column(name = "before_state", nullable = false, length = 16)
    private String beforeState;

    @Column(name = "after_state", nullable = false, length = 16)
    private String afterState;

    @Column(name = "before_checked_minutes")
    private Integer beforeCheckedMinutes;

    @Column(name = "after_checked_minutes")
    private Integer afterCheckedMinutes;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "amended_by", nullable = false)
    private UUID amendedBy;

    @Column(name = "amended_at", nullable = false)
    private Instant amendedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        if (amendedAt == null) {
            amendedAt = now;
        }
        if (createdAt == null) {
            createdAt = now;
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getRecordId() {
        return recordId;
    }

    public void setRecordId(UUID recordId) {
        this.recordId = recordId;
    }

    public String getBeforeState() {
        return beforeState;
    }

    public void setBeforeState(String beforeState) {
        this.beforeState = beforeState;
    }

    public String getAfterState() {
        return afterState;
    }

    public void setAfterState(String afterState) {
        this.afterState = afterState;
    }

    public Integer getBeforeCheckedMinutes() {
        return beforeCheckedMinutes;
    }

    public void setBeforeCheckedMinutes(Integer beforeCheckedMinutes) {
        this.beforeCheckedMinutes = beforeCheckedMinutes;
    }

    public Integer getAfterCheckedMinutes() {
        return afterCheckedMinutes;
    }

    public void setAfterCheckedMinutes(Integer afterCheckedMinutes) {
        this.afterCheckedMinutes = afterCheckedMinutes;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public UUID getAmendedBy() {
        return amendedBy;
    }

    public void setAmendedBy(UUID amendedBy) {
        this.amendedBy = amendedBy;
    }

    public Instant getAmendedAt() {
        return amendedAt;
    }

    public void setAmendedAt(Instant amendedAt) {
        this.amendedAt = amendedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}