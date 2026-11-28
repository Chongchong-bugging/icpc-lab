package cn.edu.scuec.icpc.lab.task;

import cn.edu.scuec.icpc.lab.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * 完成记录（WP-P0-15 / DOM-16 / DOM-30）。
 * raw_status 保存原始提交事实，verified_status 保存认定结论（null=待核实）；
 * counted 仅在认定通过后为 true —— 待核实不计入已确认统计；(assignment, problem) 唯一去重。
 */
@Entity
@Table(name = "task_completion")
public class TaskCompletion extends BaseEntity {

    public static final String RAW_SUBMITTED = "SUBMITTED";
    public static final String RAW_LATE = "LATE";
    public static final String VERIFIED = "VERIFIED";
    public static final String REJECTED = "REJECTED";
    public static final String SOURCE_SELF = "SELF";
    public static final String SOURCE_IMPORT = "IMPORT";

    @Column(name = "assignment_id", nullable = false)
    private UUID assignmentId;

    @Column(name = "problem_id", nullable = false)
    private UUID problemId;

    @Column(nullable = false, length = 16)
    private String source = SOURCE_SELF;

    @Column(name = "raw_status", nullable = false, length = 16)
    private String rawStatus = RAW_SUBMITTED;

    @Column(name = "verified_status", length = 16)
    private String verifiedStatus;

    @Column(nullable = false)
    private boolean counted = false;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    public UUID getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(UUID assignmentId) {
        this.assignmentId = assignmentId;
    }

    public UUID getProblemId() {
        return problemId;
    }

    public void setProblemId(UUID problemId) {
        this.problemId = problemId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getRawStatus() {
        return rawStatus;
    }

    public void setRawStatus(String rawStatus) {
        this.rawStatus = rawStatus;
    }

    public String getVerifiedStatus() {
        return verifiedStatus;
    }

    public void setVerifiedStatus(String verifiedStatus) {
        this.verifiedStatus = verifiedStatus;
    }

    public boolean isCounted() {
        return counted;
    }

    public void setCounted(boolean counted) {
        this.counted = counted;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(Instant verifiedAt) {
        this.verifiedAt = verifiedAt;
    }
}