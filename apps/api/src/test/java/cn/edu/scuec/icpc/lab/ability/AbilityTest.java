package cn.edu.scuec.icpc.lab.ability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

/** WP-P1-07 验收（FR-13）：多边形能力报告、缺数据标未评估、证据可追溯、确认后不可改。 */
class AbilityTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/ability";

    @Test
    void memberWithoutEvidenceSeesUnassessedDimensions() throws Exception {
        String termId = createTerm();
        String member = memberToken();

        JsonNode report = read(mvc.perform(get(BASE + "/me").param("termId", termId)
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk()).andReturn());
        assertThat(report.get("status").asText()).isEqualTo("PREVIEW");
        assertThat(report.get("dimensions").size()).isEqualTo(10);
        assertThat(report.get("assessedCount").asInt()).isZero();
        for (JsonNode dimension : report.get("dimensions")) {
            assertThat(dimension.hasNonNull("score")).isFalse();
            assertThat(dimension.hasNonNull("level")).isFalse();
            assertThat(dimension.get("problemsDone").asInt()).isZero();
        }
        assertThat(report.get("warnings")).anySatisfy(
                w -> assertThat(w.asText()).contains("未评估"));
    }

    @Test
    void mentorRecordsManualScoreThenConfirmFreezesIt() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        String member = createAccount(newUsername("ability"), "测评对象", "MEMBER", "SELF").get("personId").asText();

        JsonNode assessment = read(mvc.perform(post(BASE + "/assessments")
                        .param("personId", member).param("termId", termId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(LocalDate.now().minusDays(30).toString(), LocalDate.now().toString(), "AUTO")))
                .andExpect(status().isOk()).andReturn());
        String assessmentId = assessment.get("assessmentId").asText();
        assertThat(assessment.get("status").asText()).isEqualTo("DRAFT");

        String dimensionId = assessment.get("dimensions").get(0).get("dimensionId").asText();
        JsonNode scored = read(mvc.perform(put(BASE + "/assessments/" + assessmentId + "/scores/" + dimensionId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":88,\"evidence\":\"校赛第 2 名（人工评价）\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(scored.get("score").decimalValue()).isEqualByComparingTo("88");
        assertThat(scored.get("level").asText()).isEqualTo("STRONG");
        assertThat(scored.get("evidence").asText()).contains("人工评价");

        JsonNode confirmed = read(mvc.perform(post(BASE + "/assessments/" + assessmentId + "/confirm")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"本学期测评确认\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(confirmed.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(confirmed.get("assessedCount").asInt()).isEqualTo(1);
        assertThat(confirmed.get("overall").decimalValue()).isEqualByComparingTo("88");

        mvc.perform(post(BASE + "/assessments/" + assessmentId + "/confirm")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ABILITY_ASSESSMENT_CONFIRMED"));
        mvc.perform(put(BASE + "/assessments/" + assessmentId + "/scores/" + dimensionId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"score\":60}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ABILITY_ASSESSMENT_CONFIRMED"));
    }

    @Test
    void onlyAssessorsCanReadOtherPersonReport() throws Exception {
        String termId = createTerm();
        String member = memberToken();
        String other = createAccount(newUsername("abilityother"), "他人", "MEMBER", "SELF").get("personId").asText();

        mvc.perform(get(BASE + "/persons/" + other).param("termId", termId)
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/me").param("termId", termId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void periodAndMethodAreValidated() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        String username = newUsername("abilitybad");
        String personId = createAccount(username, "参数校验", "MEMBER", "SELF").get("personId").asText();
        String member = loginToken(username, TEST_PASSWORD);

        mvc.perform(post(BASE + "/assessments").param("personId", personId).param("termId", termId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(LocalDate.now().toString(), LocalDate.now().minusDays(1).toString(), "AUTO")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ABILITY_PERIOD_INVALID"));
        mvc.perform(post(BASE + "/assessments").param("personId", personId).param("termId", termId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(LocalDate.now().minusDays(1).toString(), LocalDate.now().toString(), "GUESS")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ABILITY_METHOD_INVALID"));
        mvc.perform(get(BASE + "/me").param("termId", "00000000-0000-0000-0000-000000000000")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String body(String start, String end, String method) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("periodStart", start);
        body.put("periodEnd", end);
        body.put("method", method);
        body.put("note", "自动生成后补人工评价");
        return objectMapper.writeValueAsString(body);
    }

    private String createTerm() throws Exception {
        String code = newUsername("term");
        return read(mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"能力测评学期\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String mentorToken() throws Exception {
        String username = newUsername("abilitymentor");
        createAccount(username, "能力导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        String username = newUsername("abilitymember");
        createAccount(username, "能力会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }
}