package cn.edu.scuec.icpc.lab.team;

import cn.edu.scuec.icpc.lab.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * 队伍成员区间（WP-P0-19 / DATA-01 / DOM-15）。
 * 在队行 left_at 为空且 active_key = "team_id|person_id"；离队只结束旧行，历史阵容不可改写。
 */
@Entity
@Table(name = "team_member")
public class TeamMember extends BaseEntity {

    public static final String CAPTAIN = "CAPTAIN";
    public static final String MEMBER = "MEMBER";

    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Column(name = "person_id", nullable = false)
    private UUID personId;

    @Column(nullable = false, length = 16)
    private String role = MEMBER;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    @Column(name = "active_key", length = 160)
    private String activeKey;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getTeamId() {
        return teamId;
    }

    public void setTeamId(UUID teamId) {
        this.teamId = teamId;
    }

    public UUID getPersonId() {
        return personId;
    }

    public void setPersonId(UUID personId) {
        this.personId = personId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public void setJoinedAt(Instant joinedAt) {
        this.joinedAt = joinedAt;
    }

    public Instant getLeftAt() {
        return leftAt;
    }

    public void setLeftAt(Instant leftAt) {
        this.leftAt = leftAt;
    }

    public String getActiveKey() {
        return activeKey;
    }

    public void setActiveKey(String activeKey) {
        this.activeKey = activeKey;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public static String activeKey(UUID teamId, UUID personId) {
        return teamId + "|" + personId;
    }
}