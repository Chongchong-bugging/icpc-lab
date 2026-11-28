package cn.edu.scuec.icpc.lab.task;

import cn.edu.scuec.icpc.lab.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * 训练任务（WP-P0-15 / FR-10 / FR-11）。kind 区分周任务/个人/队伍/新生/寒假；
 * target_type 决定下发对象；required 标记必做（完成率分母口径，DOM-33）。
 */
@Entity
@Table(name = "task")
public class Task extends BaseEntity {

    public static final String WEEKLY = "WEEKLY";
    public static final String PERSONAL = "PERSONAL";
    public static final String TEAM = "TEAM";
    public static final String NEWBIE = "NEWBIE";
    public static final String WINTER = "WINTER";

    public static final String TARGET_PERSON = "PERSON";
    public static final String TARGET_TEAM = "TEAM";
    public static final String TARGET_GROUP = "GROUP";

    @Column(name = "plan_id")
    private UUID planId;

    @Column(nullable = false, length = 16)
    private String kind = WEEKLY;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 2000)
    private String description;

    @Column(name = "target_type", nullable = false, length = 16)
    private String targetType;

    @Column(name = "due_at")
    private Instant dueAt;

    @Column(name = "week_no")
    private Integer weekNo;

    @Column(nullable = false)
    private boolean required = true;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    public UUID getPlanId() {
        return planId;
    }

    public void setPlanId(UUID planId) {
        this.planId = planId;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getTargetType() {
        return targetType;
    }

    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    public Integer getWeekNo() {
        return weekNo;
    }

    public void setWeekNo(Integer weekNo) {
        this.weekNo = weekNo;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(UUID updatedBy) {
        this.updatedBy = updatedBy;
    }
}