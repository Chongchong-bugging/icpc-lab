package cn.edu.scuec.icpc.lab.team;

import cn.edu.scuec.icpc.lab.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * 队伍（WP-P0-19 / FR-19 / BR-13）。状态机由服务层维护；正式确认人数读 rule_config.team.xcpc.size。
 * 审批通过 → CONFIRMED；公示是独立动作（published_at），不改写阵容历史（DOM-15）。
 */
@Entity
@Table(name = "team")
public class Team extends BaseEntity {

    public static final String DRAFT = "DRAFT";
    public static final String PENDING = "PENDING";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String REJECTED = "REJECTED";
    public static final String ARCHIVED = "ARCHIVED";

    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(name = "season_term_id", nullable = false)
    private UUID seasonTermId;

    @Column(nullable = false, length = 16)
    private String status = DRAFT;

    @Column(name = "captain_person_id", nullable = false)
    private UUID captainPersonId;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "published_by")
    private UUID publishedBy;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public UUID getSeasonTermId() {
        return seasonTermId;
    }

    public void setSeasonTermId(UUID seasonTermId) {
        this.seasonTermId = seasonTermId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public UUID getCaptainPersonId() {
        return captainPersonId;
    }

    public void setCaptainPersonId(UUID captainPersonId) {
        this.captainPersonId = captainPersonId;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public UUID getPublishedBy() {
        return publishedBy;
    }

    public void setPublishedBy(UUID publishedBy) {
        this.publishedBy = publishedBy;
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