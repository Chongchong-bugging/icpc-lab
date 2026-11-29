package cn.edu.scuec.icpc.lab.newbie;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-17 验收（FR-15 / AT-04）：BR-05 计划两周内且经部长审批、BR-06 次数/单次时长/周数分别统计、
 * BR-07 反馈 3 个工作日与逾期状态、签到双模式、材料完整性与总结。
 */
class NewbieTest extends ApiTestSupport {

    private static final String PLANS = "/api/v1/newbie-plans";
    private static final String SESSIONS = "/api/v1/newbie-sessions";

    @Test
    void planCreateAndApprove_BR05() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        String minister = ministerToken();

        JsonNode created = createPlan(mentor, termId, "2026 级新生培训");
        String planId = created.get("id").asText();
        assertThat(created.get("status").asText()).isEqualTo("DRAFT");

        mvc.perform(post(PLANS + "/" + planId + "/submit").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mvc.perform(post(PLANS + "/" + planId + "/approve").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden());

        JsonNode approved = read(mvc.perform(post(PLANS + "/" + planId + "/approve")
                        .header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"comment\":\"同意安排\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
        assertThat(approved.hasNonNull("approvedAt")).isTrue();
        assertThat(approved.hasNonNull("filedAt")).isTrue();

        mvc.perform(post(PLANS + "/" + planId + "/approve").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLAN_STATE_INVALID"));
    }

    @Test
    void sessionDurationAndCountStats_BR06() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        String planId = createPlan(mentor, termId, "统计口径").get("id").asText();

        Instant base = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        addSession(mentor, planId, 1, base, 100);
        addSession(mentor, planId, 2, base.plus(7, ChronoUnit.DAYS), 90);
        addSession(mentor, planId, 3, base.plus(8, ChronoUnit.DAYS), 60);

        JsonNode stats = read(mvc.perform(get(PLANS + "/" + planId + "/stats")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        assertThat(stats.get("sessionCount").asInt()).isEqualTo(3);
        assertThat(stats.get("totalMinutes").asInt()).isEqualTo(250);
        assertThat(stats.get("minSessionMinutes").asInt()).isEqualTo(60);
        assertThat(stats.get("maxSessionMinutes").asInt()).isEqualTo(100);
        assertThat(stats.get("weeksCovered").asInt()).isEqualTo(2);
        assertThat(stats.get("warnings")).anySatisfy(w -> assertThat(w.asText()).contains("8 次"));
        assertThat(stats.get("warnings")).anySatisfy(w -> assertThat(w.asText()).contains("90 分钟"));

        mvc.perform(post(PLANS + "/" + planId + "/sessions").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionBody(2, base, 60)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NO_EXISTS"));
    }

    @Test
    void attendanceDualModeAndIdempotent() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        String member = memberToken();
        String planId = createPlan(mentor, termId, "签到").get("id").asText();
        String sessionId = addSession(mentor, planId, 1, Instant.now().plus(1, ChronoUnit.HOURS), 90)
                .get("id").asText();

        JsonNode first = read(mvc.perform(post(SESSIONS + "/" + sessionId + "/attendance/self")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk()).andReturn());
        JsonNode second = read(mvc.perform(post(SESSIONS + "/" + sessionId + "/attendance/self")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk()).andReturn());
        assertThat(first.get("id").asText()).isEqualTo(second.get("id").asText());
        assertThat(first.get("source").asText()).isEqualTo("SELF");

        String other = createAccount(newUsername("newbie"), "另一位新生", "MEMBER", "SELF").get("personId").asText();
        mvc.perform(post(SESSIONS + "/" + sessionId + "/attendance").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + other + "\",\"status\":\"LATE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LATE"))
                .andExpect(jsonPath("$.source").value("MANUAL"));

        mvc.perform(post(SESSIONS + "/" + sessionId + "/attendance").header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + other + "\",\"status\":\"PRESENT\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void feedbackDeadlineAndOverdue_BR07() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        String member = memberToken();
        String planId = createPlan(mentor, termId, "反馈期限").get("id").asText();

        Instant recent = Instant.now().minus(1, ChronoUnit.HOURS);
        String recentSession = addSession(mentor, planId, 1, recent, 90).get("id").asText();
        JsonNode feedback = read(mvc.perform(post(SESSIONS + "/" + recentSession + "/feedback")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"讲师讲得很清楚\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(feedback.get("overdue").asBoolean()).isFalse();
        assertThat(feedback.hasNonNull("dueAt")).isTrue();

        mvc.perform(post(SESSIONS + "/" + recentSession + "/feedback")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"重复提交\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FEEDBACK_EXISTS"));

        String oldSession = addSession(mentor, planId, 2, Instant.now().minus(10, ChronoUnit.DAYS), 90)
                .get("id").asText();
        JsonNode late = read(mvc.perform(post(SESSIONS + "/" + oldSession + "/feedback")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"补交反馈\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(late.get("overdue").asBoolean()).isTrue();
    }

    @Test
    void summaryOnceAndMaterialCompleteness() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        String planId = createPlan(mentor, termId, "材料与总结").get("id").asText();
        String withMaterial = addSession(mentor, planId, 1, Instant.now().plus(1, ChronoUnit.DAYS), 90)
                .get("id").asText();
        addSession(mentor, planId, 2, Instant.now().plus(2, ChronoUnit.DAYS), 90);

        mvc.perform(post(SESSIONS + "/" + withMaterial + "/summary").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"第一次课总结\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(SESSIONS + "/" + withMaterial + "/summary").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"重复总结\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUMMARY_EXISTS"));

        JsonNode stats = read(mvc.perform(get(PLANS + "/" + planId + "/stats")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        assertThat(stats.get("materialsTotal").asInt()).isEqualTo(2);
        assertThat(stats.get("materialsMissing").asInt()).isEqualTo(2);
        assertThat(stats.get("summaryMissing").asInt()).isEqualTo(1);
    }

    @Test
    void permissionsEnforced() throws Exception {
        String termId = createTerm();
        String member = memberToken();
        mvc.perform(post(PLANS).header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"name\":\"无权限\",\"startDate\":\""
                                + LocalDate.now() + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(PLANS))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String createTerm() throws Exception {
        String code = newUsername("term");
        return read(mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"新生学期\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private JsonNode createPlan(String token, String termId, String name) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termId", termId);
        body.put("name", name + " " + newUsername("p"));
        body.put("startDate", LocalDate.now().toString());
        body.put("note", "开学第一周启动");
        return read(mvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn());
    }

    private JsonNode addSession(String token, String planId, int sessionNo, Instant startsAt, int minutes)
            throws Exception {
        return read(mvc.perform(post(PLANS + "/" + planId + "/sessions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionBody(sessionNo, startsAt, minutes)))
                .andExpect(status().isOk()).andReturn());
    }

    private String sessionBody(int sessionNo, Instant startsAt, int minutes) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionNo", sessionNo);
        body.put("title", "第 " + sessionNo + " 讲：算法基础");
        body.put("startsAt", startsAt.toString());
        body.put("endsAt", startsAt.plus(minutes, ChronoUnit.MINUTES).toString());
        body.put("liveUrl", "https://live.example.com/" + sessionNo);
        body.put("recordingUrl", "https://video.example.com/" + sessionNo);
        return objectMapper.writeValueAsString(body);
    }

    private String presidentToken() throws Exception {
        String username = newUsername("president");
        createAccount(username, "主席", "PRESIDENT", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String ministerToken() throws Exception {
        String username = newUsername("minister");
        createAccount(username, "部长", "MINISTER", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String mentorToken() throws Exception {
        String username = newUsername("mentor");
        createAccount(username, "导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        String username = newUsername("member");
        createAccount(username, "会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }
}