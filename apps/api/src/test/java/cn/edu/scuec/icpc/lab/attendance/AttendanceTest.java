package cn.edu.scuec.icpc.lab.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-16 验收：签到幂等（FR-12）、修订留因与前后值（DOM-14）、已结束场次不可录、
 * 低出勤只提醒不改会员状态（BR-03 / DOM-12）、三时长分列（DOM-35）、权限负向（TECH-11）。
 */
class AttendanceTest extends ApiTestSupport {

    private static final String SESSIONS = "/api/v1/attendance-sessions";
    private static final String RECORDS = "/api/v1/attendance-records";

    @Test
    void selfCheckInIdempotentAndStaffDuplicateRejected_FR12() throws Exception {
        String mentor = mentorToken();
        String sessionId = createSession(mentor, null);
        Person member = newPersonWithToken();

        String firstId = read(mvc.perform(post(SESSIONS + "/" + sessionId + "/records")
                        .header("Authorization", "Bearer " + member.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"state\":\"PRESENT\",\"checkedMinutes\":120}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PRESENT"))
                .andExpect(jsonPath("$.source").value("SELF"))
                .andReturn()).get("id").asText();

        // 幂等：重复签到返回原记录，不新增行。
        mvc.perform(post(SESSIONS + "/" + sessionId + "/records")
                        .header("Authorization", "Bearer " + member.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"state\":\"PRESENT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstId));

        // 工作人员代录同一人 → 409；代录他人 → 200。
        mvc.perform(post(SESSIONS + "/" + sessionId + "/records").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + member.personId() + "\",\"state\":\"PRESENT\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_RECORD_EXISTS"));
        mvc.perform(post(SESSIONS + "/" + sessionId + "/records").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + newPerson() + "\",\"state\":\"ABSENT\",\"source\":\"MANUAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("MANUAL"));
    }

    @Test
    void amendRequiresReasonAndKeepsBeforeAfter_DOM14() throws Exception {
        String mentor = mentorToken();
        String sessionId = createSession(mentor, null);
        String personId = newPerson();
        String recordId = staffRecord(mentor, sessionId, personId, "ABSENT");

        // 无原因拒绝。
        mvc.perform(post(RECORDS + "/" + recordId + "/amend").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"state\":\"PRESENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_AMEND_REASON_REQUIRED"));
        // 无变更拒绝。
        mvc.perform(post(RECORDS + "/" + recordId + "/amend").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"无变更\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_AMEND_EMPTY"));

        mvc.perform(post(RECORDS + "/" + recordId + "/amend").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"state\":\"PRESENT\",\"checkedMinutes\":120,\"reason\":\"出示补签证明\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PRESENT"))
                .andExpect(jsonPath("$.checkedMinutes").value(120));

        mvc.perform(get(RECORDS + "/" + recordId + "/amendments").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].beforeState").value("ABSENT"))
                .andExpect(jsonPath("$[0].afterState").value("PRESENT"))
                .andExpect(jsonPath("$[0].afterCheckedMinutes").value(120))
                .andExpect(jsonPath("$[0].reason").value("出示补签证明"));

