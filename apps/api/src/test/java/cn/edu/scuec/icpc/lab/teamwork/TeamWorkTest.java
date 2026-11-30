package cn.edu.scuec.icpc.lab.teamwork;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** FR-20 团队分工与能力报告；FR-22 模拟赛阵容、会议/复盘与检查清单。 */
class TeamWorkTest extends ApiTestSupport {

    @Test
    void divisionAssignsCategoriesAndReportShowsCoverage() throws Exception {
        String president = loginTokenAs("PRESIDENT");
        MemberSession captain = becomeMember("tw", "MEMBER");
        MemberSession teammate = becomeMember("tw2", "MEMBER");
        String termId0 = createTerm();
        String teamId = createTeam(captain.token(), termId0, captain.personId().toString());
        addMember(president, teamId, teammate.personId().toString());

        List<String> categories = categories(president);
        mvc.perform(post("/api/v1/teams/" + teamId + "/divisions")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "personId", captain.personId().toString(),
                                "categoryIds", categories.subList(0, 2),
                                "note", "队长负责图论与 DP"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mvc.perform(get("/api/v1/teams/" + teamId + "/report")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount", is(2)))
                .andExpect(jsonPath("$.divisionComplete", is(false)))
                .andExpect(jsonPath("$.warnings", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.members[0].categories").isArray());

        mvc.perform(post("/api/v1/teams/" + teamId + "/divisions")
                        .header("Authorization", "Bearer " + teammate.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "personId", teammate.personId().toString(),
                                "categoryIds", List.of(categories.get(2))))))
                .andExpect(status().isForbidden());
    }

    @Test
    void mockRecordsRosterChecklistAndMeetingAnalysis() throws Exception {
        String president = loginTokenAs("PRESIDENT");
        MemberSession captain = becomeMember("twm", "MEMBER");
        MemberSession teammate = becomeMember("twm2", "MEMBER");
        String termId0 = createTerm();
        String teamId = createTeam(captain.token(), termId0, captain.personId().toString());
        addMember(president, teamId, teammate.personId().toString());
        String termId = createTerm();

        Map<String, Boolean> checklist = new LinkedHashMap<>();
        checklist.put("编译环境", true);
        checklist.put("模板与打印", false);
        MvcResult created = mvc.perform(post("/api/v1/team-mock-sessions")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mockBody(
                                termId,
                                teamId,
                                List.of(captain.personId().toString(), teammate.personId().toString()),
                                checklist,
                                false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formationSize", is(2)))
                .andExpect(jsonPath("$.warnings", hasSize(2)))
                .andReturn();
        JsonNode body = read(created);
        String mockId = body.get("id").asText();

        mvc.perform(put("/api/v1/team-mock-sessions/" + mockId + "/notes")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "analysisNote", "赛后分析：交互题先写暴力对拍",
                                "reviewNote", "复盘完成"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysisNote", is("赛后分析：交互题先写暴力对拍")));

        mvc.perform(get("/api/v1/team-mock-sessions?teamId=" + teamId)
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        // 阵容与当前队伍不一致时给出提示（历史阵容按 FR-22 保留）
        mvc.perform(post("/api/v1/team-mock-sessions")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "termId", termId,
                                "teamId", teamId,
                                "name", "另一场",
                                "heldAt", Instant.now().toString(),
                                "completed", true,
                                "fullMatch", true,
                                "formation", List.of(captain.personId().toString())))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0]").exists());

        mvc.perform(post("/api/v1/team-mock-sessions")
                        .header("Authorization", "Bearer " + captain.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "termId", termId,
                                "teamId", teamId,
                                "name", "越权",
                                "heldAt", Instant.now().toString()))))
                .andExpect(status().isForbidden());
    }

    private String loginTokenAs(String roleCode) throws Exception {
        String username = newUsername(roleCode.toLowerCase());
        createAccount(username, roleCode + " 用户", roleCode, "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String createTerm() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "code", "T" + UUID.randomUUID().toString().substring(0, 8),
                                "name", "学期 " + UUID.randomUUID().toString().substring(0, 6)))))
                .andExpect(status().isOk())
                .andReturn();
        return read(result).get("id").asText();
    }

    private String createTeam(String captainToken, String termId, String captainPersonId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/teams")
                        .header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "队 " + UUID.randomUUID().toString().substring(0, 6),
                                "code", "T" + UUID.randomUUID().toString().substring(0, 6),
                                "seasonTermId", termId,
                                "captainPersonId", captainPersonId))))
                .andExpect(status().isOk())
                .andReturn();
        return read(result).get("id").asText();
    }

    private void addMember(String actorToken, String teamId, String personId) throws Exception {
        mvc.perform(post("/api/v1/teams/" + teamId + "/members")
                        .header("Authorization", "Bearer " + actorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "personId", personId, "reason", "补充队员"))))
                .andExpect(status().isOk());
    }

    private List<String> categories(String actorToken) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/algorithm-categories?includeInactive=false")
                        .header("Authorization", "Bearer " + actorToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = read(result);
        List<String> ids = new java.util.ArrayList<>();
        for (JsonNode node : list) {
            ids.add(node.get("id").asText());
        }
        return ids;
    }

    private Map<String, Object> mockBody(
            String termId, String teamId, List<String> formation, Map<String, Boolean> checklist, boolean fullMatch) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("termId", termId);
        body.put("teamId", teamId);
        body.put("name", "模拟赛 " + UUID.randomUUID().toString().substring(0, 6));
        body.put("heldAt", Instant.now().toString());
        body.put("completed", true);
        body.put("fullMatch", fullMatch);
        body.put("formation", formation);
        body.put("checklist", checklist);
        body.put("meetingNote", "赛前分工与热身题");
        body.put("analysisNote", "赛中卡在交互题");
        body.put("reviewNote", "复盘：加强交互题训练");
        return body;
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}