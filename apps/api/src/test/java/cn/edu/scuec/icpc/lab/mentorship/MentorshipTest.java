package cn.edu.scuec.icpc.lab.mentorship;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** WP-P1-10 验收（FR-16 / BR-09 / AT-05）：拔高上限、普及区间提示、双向选择与指导记录。 */
class MentorshipTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/mentorship";

    @Test
    void biaogaoGroupBlocksFourthMentee_BR09_AT05() throws Exception {
        String termId = createTerm();
        String assessor = assessorToken();
        String mentor = createPerson("师傅甲");

        mvc.perform(post(BASE + "/groups").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(groupBody(termId, "BIAOGAO", "拔高一组", mentor, 4)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MENTOR_CAPACITY_INVALID"));

        String groupId = read(mvc.perform(post(BASE + "/groups").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(groupBody(termId, "BIAOGAO", "拔高一组", mentor, null)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();

        for (int i = 0; i < 3; i++) {
            String mentee = createPerson("拔高徒弟" + i);
            requestMentee(assessor, groupId, mentee).andExpect(status().isOk());
        }

        String fourth = createPerson("第四名徒弟");
        requestMentee(assessor, groupId, fourth)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MENTOR_CAPACITY_EXCEEDED"));

        JsonNode groups = read(mvc.perform(get(BASE + "/groups").param("termId", termId)
                        .header("Authorization", "Bearer " + assessor))
                .andExpect(status().isOk()).andReturn());
        JsonNode group = groups.get(0);
        assertThat(group.get("activeCount").asInt()).isEqualTo(3);
        assertThat(group.get("warnings").toString()).contains("已满");
    }

    @Test
    void pujiGroupWarnsWhenBelowSuggestedRange() throws Exception {
        String termId = createTerm();
        String assessor = assessorToken();
        String mentor = createPerson("普及教练");

        mvc.perform(post(BASE + "/groups").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(groupBody(termId, "PUJI", "普及一组", mentor, null)))
                .andExpect(status().isOk());

        JsonNode groups = read(mvc.perform(get(BASE + "/groups").param("kind", "PUJI")
                        .header("Authorization", "Bearer " + assessor))
                .andExpect(status().isOk()).andReturn());
        assertThat(groups.get(0).get("warnings").toString()).contains("少于建议的 5–7 人");
    }

    @Test
    void twoWaySelectionThenMentoringLogs() throws Exception {
        String termId = createTerm();
        String assessor = assessorToken();
        String mentorName = "师傅乙";
        String mentor = createPerson(mentorName);
        String menteeUsername = newUsername("mentee");
        String mentee = createAccount(menteeUsername, "新生甲", "MEMBER", "SELF").get("personId").asText();
        String menteeToken = loginToken(menteeUsername, TEST_PASSWORD);

        String groupId = read(mvc.perform(post(BASE + "/groups").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(groupBody(termId, "BIAOGAO", "拔高二组", mentor, null)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();

        String assignmentId = read(requestMentee(menteeToken, groupId, mentee)
                .andExpect(status().isOk()).andReturn()).get("id").asText();

        mvc.perform(post(BASE + "/assignments/" + assignmentId + "/logs").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"MENTORING\",\"content\":\"提前记录\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MENTOR_ASSIGNMENT_STATE_INVALID"));

        JsonNode accepted = read(mvc.perform(post(BASE + "/assignments/" + assignmentId + "/respond")
                        .header("Authorization", "Bearer " + menteeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"ACCEPT\",\"note\":\"同意\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(accepted.get("status").asText()).isEqualTo("ACCEPTED");

        mvc.perform(post(BASE + "/assignments/" + assignmentId + "/respond")
                        .header("Authorization", "Bearer " + menteeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"ACCEPT\"}"))
                .andExpect(status().isConflict());

        JsonNode confirmed = read(mvc.perform(post(BASE + "/assignments/" + assignmentId + "/confirm")
                        .header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"确认师徒关系\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(confirmed.get("status").asText()).isEqualTo("CONFIRMED");

        JsonNode log = read(mvc.perform(post(BASE + "/assignments/" + assignmentId + "/logs")
                        .header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"MENTORING\",\"content\":\"讲解了线段树\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(log.get("kind").asText()).isEqualTo("MENTORING");

        JsonNode logs = read(mvc.perform(get(BASE + "/assignments/" + assignmentId + "/logs")
                        .header("Authorization", "Bearer " + menteeToken))
                .andExpect(status().isOk()).andReturn());
        assertThat(logs).hasSize(1);
    }

    @Test
    void memberCannotCreateGroupOrConfirm() throws Exception {
        String termId = createTerm();
        String member = memberToken();
        String mentor = createPerson("师傅丙");

        mvc.perform(post(BASE + "/groups").header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(groupBody(termId, "BIAOGAO", "非法分组", mentor, null)))
                .andExpect(status().isForbidden());

        String assessor = assessorToken();
        String groupId = read(mvc.perform(post(BASE + "/groups").header("Authorization", "Bearer " + assessor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(groupBody(termId, "PUJI", "普及二组", mentor, null)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        mvc.perform(post(BASE + "/groups/" + groupId + "/assignments").header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"menteePersonId\":\"" + createPerson("他人") + "\"}"))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- 辅助

    private org.springframework.test.web.servlet.ResultActions requestMentee(String token, String groupId,
            String mentee) throws Exception {
        return mvc.perform(post(BASE + "/groups/" + groupId + "/assignments")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"menteePersonId\":\"" + mentee + "\",\"note\":\"双向选择\"}"));
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String groupBody(String termId, String kind, String name, String mentor, Integer capacity)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termId", termId);
        body.put("kind", kind);
        body.put("name", name);
        body.put("mentorPersonId", mentor);
        body.put("capacity", capacity);
        body.put("note", "按 BR-08/BR-09 组建");
        return objectMapper.writeValueAsString(body);
    }

    private String createTerm() throws Exception {
        String code = newUsername("mterm");
        return read(mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"师徒学期\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String createPerson(String displayName) throws Exception {
        String username = newUsername("mp");
        return createAccount(username, displayName, "MEMBER", "SELF").get("personId").asText();
    }

    private String assessorToken() throws Exception {
        String username = newUsername("mentorassess");
        createAccount(username, "师徒导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        String username = newUsername("mentormember");
        createAccount(username, "师徒会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }
}