        // 二次修订只追加，不改写首条。
        mvc.perform(post(RECORDS + "/" + recordId + "/amend").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"state\":\"LATE\",\"reason\":\"核对签到时间后更正\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(RECORDS + "/" + recordId + "/amendments").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].beforeState").value("ABSENT"))
                .andExpect(jsonPath("$[1].beforeState").value("PRESENT"))
                .andExpect(jsonPath("$[1].afterState").value("LATE"));
    }

    @Test
    void closedSessionRejectsNewRecordsButAllowsAmend_FR12() throws Exception {
        String mentor = mentorToken();
        String sessionId = createSession(mentor, null);
        Person member = newPersonWithToken();
        String recordId = staffRecord(mentor, sessionId, member.personId(), "ABSENT");

        mvc.perform(post(SESSIONS + "/" + sessionId + "/close").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"训练结束\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        mvc.perform(post(SESSIONS + "/" + sessionId + "/records").header("Authorization", "Bearer " + member.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"state\":\"PRESENT\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_SESSION_CLOSED"));
        mvc.perform(post(SESSIONS + "/" + sessionId + "/records").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + newPerson() + "\",\"state\":\"PRESENT\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_SESSION_CLOSED"));

        // 修订不受场次结束影响（DOM-13 补录留痕）。
        mvc.perform(post(RECORDS + "/" + recordId + "/amend").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"state\":\"LEAVE\",\"reason\":\"事后核实为请假\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("LEAVE"));
    }

    @Test
    void lowAttendanceOnlyRemindsAndNeverChangesMembership_BR03() throws Exception {
        String mentor = mentorToken();
        MemberSession member = becomeMember("lowatt", "MEMBER");
        String sessionId = createSession(mentor, null);
        staffRecord(mentor, sessionId, member.personId().toString(), "ABSENT");
        staffRecord(mentor, sessionId, newPerson(), "PRESENT");

        mvc.perform(post(SESSIONS + "/" + sessionId + "/close").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk());

        // 只生成人工审议通知（提醒持有 attendance:write 的工作人员）。
        JsonNode notifications = read(mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        boolean hasReview = false;
        for (JsonNode item : notifications) {
            if ("ATTENDANCE_REVIEW".equals(item.get("type").asText())) {
                hasReview = true;
            }
        }
        assertThat(hasReview).isTrue();

        // 汇总标注 manualPending（阈值未确认），缺勤者只进证据名单。
        mvc.perform(get(SESSIONS + "/" + sessionId + "/summary").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.manualPending").value(true))
                .andExpect(jsonPath("$.absentCount").value(1))
                .andExpect(jsonPath("$.reviewCandidates[0].personId").value(member.personId().toString()))
                .andExpect(jsonPath("$.reviewCandidates[0].absentCount").value(1));

        // 会员生命周期不受影响（DENY-04：不得自动除名/处罚）。
        mvc.perform(get("/api/v1/members/" + member.personId()).header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.lifecycle").value("PROBATION"));
    }

    @Test
    void threeDurationColumnsStaySeparate_DOM35() throws Exception {
        String mentor = mentorToken();
        String sessionId = createSession(mentor, 150);
        String personId = newPerson();
        mvc.perform(post(SESSIONS + "/" + sessionId + "/records").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + personId + "\",\"state\":\"PRESENT\",\"checkedMinutes\":120,"
                                + "\"selfReportedMinutes\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedMinutes").value(120))
                .andExpect(jsonPath("$.selfReportedMinutes").value(100));

        mvc.perform(get(SESSIONS + "/" + sessionId + "/summary").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plannedMinutes").value(150))
                .andExpect(jsonPath("$.checkedMinutesTotal").value(120))
                .andExpect(jsonPath("$.selfReportedMinutesTotal").value(100));
    }

    @Test
    void summaryCountsAndAttendanceRate_FR12() throws Exception {
        String mentor = mentorToken();
        String sessionId = createSession(mentor, null);
        staffRecord(mentor, sessionId, newPerson(), "PRESENT");
        staffRecord(mentor, sessionId, newPerson(), "LATE");
        staffRecord(mentor, sessionId, newPerson(), "LEAVE");
        staffRecord(mentor, sessionId, newPerson(), "ABSENT");

        mvc.perform(get(SESSIONS + "/" + sessionId + "/summary").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRecords").value(4))
                .andExpect(jsonPath("$.presentCount").value(1))
                .andExpect(jsonPath("$.lateCount").value(1))
                .andExpect(jsonPath("$.leaveCount").value(1))
                .andExpect(jsonPath("$.absentCount").value(1))
                .andExpect(jsonPath("$.attendanceRate").value(0.5));
    }

    @Test
    void attendanceWriteAmendAndSummaryRequirePermission_TECH11() throws Exception {
        String mentor = mentorToken();
        String sessionId = createSession(mentor, null);
        String personId = newPerson();
        String recordId = staffRecord(mentor, sessionId, personId, "ABSENT");
        String outsider = memberToken();

        mvc.perform(post(SESSIONS).header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"越权场次\",\"startAt\":\"" + Instant.now().minus(1, ChronoUnit.HOURS)
                                + "\",\"endAt\":\"" + Instant.now().plus(1, ChronoUnit.HOURS)
                                + "\",\"plannedMinutes\":90}"))
                .andExpect(status().isForbidden());
        // 代录他人需要 attendance:write（本人签到除外）。
        mvc.perform(post(SESSIONS + "/" + sessionId + "/records").header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + newPerson() + "\",\"state\":\"PRESENT\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(RECORDS + "/" + recordId + "/amend").header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"state\":\"PRESENT\",\"reason\":\"越权修订\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(SESSIONS + "/" + sessionId + "/close").header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        mvc.perform(get(SESSIONS + "/" + sessionId + "/summary").header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        // 非 GLOBAL 只能看本人考勤记录。
        mvc.perform(get(SESSIONS + "/" + sessionId + "/records").header("Authorization", "Bearer " + outsider))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String mentorToken() throws Exception {
        String username = newUsername("mentor");
        createAccount(username, "导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        String username = newUsername("member");
        createAccount(username, "普通会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }

    private String newPerson() throws Exception {
        String username = newUsername("person");
        return createAccount(username, "人员", "MEMBER", "SELF").get("personId").asText();
    }

    private Person newPersonWithToken() throws Exception {
        String username = newUsername("person");
        JsonNode account = createAccount(username, "人员", "MEMBER", "SELF");
        return new Person(account.get("personId").asText(), loginToken(username, TEST_PASSWORD));
    }

    private String createSession(String mentor, Integer plannedMinutes) throws Exception {
        int minutes = plannedMinutes == null ? 90 : plannedMinutes;
        String body = "{\"title\":\"训练场次 " + newUsername("s") + "\",\"startAt\":\""
                + Instant.now().minus(2, ChronoUnit.HOURS) + "\",\"endAt\":\""
                + Instant.now().plus(1, ChronoUnit.HOURS) + "\",\"plannedMinutes\":" + minutes + "}";
        return read(mvc.perform(post(SESSIONS).header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String staffRecord(String mentor, String sessionId, String personId, String state) throws Exception {
        return read(mvc.perform(post(SESSIONS + "/" + sessionId + "/records")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + personId + "\",\"state\":\"" + state + "\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private record Person(String personId, String token) {
    }
}