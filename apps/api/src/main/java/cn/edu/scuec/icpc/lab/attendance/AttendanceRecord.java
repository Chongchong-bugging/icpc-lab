package cn.edu.scuec.icpc.lab.attendance;

import cn.edu.scuec.icpc.lab.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * 考勤记录（WP-P0-16 / FR-12）。同人同场次唯一（签到幂等）；
 * 修改必须先写 attendance_amendment 留原因与前后值（DOM-14）。
 */
@Entity
@Table(name = "attendance_record")
public class AttendanceRecord extends BaseEntity {

    public static final String PRESENT = "PRESENT";
    public static final String LATE = "LATE";
    public static final String LEAVE = "LEAVE";
    public static final String ABSENT = "ABSENT";

    public static final String SOURCE_SELF = "SELF";
    public static final String SOURCE_MANUAL = "MANUAL";
    public static final String SOURCE_IMPORT = "IMPORT";

    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @Column(name = "person_id", nullable = false)
    private UUID personId;

    @Column(nullable = false, length = 16)
    private String state;

    @Column(name = "checked_in_at")
    private Instant checkedInAt;

    @Column(name = "checked_minutes")
    private Integer checkedMinutes;

    @Column(name = "self_reported_minutes")
    private Integer selfReportedMinutes;

    @Column(nullable = false, length = 16)
    private String source = SOURCE_SELF;

    @Column(length = 500)
    private String note;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getSessionId() {
        return sessionId;
    }

    public void setSessionId(UUID sessionId) {
        this.sessionId = sessionId;
    }

    public UUID getPersonId() {
        return personId;
    }

    public void setPersonId(UUID personId) {
        this.personId = personId;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public Instant getCheckedInAt() {
        return checkedInAt;
    }

    public void setCheckedInAt(Instant checkedInAt) {
        this.checkedInAt = checkedInAt;
    }

    public Integer getCheckedMinutes() {
        return checkedMinutes;
    }

    public void setCheckedMinutes(Integer checkedMinutes) {
        this.checkedMinutes = checkedMinutes;
    }

    public Integer getSelfReportedMinutes() {
        return selfReportedMinutes;
    }

    public void setSelfReportedMinutes(Integer selfReportedMinutes) {
        this.selfReportedMinutes = selfReportedMinutes;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }
}