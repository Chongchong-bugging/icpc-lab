package cn.edu.scuec.icpc.lab.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P1-04 验收：算法统计、训练覆盖率、薄弱知识点与人员下钻（FR-43；无训练数据时「未评估」）。
 */
class ProblemStatsTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/problems";

    @Test
    void withoutTrainingDataStatsAreMarkedUnassessed_FR43() throws Exception {
        String member = becomeMember("nostat", "MEMBER").token();
        MvcResult result = mvc.perform(get(BASE + "/stats").header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assessed").value(false))
                .andExpect(jsonPath("$.weak.length()").value(0))
                .andReturn();
        JsonNode stats = read(result);
        assertThat(stats.get("personId").asText()).isNotBlank();
        assertThat(stats.get("categories").isArray()).isTrue();
    }

    @Test
    void statsCountApprovedProblemsPerCategoryAndCoverage_FR43() throws Exception {
        String admin = adminToken();
        String categoryId = rootCategories(admin).get(0);
        String problemId = createProblem(admin, "统计题 " + newUsername("s"), categoryId, "EASY");
        submit(admin, problemId);
        review(mentorToken(), problemId, "APPROVE", null);

        String member = becomeMember("stat", "MEMBER").token();
        MvcResult result = mvc.perform(get(BASE + "/stats").param("categoryId", categoryId)
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProblems").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andReturn();
        JsonNode stats = read(result);
        assertThat(stats.get("categories").size()).isEqualTo(1);
        JsonNode category = stats.get("categories").get(0);
        assertThat(category.get("total").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(category.get("completed").asInt()).isZero();
        assertThat(category.get("rate").asDouble()).isZero();
        if (stats.hasNonNull("coverage")) {
            assertThat(stats.get("coverage").asDouble()).isBetween(0.0, 1.0);
        }
    }

    @Test
    void personDrillDownNeedsCategoryAndReturnsList_FR43() throws Exception {
        String admin = adminToken();
        String categoryId = rootCategories(admin).get(0);
        String member = becomeMember("drill", "MEMBER").token();

        mvc.perform(get(BASE + "/stats/persons").header("Authorization", "Bearer " + member))
                .andExpect(status().isBadRequest());

        mvc.perform(get(BASE + "/stats/persons").param("categoryId", categoryId)
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void statsForOtherPersonRequiresReportScope_ENG07() throws Exception {
        String member = becomeMember("statself", "MEMBER").token();
        String other = becomeMember("statother", "MEMBER").personId().toString();

        mvc.perform(get(BASE + "/stats").param("personId", other).header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());

        String president = presidentToken();
        mvc.perform(get(BASE + "/stats").param("personId", other).header("Authorization", "Bearer " + president))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private List<String> rootCategories(String token) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/algorithm-categories").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        ArrayNode nodes = (ArrayNode) read(result);
        assertThat(nodes.size()).isGreaterThanOrEqualTo(1);
        return List.of(nodes.get(0).get("id").asText());
    }

    private String createProblem(String token, String title, String categoryId, String difficulty) throws Exception {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("title", title);
        body.put("source", "CODEFORCES");
        body.put("difficulty", difficulty);
        ObjectNode algorithm = objectMapper.createObjectNode();
        algorithm.put("categoryId", categoryId);
        algorithm.put("primary", true);
        body.set("algorithms", objectMapper.createArrayNode().add(algorithm));
        MvcResult result = mvc.perform(post(BASE).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isOk())
                .andReturn();
        return read(result).get("id").asText();
    }

    private void submit(String token, String problemId) throws Exception {
        mvc.perform(post(BASE + "/" + problemId + "/submit").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private void review(String token, String problemId, String decision, String comment) throws Exception {
        String body = comment == null
                ? "{\"decision\":\"" + decision + "\"}"
                : "{\"decision\":\"" + decision + "\",\"comment\":\"" + comment + "\"}";
        mvc.perform(post(BASE + "/" + problemId + "/review").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private String mentorToken() throws Exception {
        String username = newUsername("mentor");
        createAccount(username, "题库导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String presidentToken() throws Exception {
        String username = newUsername("president");
        createAccount(username, "会长", "PRESIDENT", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }
}