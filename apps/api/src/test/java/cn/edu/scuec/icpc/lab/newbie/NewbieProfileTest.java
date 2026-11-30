package cn.edu.scuec.icpc.lab.newbie;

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

/** WP-P1-09 验收（FR-16 / FR-17）：潜力评价、内部选拔与非竞赛发展记录。 */
class NewbieProfileTest extends ApiTestSupport {

    private static final String BASE = "/api/v1";

    @Test
    void evaluationValidatesLevelAndRejectsDuplicateBySameEvaluator() throws Exception {
        String termId = createTerm();
        String newbie = createPerson("新生甲");
        String assessor = assessorToken();

        mvc.perform(post(BASE + "/newbies/" + newbie + "/evaluations").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(evaluationBody(termId, "SUPER", "拔尖")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWBIE_EVALUATION_INVALID"));

        JsonNode saved = read(mvc.perform(post(BASE + "/newbies/" + newbie + "/evaluations")
                        .header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(evaluationBody(termId, "HIGH", "潜力突出")))
                .andExpect(status().isOk()).andReturn());
        assertThat(saved.get("potentialLevel").asText()).isEqualTo("HIGH");

        mvc.perform(post(BASE + "/newbies/" + newbie + "/evaluations").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(evaluationBody(termId, "NORMAL", "重复评价")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NEWBIE_EVALUATION_EXISTS"));

        JsonNode potential = read(mvc.perform(get(BASE + "/newbies/" + newbie + "/potential")
                        .param("termId", termId).header("Authorization", "Bearer " + assessor))
                .andExpect(status().isOk()).andReturn());
        assertThat(potential.get("evaluations")).hasSize(1);
    }

    @Test
    void selectionConfirmMarksRecommendedTopEntries() throws Exception {
        String termId = createTerm();
        String assessor = assessorToken();
        String minister = ministerToken();

        String selectionId = read(mvc.perform(post(BASE + "/newbie-selections")
                        .header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(selectionBody(termId, "第一学期选拔")))
                .andExpect(status().isOk()).andReturn()).get("id").asText();

        String first = createPerson("选拔第一");
        String second = createPerson("选拔第二");
        addEntry(assessor, selectionId, first, 1).andExpect(status().isOk());
        addEntry(assessor, selectionId, second, 2).andExpect(status().isOk());
        addEntry(assessor, selectionId, first, 3)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NEWBIE_SELECTION_ENTRY_EXISTS"));

        mvc.perform(post(BASE + "/newbie-selections/" + selectionId + "/confirm")
                        .header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"applyRecommended\":true}"))
                .andExpect(status().isForbidden());

        JsonNode confirmed = read(mvc.perform(post(BASE + "/newbie-selections/" + selectionId + "/confirm")
                        .header("Authorization", "Bearer " + minister)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"applyRecommended\":true,\"note\":\"按 BR-08 选取\"}"))
                .andExpect(status().isOk()).andReturn());
        JsonNode entries = confirmed.get("entries");
        assertThat(entries).hasSize(2);
        for (JsonNode entry : entries) {
            assertThat(entry.get("selected").asBoolean()).isTrue();
        }
    }

    @Test
    void developmentRecordsRequireContentAndStayPerPerson() throws Exception {
        String termId = createTerm();
        String newbie = createPerson("新生乙");
        String assessor = assessorToken();

        mvc.perform(post(BASE + "/newbies/" + newbie + "/developments").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(developmentBody(termId, "开发部", "PROJECT", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEVELOPMENT_RECORD_INVALID"));

        mvc.perform(post(BASE + "/newbies/" + newbie + "/developments").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(developmentBody(termId, "办公室", "SERVICE", "负责集训队报名材料整理")))
                .andExpect(status().isOk());

        JsonNode list = read(mvc.perform(get(BASE + "/newbies/" + newbie + "/developments")
                        .header("Authorization", "Bearer " + assessor))
                .andExpect(status().isOk()).andReturn());
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("category").asText()).isEqualTo("SERVICE");
    }

    @Test
    void selectionCreateRequiresTermAndName() throws Exception {
        String assessor = assessorToken();
        mvc.perform(post(BASE + "/newbie-selections").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWBIE_SELECTION_INVALID"));
    }

    // ---------------------------------------------------------------- 辅助

    private org.springframework.test.web.servlet.ResultActions addEntry(String token, String selectionId,
            String personId, int rankNo) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("personId", personId);
        body.put("rankNo", rankNo);
        body.put("score", 90 - rankNo);
        return mvc.perform(post(BASE + "/newbie-selections/" + selectionId + "/entries")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    private String evaluationBody(String termId, String level, String comment) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termId", termId);
        body.put("potentialLevel", level);
        body.put("comment", comment);
        body.put("department", "培训部");
        return objectMapper.writeValueAsString(body);
    }

    private String selectionBody(String termId, String name) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termId", termId);
        body.put("name", name);
        body.put("heldOn", LocalDate.now().toString());
        body.put("note", "内部选拔赛");
        return objectMapper.writeValueAsString(body);
    }

    private String developmentBody(String termId, String department, String category, String content) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termId", termId);
        body.put("department", department);
        body.put("category", category);
        body.put("content", content);
        body.put("recordDate", LocalDate.now().toString());
        return objectMapper.writeValueAsString(body);
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String createTerm() throws Exception {
        String code = newUsername("nterm");
        return read(mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"新生档案学期\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String createPerson(String displayName) throws Exception {
        String username = newUsername("np");
        return createAccount(username, displayName, "MEMBER", "SELF").get("personId").asText();
    }

    private String assessorToken() throws Exception {
        String username = newUsername("newbieassess");
        createAccount(username, "新生导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String ministerToken() throws Exception {
        String username = newUsername("newbieminister");
        createAccount(username, "新生部长", "MINISTER", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }
}