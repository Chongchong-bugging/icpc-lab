package cn.edu.scuec.icpc.lab.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-18 验收：寒假周模板按 winter.weeks 生成（BR-06）、周序号唯一、
 * 提交/答疑/核验流转与完成率（FR-18）。AT-04 寒假部分服务端。
 */
class WinterTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/tasks";

    @Test
    void templateGeneratesConfiguredWeeks_BR06() throws Exception {
        String mentor = mentorToken();
        String planId = winterPlan(mentor);

        JsonNode created = read(mvc.perform(post(BASE + "/winter-template")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\",\"reason\":\"寒假开营\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andReturn());
        for (int week = 1; week <= 4; week++) {
            assertThat(created.get(week - 1).get("weekNo").asInt()).isEqualTo(week);
            assertThat(created.get(week - 1).get("kind").asText()).isEqualTo("WINTER");
            assertThat(created.get(week - 1).get("required").asBoolean()).isTrue();
        }

        // 按 kind/planId/weekNo 过滤。
        mvc.perform(get(BASE).param("kind", "WINTER").param("planId", planId)
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4));
        mvc.perform(get(BASE).param("kind", "WINTER").param("planId", planId).param("weekNo", "2")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].weekNo").value(2));
    }

    @Test
    void weeksFollowRuleConfig_BR06() throws Exception {
        String mentor = mentorToken();
        String admin = adminToken();
        String planId = winterPlan(mentor);
        setRule(admin, "winter.weeks", "5");
        try {
            mvc.perform(post(BASE + "/winter-template").header("Authorization", "Bearer " + mentor)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"planId\":\"" + planId + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(5))
                    .andExpect(jsonPath("$[4].weekNo").value(5));
        } finally {
            setRule(admin, "winter.weeks", "4");
        }
    }

    @Test
    void duplicateWeekRejected_WINTER_WEEK_EXISTS() throws Exception {
        String mentor = mentorToken();
        String planId = winterPlan(mentor);
        mvc.perform(post(BASE + "/winter-template").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\"}"))
                .andExpect(status().isOk());

        // 重复生成模板拒绝。
        mvc.perform(post(BASE + "/winter-template").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WINTER_WEEK_EXISTS"));

        // 手工创建同周序号同样拒绝（DB 唯一约束兜底）。
        mvc.perform(post(BASE).header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\",\"kind\":\"WINTER\",\"title\":\"手工第1周\","
                                + "\"targetType\":\"PERSON\",\"weekNo\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WINTER_WEEK_EXISTS"));
    }

    @Test
    void winterSubmitAnswerVerifyAndCompletionRate_FR18() throws Exception {
        String mentor = mentorToken();
        String planId = winterPlan(mentor);
        String personUser = newUsername("newbie");
        JsonNode personAccount = createAccount(personUser, "新生", "MEMBER", "SELF");
        String personToken = loginToken(personUser, TEST_PASSWORD);
        String personId = personAccount.get("personId").asText();

        JsonNode weeks = read(mvc.perform(post(BASE + "/winter-template")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\",\"assigneeIds\":[\"" + personId + "\"]}"))
                .andExpect(status().isOk()).andReturn());
        String weekOneTaskId = weeks.get(0).get("id").asText();

        JsonNode assignments = read(mvc.perform(get(BASE + "/" + weekOneTaskId + "/assignments")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn());
        String assignmentId = assignments.get(0).get("id").asText();

        // 提交并附答疑说明（note 承载答疑，通知核验人）。
        mvc.perform(post("/api/v1/assignments/" + assignmentId + "/submit")
                        .header("Authorization", "Bearer " + personToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"答疑：区间 DP 转移方程不理解\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.assignment.note").value("答疑：区间 DP 转移方程不理解"));
        JsonNode notifications = read(mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        boolean answered = false;
        for (JsonNode item : notifications) {
            if ("TASK_SUBMITTED".equals(item.get("type").asText())
                    && item.get("body").asText().contains("答疑")) {
                answered = true;
            }
        }
        assertThat(answered).isTrue();

        mvc.perform(post("/api/v1/assignments/" + assignmentId + "/verify")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.status").value("VERIFIED"));

        // 4 周必做，完成 1 周 → 0.25。
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON").param("assigneeId", personId)
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(4))
                .andExpect(jsonPath("$.completedTotal").value(1))
                .andExpect(jsonPath("$.rate").value(0.25));
    }

    @Test
    void templateRequiresWinterPlan_WINTER_PLAN_REQUIRED() throws Exception {
        String mentor = mentorToken();
        mvc.perform(post(BASE + "/winter-template").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WINTER_PLAN_REQUIRED"));

        String semesterPlan = read(mvc.perform(post("/api/v1/training-plans")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"SEMESTER\",\"title\":\"学期计划 " + newUsername("w") + "\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        mvc.perform(post(BASE + "/winter-template").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + semesterPlan + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WINTER_PLAN_REQUIRED"));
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

    private String winterPlan(String mentor) throws Exception {
        return read(mvc.perform(post("/api/v1/training-plans").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"WINTER\",\"title\":\"寒假计划 " + newUsername("w") + "\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private void setRule(String admin, String key, String value) throws Exception {
        mvc.perform(put("/api/v1/rules/" + key).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + value + "\",\"mode\":\"WARN\",\"sourceClause\":\"BR-06\",\"reason\":\"B3 周数测试\"}"))
                .andExpect(status().isOk());
    }
}