package cn.edu.scuec.icpc.lab.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** WP-P1-08 验收（FR-14）：规则版本只读、运行生成原始指标与建议、确认后不可改写。 */
class AssessmentTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/assessment";

    @Test
    void ruleVersionLifecycleAndImmutability() throws Exception {
        String termId = createTerm();
        String minister = ministerToken();

        JsonNode rule = createRule(minister, termId, "月度考核规则", ruleJson(), false);
        String ruleId = rule.get("id").asText();
        assertThat(rule.get("status").asText()).isEqualTo("DRAFT");
        assertThat(rule.get("versionNo").asInt()).isEqualTo(1);

        mvc.perform(post(BASE + "/rules").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ruleBody(termId, "月度考核规则", ruleJson(), false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_RULE_PUBLISHED"));

        JsonNode published = read(mvc.perform(post(BASE + "/rules/" + ruleId + "/publish")
                        .header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"部长确认发布\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(published.get("status").asText()).isEqualTo("PUBLISHED");
        assertThat(published.hasNonNull("publishedAt")).isTrue();

        mvc.perform(post(BASE + "/rules/" + ruleId + "/publish").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());

        JsonNode v2 = createRule(minister, termId, "月度考核规则", ruleJson(), true);
        assertThat(v2.get("versionNo").asInt()).isEqualTo(2);
        assertThat(v2.get("status").asText()).isEqualTo("DRAFT");
    }

    @Test
    void invalidRuleJsonIsRejected() throws Exception {
        String termId = createTerm();
        String minister = ministerToken();

        mvc.perform(post(BASE + "/rules").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ruleBody(termId, "坏规则", "{\"weights\":{\"tasks\":0.5}}", false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_RULE_INVALID"));

        mvc.perform(post(BASE + "/rules").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ruleBody(termId, "坏阈值", "{\"thresholds\":{\"excellent\":60,\"good\":70,"
                                + "\"qualified\":50}}", false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_RULE_INVALID"));
    }

    @Test
    void runGeneratesResultsThenConfirmFreezes() throws Exception {
        String termId = createTerm();
        String semesterId = createSemester(termId);
        String minister = ministerToken();
        String mentor = mentorToken();

        String ruleId = createRule(minister, termId, "学期考核规则", ruleJson(), false).get("id").asText();
        mvc.perform(post(BASE + "/rules/" + ruleId + "/publish").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        mvc.perform(post(BASE + "/runs").param("ruleId", ruleId).param("semesterId", semesterId)
                        .header("Authorization", "Bearer " + memberToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        JsonNode run = read(mvc.perform(post(BASE + "/runs").param("ruleId", ruleId)
                        .param("semesterId", semesterId).param("periodType", "SEMESTER")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"学期末考核\"}"))
                .andExpect(status().isOk()).andReturn());
        String runId = run.get("run").get("id").asText();
        assertThat(run.get("run").get("status").asText()).isEqualTo("DRAFT");
        assertThat(run.get("run").get("ruleVersion").asInt()).isEqualTo(1);
        assertThat(run.get("run").hasNonNull("periodStart")).isTrue();
        assertThat(run.get("results")).isNotNull();

        mvc.perform(post(BASE + "/runs").param("ruleId", ruleId).param("semesterId", semesterId)
                        .param("periodType", "SEMESTER")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_RUN_EXISTS"));

        mvc.perform(post(BASE + "/runs/" + runId + "/confirm").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        JsonNode confirmed = read(mvc.perform(post(BASE + "/runs/" + runId + "/confirm")
                        .header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"正式结果已核\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(confirmed.get("run").get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(confirmed.get("run").hasNonNull("confirmedAt")).isTrue();

        mvc.perform(post(BASE + "/runs/" + runId + "/confirm").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_RUN_CONFIRMED"));

        JsonNode list = read(mvc.perform(get(BASE + "/runs").param("semesterId", semesterId)
                        .header("Authorization", "Bearer " + minister))
                .andExpect(status().isOk()).andReturn());
        assertThat(list.get(0).get("status").asText()).isEqualTo("CONFIRMED");
    }

    @Test
    void memberCannotManageRulesOrConfirm() throws Exception {
        String termId = createTerm();
        String semesterId = createSemester(termId);
        String minister = ministerToken();
        String mentor = mentorToken();
        String member = memberToken();

        mvc.perform(post(BASE + "/rules").header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ruleBody(termId, "会员规则", ruleJson(), false)))
                .andExpect(status().isForbidden());

        String ruleId = createRule(minister, termId, "权限规则", ruleJson(), false).get("id").asText();
        mvc.perform(post(BASE + "/rules/" + ruleId + "/publish").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/rules/" + ruleId + "/publish").header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        String runId = read(mvc.perform(post(BASE + "/runs").param("ruleId", ruleId).param("semesterId", semesterId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andReturn()).get("run").get("id").asText();
        mvc.perform(post(BASE + "/runs/" + runId + "/confirm").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/runs/" + runId).header("Authorization", "Bearer " + member))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String ruleJson() {
        return "{\"weights\":{\"attendance\":0.4,\"tasks\":0.4,\"contest\":0.2},"
                + "\"thresholds\":{\"excellent\":85,\"good\":70,\"qualified\":60},\"observingBelow\":50}";
    }

    private JsonNode createRule(String token, String termId, String name, String json, boolean newVersion)
            throws Exception {
        return read(mvc.perform(post(BASE + "/rules").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ruleBody(termId, name, json, newVersion)))
                .andExpect(status().isOk()).andReturn());
    }

    private String ruleBody(String termId, String name, String json, boolean newVersion) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termId", termId);
        body.put("name", name);
        body.put("ruleJson", json);
        body.put("newVersion", newVersion);
        body.put("reason", "按 BR-06/BR-07 口径制定");
        return objectMapper.writeValueAsString(body);
    }

    private String createTerm() throws Exception {
        String code = newUsername("term");
        return read(mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"考核学期\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String createSemester(String termId) throws Exception {
        String code = newUsername("sem");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", "考核学期 2026 秋");
        body.put("termId", termId);
        body.put("startDate", LocalDate.now().minusDays(30).toString());
        body.put("endDate", LocalDate.now().plusDays(60).toString());
        body.put("sortOrder", 1);
        return read(mvc.perform(post("/api/v1/org/semesters")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String ministerToken() throws Exception {
        String username = newUsername("assessminister");
        createAccount(username, "考核部长", "MINISTER", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String mentorToken() throws Exception {
        String username = newUsername("assessmentor");
        createAccount(username, "考核导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        String username = newUsername("assessmember");
        createAccount(username, "考核会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }
}