package cn.edu.scuec.icpc.lab.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
 * WP-P1-03 验收：多维组合检索、完成状态口径与个人保存视图（FR-44 / DATA-09 / Q-P1-02）。
 */
class ProblemSearchTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/problems";

    @Test
    void readersOnlySeeApprovedProblemsWhileEditorsSeeDrafts_FR42_FR44() throws Exception {
        String admin = adminToken();
        String mentor = mentorToken();
        List<String> categories = rootCategories(admin);
        String keyword = "SEARCH" + newUsername("k").replaceAll("[^0-9a-zA-Z]", "");

        String approved = createProblem(admin, keyword + " 已审", "CODEFORCES", categories.get(0), "EASY", null);
        String draft = createProblem(admin, keyword + " 草稿", "CODEFORCES", categories.get(0), "HARD", null);
        submit(admin, approved);
        review(mentor, approved, "APPROVE", null);

        String member = becomeMember("reader", "MEMBER").token();
        mvc.perform(get(BASE + "/search").param("keyword", keyword).header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(approved));

        mvc.perform(get(BASE + "/search").param("keyword", keyword).header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));

        assertThat(draft).isNotEqualTo(approved);
    }

    @Test
    void completionFilterFollowsCountedTaskCompletion_Q_P1_02() throws Exception {
        String admin = adminToken();
        List<String> categories = rootCategories(admin);
        String keyword = "DONE" + newUsername("k").replaceAll("[^0-9a-zA-Z]", "");
        String id = createProblem(admin, keyword + " 题", "ATCODER", categories.get(0), "MEDIUM", null);
        submit(admin, id);
        review(mentorToken(), id, "APPROVE", null);

        String member = becomeMember("done", "MEMBER").token();
        mvc.perform(get(BASE + "/search").param("keyword", keyword).param("completed", "true")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        mvc.perform(get(BASE + "/search").param("keyword", keyword).param("completed", "false")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void savedViewsArePersonalAndNameIsUnique_FR44() throws Exception {
        String first = becomeMember("viewer", "MEMBER").token();
        String second = becomeMember("other", "MEMBER").token();
        String name = "我的视图 " + newUsername("v");

        mvc.perform(post(BASE + "/views").header("Authorization", "Bearer " + first)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"filtersJson\":\"{\\\"difficulty\\\":\\\"EASY\\\"}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name));

        MvcResult listed = mvc.perform(get(BASE + "/views").header("Authorization", "Bearer " + first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn();
        String viewId = read(listed).get(0).get("id").asText();

        mvc.perform(post(BASE + "/views").header("Authorization", "Bearer " + first)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"filtersJson\":\"{}\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROBLEM_VIEW_EXISTS"));

        mvc.perform(post(BASE + "/views").header("Authorization", "Bearer " + first)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + " 非法\",\"filtersJson\":\"not-json\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PROBLEM_VIEW_INVALID"));

        mvc.perform(get(BASE + "/views").header("Authorization", "Bearer " + second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mvc.perform(delete(BASE + "/views/" + viewId).header("Authorization", "Bearer " + second))
                .andExpect(status().isForbidden());

        mvc.perform(delete(BASE + "/views/" + viewId).header("Authorization", "Bearer " + first))
                .andExpect(status().isNoContent());
        mvc.perform(get(BASE + "/views").header("Authorization", "Bearer " + first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void otherPersonsCompletionNeedsReportScope_ENG07() throws Exception {
        String member = becomeMember("scope", "MEMBER").token();
        String other = becomeMember("target", "MEMBER").personId().toString();

        mvc.perform(get(BASE + "/search").param("personId", other).header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());

        String president = presidentToken();
        mvc.perform(get(BASE + "/search").param("personId", other).header("Authorization", "Bearer " + president))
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
        assertThat(nodes.size()).isGreaterThanOrEqualTo(2);
        return List.of(nodes.get(0).get("id").asText(), nodes.get(1).get("id").asText());
    }

    private String createProblem(String token, String title, String source, String categoryId, String difficulty,
                                 String tagId) throws Exception {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("title", title);
        body.put("source", source);
        body.put("difficulty", difficulty);
        ObjectNode algorithm = objectMapper.createObjectNode();
        algorithm.put("categoryId", categoryId);
        algorithm.put("primary", true);
        body.set("algorithms", objectMapper.createArrayNode().add(algorithm));
        if (tagId != null) {
            body.set("tagIds", objectMapper.createArrayNode().add(tagId));
        }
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
        JsonNode account = createAccount(username, "题库导师", "MENTOR", "GLOBAL");
        assertThat(account.get("personId").asText()).isNotBlank();
        return loginToken(username, TEST_PASSWORD);
    }

    private String presidentToken() throws Exception {
        String username = newUsername("president");
        createAccount(username, "会长", "PRESIDENT", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }
}