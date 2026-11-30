package cn.edu.scuec.icpc.lab.p2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** FR-32/33/34/35/36：资产、对外活动、会议换届、MBTI 与推荐。 */
class P2Test extends ApiTestSupport {

    @Test
    void assetLifecycleInventoryAndMissingRetiresIt() throws Exception {
        String secretary = loginToken(createAccount(newUsername("asset"), "资产干事", "OFFICE", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);
        String termId = createTerm();

        JsonNode asset = read(mvc.perform(post("/api/v1/assets")
                .header("Authorization", "Bearer " + secretary)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"A" + suffix() + "\",\"name\":\"测试显示器\","
                        + "\"category\":\"EQUIPMENT\",\"status\":\"IN_USE\"}")).andReturn());
        String assetId = asset.get("id").asText();
        assertThat(asset.get("status").asText()).isEqualTo("IN_USE");

        JsonNode inventory = read(mvc.perform(post("/api/v1/assets/inventories")
                .header("Authorization", "Bearer " + secretary)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"termId\":\"" + termId + "\",\"name\":\"期末盘点\"}")).andReturn());
        String inventoryId = inventory.get("id").asText();

        JsonNode line = read(mvc.perform(post("/api/v1/assets/inventories/" + inventoryId + "/lines")
                .header("Authorization", "Bearer " + secretary)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"assetId\":\"" + assetId + "\",\"state\":\"MISSING\",\"note\":\"找不到\"}"))
                .andReturn());
        assertThat(line.get("issues").asLong()).isEqualTo(1);

        JsonNode retired = read(mvc.perform(get("/api/v1/assets/" + assetId)
                .header("Authorization", "Bearer " + secretary)).andReturn());
        assertThat(retired.get("status").asText()).isEqualTo("RETIRED");

        read(mvc.perform(post("/api/v1/assets/inventories/" + inventoryId + "/close")
                .header("Authorization", "Bearer " + secretary)).andReturn());
        MvcResult again = mvc.perform(post("/api/v1/assets/inventories/" + inventoryId + "/close")
                .header("Authorization", "Bearer " + secretary)).andReturn();
        assertThat(again.getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void activityCannotBeRunnableWithoutSchoolApproval() throws Exception {
        String manager = loginToken(createAccount(newUsername("activity"), "活动干事", "OFFICE", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);
        String termId = createTerm();

        JsonNode activity = read(mvc.perform(post("/api/v1/activities")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"termId\":\"" + termId + "\",\"title\":\"高校联合赛\",\"purpose\":\"交流\"}"))
                .andReturn());
        String id = activity.get("id").asText();

        MvcResult early = mvc.perform(post("/api/v1/activities/" + id + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"schoolApprovalRef\":\"X-1\"}")).andReturn();
        assertThat(early.getResponse().getStatus()).isEqualTo(409);

        read(mvc.perform(post("/api/v1/activities/" + id + "/submit")
                .header("Authorization", "Bearer " + manager)).andReturn());

        MvcResult blocked = mvc.perform(post("/api/v1/activities/" + id + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andReturn();
        assertThat(blocked.getResponse().getStatus()).isEqualTo(409);
        assertThat(read(blocked).get("code").asText()).isEqualTo("ACTIVITY_SCHOOL_APPROVAL_REQUIRED");

        JsonNode approved = read(mvc.perform(post("/api/v1/activities/" + id + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"schoolApprovalRef\":\"校学〔2026〕12号\"}")).andReturn());
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");

        JsonNode finished = read(mvc.perform(post("/api/v1/activities/" + id + "/finish")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"summary\":\"顺利完成\"}")).andReturn());
        assertThat(finished.get("status").asText()).isEqualTo("FINISHED");
    }

    @Test
    void electionPublishesCandidatesCountsVotesAndRanksResults() throws Exception {
        String manager = loginToken(createAccount(newUsername("gov"), "换届干事", "OFFICE", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);
        String termId = createTerm();
        MemberSession voterA = becomeMember("vota", "MEMBER");
        MemberSession voterB = becomeMember("votb", "MEMBER");

        JsonNode election = read(mvc.perform(post("/api/v1/governance/elections")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"termId\":\"" + termId + "\",\"title\":\"2026 换届\"}")).andReturn());
        String electionId = election.get("id").asText();

        JsonNode candidateA = addCandidate(electionId, manager, voterA.personId());
        JsonNode candidateB = addCandidate(electionId, manager, voterB.personId());

        MvcResult voteEarly = mvc.perform(post("/api/v1/governance/elections/" + electionId + "/ballots")
                .header("Authorization", "Bearer " + voterA.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"candidateId\":\"" + candidateA.get("id").asText() + "\"}")).andReturn();
        assertThat(voteEarly.getResponse().getStatus()).isEqualTo(409);

        read(mvc.perform(post("/api/v1/governance/elections/" + electionId + "/publish")
                .header("Authorization", "Bearer " + manager)).andReturn());

        read(mvc.perform(post("/api/v1/governance/elections/" + electionId + "/ballots")
                .header("Authorization", "Bearer " + voterA.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"candidateId\":\"" + candidateA.get("id").asText() + "\"}")).andReturn());
        read(mvc.perform(post("/api/v1/governance/elections/" + electionId + "/ballots")
                .header("Authorization", "Bearer " + voterB.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"candidateId\":\"" + candidateB.get("id").asText() + "\"}")).andReturn());

        MvcResult duplicate = mvc.perform(post("/api/v1/governance/elections/" + electionId + "/ballots")
                .header("Authorization", "Bearer " + voterA.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"candidateId\":\"" + candidateB.get("id").asText() + "\"}")).andReturn();
        assertThat(duplicate.getResponse().getStatus()).isEqualTo(409);

        read(mvc.perform(post("/api/v1/governance/elections/" + electionId + "/close")
                .header("Authorization", "Bearer " + manager)).andReturn());
        JsonNode results = read(mvc.perform(get("/api/v1/governance/elections/" + electionId + "/results")
                .header("Authorization", "Bearer " + manager)).andReturn());
        assertThat(results).hasSize(2);
        assertThat(results.get(0).get("ranked").asInt()).isEqualTo(1);
        assertThat(results.get(1).get("ranked").asInt()).isEqualTo(2);
    }

    @Test
    void mbtiIsOptionalAndVisibilityScoped() throws Exception {
        MemberSession member = becomeMember("mbti", "MEMBER");
        String mentor = loginToken(createAccount(newUsername("mbtim"), "MBTI 导师", "MENTOR", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);

        read(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/v1/mbti/me")
                .header("Authorization", "Bearer " + member.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"intp\",\"note\":\"自愿填写\",\"visibleScope\":\"SELF\"}")).andReturn());

        MvcResult hidden = mvc.perform(get("/api/v1/mbti/persons/" + member.personId())
                .header("Authorization", "Bearer " + mentor)).andReturn();
        assertThat(hidden.getResponse().getStatus()).isEqualTo(403);
        assertThat(read(hidden).get("code").asText()).isEqualTo("MBTI_NOT_VISIBLE");

        read(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/v1/mbti/me")
                .header("Authorization", "Bearer " + member.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"INTP\",\"visibleScope\":\"ADVISOR\"}")).andReturn());
        JsonNode visible = read(mvc.perform(get("/api/v1/mbti/persons/" + member.personId())
                .header("Authorization", "Bearer " + mentor)).andReturn());
        assertThat(visible.get("type").asText()).isEqualTo("INTP");

        MvcResult invalid = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/v1/mbti/me")
                .header("Authorization", "Bearer " + member.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"XXXX\"}")).andReturn();
        assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void recommendationExplainsWeaknessAndHonoursManualHide() throws Exception {
        MemberSession member = becomeMember("rec", "MEMBER");
        String mentor = loginToken(createAccount(newUsername("recmentor"), "推荐导师", "MENTOR", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);
        String admin = adminToken();
        String categoryId = firstRootCategory(admin);
        String problemId = createApprovedProblem(admin, mentor, categoryId, "推荐题 " + suffix());

        JsonNode recommendation = read(mvc.perform(get("/api/v1/recommendations/me")
                .header("Authorization", "Bearer " + member.token())).andReturn());
        assertThat(recommendation.get("items")).isNotEmpty();
        assertThat(recommendation.get("items").get(0).get("reason").asText()).contains("完成率");

        read(mvc.perform(post("/api/v1/recommendations/adjustments")
                .header("Authorization", "Bearer " + mentor)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"personId\":\"" + member.personId() + "\",\"problemId\":\"" + problemId
                        + "\",\"action\":\"HIDE\",\"reason\":\"已布置为任务\"}")).andReturn());

        JsonNode afterHide = read(mvc.perform(get("/api/v1/recommendations/me")
                .header("Authorization", "Bearer " + member.token())).andReturn());
        boolean stillThere = false;
        for (JsonNode item : afterHide.get("items")) {
            if (problemId.equals(item.get("problemId").asText())) {
                stillThere = true;
            }
        }
        assertThat(stillThere).isFalse();
    }

    // ---- helpers ----

    private JsonNode addCandidate(String electionId, String token, UUID personId) throws Exception {
        JsonNode candidates = read(mvc.perform(post("/api/v1/governance/elections/" + electionId + "/candidates")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"personId\":\"" + personId + "\",\"statement\":\"愿意服务\"}")).andReturn());
        return candidates.get(candidates.size() - 1);
    }

    private String createTerm() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/org/terms")
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"T" + suffix() + "\",\"name\":\"P2 学期 " + suffix() + "\"}"))
                .andReturn();
        return read(result).get("id").asText();
    }

    private String firstRootCategory(String token) throws Exception {
        JsonNode rows = read(mvc.perform(get("/api/v1/algorithm-categories")
                .header("Authorization", "Bearer " + token)).andReturn());
        for (JsonNode row : rows) {
            if (row.get("parentId") == null || row.get("parentId").isNull()) {
                return row.get("id").asText();
            }
        }
        throw new IllegalStateException("没有顶层算法分类");
    }

    private String createApprovedProblem(String admin, String mentor, String categoryId, String title)
            throws Exception {
        JsonNode problem = read(mvc.perform(post("/api/v1/problems")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"" + title + "\",\"source\":\"P2Test\",\"algorithms\":[{\"categoryId\":\""
                        + categoryId + "\",\"primary\":true}]}")).andReturn());
        String id = problem.get("id").asText();
        read(mvc.perform(post("/api/v1/problems/" + id + "/submit")
                .header("Authorization", "Bearer " + admin)).andReturn());
        read(mvc.perform(post("/api/v1/problems/" + id + "/review")
                .header("Authorization", "Bearer " + mentor)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"APPROVE\",\"comment\":\"ok\"}")).andReturn());
        return id;
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String suffix() {
        return String.valueOf(System.nanoTime() % 1000000);
    }
}