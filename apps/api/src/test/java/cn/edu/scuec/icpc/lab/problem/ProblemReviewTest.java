package cn.edu.scuec.icpc.lab.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P1-01 验收（FR-42）：题目状态机 DRAFT→PENDING_REVIEW→APPROVED/RETURNED、
 * 禁止自审、退回必须留意见、修订必须留原因并保留版本快照。
 */
class ProblemReviewTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/problems";

    @Test
    void newProblemStartsDraftAndNeedsIndependentReview() throws Exception {
        String admin = adminToken();
        String mentor = mentorToken();
        String member = memberToken();
        String title = "审核流程题 " + newUsername("r");
        JsonNode created = createProblem(admin, title, "CODEFORCES", rootCategories(admin).get(0));
        String id = created.get("id").asText();
        assertThat(created.get("reviewStatus").asText()).isEqualTo("DRAFT");
        assertThat(created.get("versionNo").asInt()).isEqualTo(1);

        // 会员无 problem:write，不能提交
        mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());

        // 草稿不得直接审核
        mvc.perform(post(BASE + "/" + id + "/review").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROBLEM_STATE_INVALID"));

        mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("PENDING_REVIEW"));

        // 重复提交被拒绝
        mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROBLEM_STATE_INVALID"));

        // 创建人不得自审（I-07）
        mvc.perform(post(BASE + "/" + id + "/review").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_REVIEW_DENIED"));

        mvc.perform(post(BASE + "/" + id + "/review").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"comment\":\"字段完整\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("APPROVED"))
                .andExpect(jsonPath("$.versionNo").value(1));
    }

    @Test
    void returnNeedsCommentThenResubmit() throws Exception {
        String admin = adminToken();
        String mentor = mentorToken();
        JsonNode created = createProblem(admin, "退回题 " + newUsername("b"), "CODEFORCES", rootCategories(admin).get(0));
        String id = created.get("id").asText();
        submit(admin, id);

        mvc.perform(post(BASE + "/" + id + "/review").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"RETURN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PROBLEM_REVIEW_COMMENT_REQUIRED"));

        mvc.perform(post(BASE + "/" + id + "/review").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"RETURN\",\"comment\":\"缺少题意摘要\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("RETURNED"));

        mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("PENDING_REVIEW"));
    }

    @Test
    void approvedRevisionNeedsReasonAndKeepsVersionHistory() throws Exception {
        String admin = adminToken();
        String mentor = mentorToken();
        List<String> categories = rootCategories(admin);
        JsonNode created = createProblem(admin, "修订留痕题 " + newUsername("v"), "CODEFORCES", categories.get(0));
        String id = created.get("id").asText();
        submit(admin, id);
        approve(mentor, id);

        // 已审核题目的修订必须说明原因（FR-42 / DOM-14 口径）
        mvc.perform(put(BASE + "/" + id).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(problemBody(created.get("title").asText(), "CODEFORCES", categories.get(1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PROBLEM_REVISION_REASON_REQUIRED"));

        mvc.perform(put(BASE + "/" + id).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(problemBody(created.get("title").asText(), "CODEFORCES", categories.get(1), "主算法改为分类二")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNo").value(2))
                .andExpect(jsonPath("$.reviewStatus").value("PENDING_REVIEW"));

        MvcResult versions = mvc.perform(get(BASE + "/" + id + "/versions")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = read(versions);
        assertThat(body.size()).isEqualTo(2);
        assertThat(body.get(0).get("versionNo").asInt()).isEqualTo(2);
        assertThat(body.get(0).get("reason").asText()).isEqualTo("主算法改为分类二");
        assertThat(body.get(1).get("versionNo").asInt()).isEqualTo(1);
        assertThat(body.get(1).get("reason").asText()).isEqualTo("创建题目");
    }

    @Test
    void invalidDecisionIsRejected() throws Exception {
        String admin = adminToken();
        String mentor = mentorToken();
        String id = createProblem(admin, "非法决定题 " + newUsername("d"), "CODEFORCES",
                rootCategories(admin).get(0)).get("id").asText();
        submit(admin, id);
        mvc.perform(post(BASE + "/" + id + "/review").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"MAYBE\",\"comment\":\"随便\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DECISION"));
    }

    // ------------------------------------------------------------------ 辅助

    private String mentorToken() throws Exception {
        String username = newUsername("mentor");
        createAccount(username, "审核导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        return becomeMember("guard", "MEMBER").token();
    }

    private void submit(String token, String id) throws Exception {
        mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private void approve(String token, String id) throws Exception {
        mvc.perform(post(BASE + "/" + id + "/review").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"comment\":\"通过\"}"))
                .andExpect(status().isOk());
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private List<String> rootCategories(String token) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/algorithm-categories").param("includeInactive", "false")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = read(result);
        assertThat(body.size()).isGreaterThanOrEqualTo(2);
        return List.of(body.get(0).get("id").asText(), body.get(1).get("id").asText());
    }

    private JsonNode createProblem(String token, String title, String source, String categoryId) throws Exception {
        MvcResult result = mvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(problemBody(title, source, categoryId)))
                .andExpect(status().isOk())
                .andReturn();
        return read(result);
    }

    private String problemBody(String title, String source, String categoryId) {
        return problemBody(title, source, categoryId, null);
    }

    private String problemBody(String title, String source, String categoryId, String reason) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("title", title);
        body.put("source", source);
        ArrayNode algorithms = body.putArray("algorithms");
        algorithms.addObject().put("categoryId", categoryId).put("primary", true);
        if (reason != null) {
            body.put("reason", reason);
        }
        return body.toString();
    }
}