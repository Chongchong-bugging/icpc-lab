package cn.edu.scuec.icpc.lab.problemset;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** FR-08：题单按对象分配、发布后冻结、保留已发布版本。 */
class ProblemSetTest extends ApiTestSupport {

    @Test
    void publishedSetFreezesVersionAndIsVisibleToAssignedTeam() throws Exception {
        String admin = adminToken();
        String president = loginTokenAs("PRESIDENT");
        String termId = createTerm(admin);
        String problemId = createProblem(admin);
        MemberSession captain = becomeMember("pset", "MEMBER");
        String teamId = createTeam(captain.token(), termId, captain.personId().toString());

        MvcResult created = mvc.perform(post("/api/v1/problem-sets")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "termId", termId,
                                "name", "寒假题单 " + UUID.randomUUID(),
                                "description", "基础训练",
                                "problemIds", List.of(problemId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DRAFT")))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andReturn();
        String setId = read(created).get("id").asText();

        mvc.perform(post("/api/v1/problem-sets/" + setId + "/publish")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"首版发布\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PUBLISHED")))
                .andExpect(jsonPath("$.publishedAt").exists());

        mvc.perform(post("/api/v1/problem-sets/" + setId + "/assignments")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetType", "TEAM", "targetId", teamId, "note", "队伍作业"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetName").exists());

        mvc.perform(get("/api/v1/problem-sets/mine").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id", is(setId)));

        mvc.perform(get("/api/v1/problem-sets/" + setId + "/versions")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].versionNo", is(1)))
                .andExpect(jsonPath("$[0].reason", is("首版发布")));

        mvc.perform(put("/api/v1/problem-sets/" + setId)
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"改名\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("PROBLEM_SET_PUBLISHED")));
    }

    @Test
    void assignmentsAreUniqueAndMemberCannotManageSets() throws Exception {
        String admin = adminToken();
        String president = loginTokenAs("PRESIDENT");
        String termId = createTerm(admin);
        String problemId = createProblem(admin);
        MemberSession member = becomeMember("pset2", "MEMBER");

        MvcResult created = mvc.perform(post("/api/v1/problem-sets")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "termId", termId,
                                "name", "个人题单 " + UUID.randomUUID(),
                                "problemIds", List.of(problemId)))))
                .andExpect(status().isOk())
                .andReturn();
        String setId = read(created).get("id").asText();

        String body = objectMapper.writeValueAsString(Map.of(
                "targetType", "PERSON", "targetId", member.personId().toString(), "note", "个人"));
        mvc.perform(post("/api/v1/problem-sets/" + setId + "/assignments")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/problem-sets/" + setId + "/assignments")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("PROBLEM_SET_ASSIGNMENT_EXISTS")));

        mvc.perform(post("/api/v1/problem-sets")
                        .header("Authorization", "Bearer " + member.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("termId", termId, "name", "越权题单"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/problem-sets").header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/problem-sets"))
                .andExpect(status().isUnauthorized());
    }

    private String loginTokenAs(String roleCode) throws Exception {
        String username = newUsername(roleCode.toLowerCase());
        createAccount(username, roleCode + " 用户", roleCode, "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String createTerm(String admin) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "code", "T" + UUID.randomUUID().toString().substring(0, 8),
                                "name", "学期 " + UUID.randomUUID().toString().substring(0, 6)))))
                .andExpect(status().isOk())
                .andReturn();
        return read(result).get("id").asText();
    }

    private String createProblem(String admin) throws Exception {
        MvcResult categories = mvc.perform(get("/api/v1/algorithm-categories?includeInactive=false")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = read(categories);
        JsonNode leaf = null;
        for (JsonNode node : list) {
            if (node.get("code").asText().equals("DP")) {
                leaf = node;
            }
        }
        String categoryId = (leaf == null ? list.get(0) : leaf).get("id").asText();
        Map<String, Object> algorithm = Map.of("categoryId", categoryId, "primary", true);
        MvcResult result = mvc.perform(post("/api/v1/problems")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "题 " + UUID.randomUUID().toString().substring(0, 6),
                                "source", "Codeforces",
                                "algorithms", List.of(algorithm)))))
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

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}