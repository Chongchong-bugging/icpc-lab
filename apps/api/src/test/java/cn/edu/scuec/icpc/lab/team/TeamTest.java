package cn.edu.scuec.icpc.lab.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-19 验收：3 人规则（BR-13）、审批确认与公示分离、阵容区间留史（DOM-15）、
 * TEAM 数据范围（DOM-04 / TECH-11）、禁自批（I-07）。AT-06 服务端部分。
 */
class TeamTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/teams";

    @Test
    void draftAllowsTwoButSubmitRequiresThree_BR13() throws Exception {
        String termId = createTerm();
        Captain captain = newCaptain();
        String teamId = createTeam(captain.token(), "两人草稿队 " + newUsername("t"), termId);
        addMember(captain.token(), teamId, newPerson("MEMBER"));

        // 草稿 2 人可存（BR-13：草稿可不满员）。
        mvc.perform(get(BASE + "/" + teamId).header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.memberCount").value(2));

        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SIZE_NOT_CONFIRMED"));

        addMember(captain.token(), teamId, newPerson("MEMBER"));
        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void approveConfirmThenPublishSeparately_AT06() throws Exception {
        String termId = createTerm();
        Captain captain = newCaptain();
        String teamId = fullTeam(captain.token(), termId);
        String approver = mentorToken();

        // 审批前不可公示（审批 ≠ 公示）。
        mvc.perform(post(BASE + "/" + teamId + "/publish").header("Authorization", "Bearer " + approver))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_STATUS_INVALID"));

        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk());
        assertThat(approvalTodoContains(approver, "TEAM", teamId)).isTrue();

        mvc.perform(post(BASE + "/" + teamId + "/approve").header("Authorization", "Bearer " + approver)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"comment\":\"阵容合规\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.publishedAt").doesNotExist());

        mvc.perform(post(BASE + "/" + teamId + "/publish").header("Authorization", "Bearer " + approver)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"公示\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.publishedAt").exists());

        // 公示后重复公示拒绝。
        mvc.perform(post(BASE + "/" + teamId + "/publish").header("Authorization", "Bearer " + approver))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_STATUS_INVALID"));

        // 队员收到公示通知。
        mvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'TEAM_PUBLISHED')]").exists());
    }

    @Test
    void memberAdjustmentEndsOldRowAndKeepsHistory_DOM15() throws Exception {
        String termId = createTerm();
        Captain captain = newCaptain();
        String teamId = fullTeam(captain.token(), termId);
        String approver = mentorToken();
        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk());
        mvc.perform(post(BASE + "/" + teamId + "/approve").header("Authorization", "Bearer " + approver)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk());

        JsonNode before = read(mvc.perform(get(BASE + "/" + teamId + "/members")
                        .header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk()).andReturn());
        assertThat(before.size()).isEqualTo(3);
        String leavingPersonId = before.get(1).get("personId").asText();
        String leavingJoinedAt = before.get(1).get("joinedAt").asText();

        // 调队：移除旧队员 → 已确认队伍人数不符回到草稿（安全默认），旧行保留。
        mvc.perform(delete(BASE + "/" + teamId + "/members/" + leavingPersonId)
                        .header("Authorization", "Bearer " + captain.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"战术调整\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
        String replacement = newPerson("MEMBER");
        addMember(captain.token(), teamId, replacement);

        JsonNode after = read(mvc.perform(get(BASE + "/" + teamId + "/members")
                        .header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk()).andReturn());
        assertThat(after.size()).isEqualTo(4);
        JsonNode oldRow = null;
        for (JsonNode row : after) {
            if (row.get("personId").asText().equals(leavingPersonId)) {
                oldRow = row;
            }
        }
        assertThat(oldRow).isNotNull();
        assertThat(oldRow.get("joinedAt").asText()).isEqualTo(leavingJoinedAt);
        assertThat(oldRow.get("leftAt").isNull()).isFalse();

        // 补齐后可重新提交确认；历史区间不被改写。
        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void returnToDraftAndResubmit_DOM10() throws Exception {
        String termId = createTerm();
        Captain captain = newCaptain();
        String teamId = fullTeam(captain.token(), termId);
        String approver = mentorToken();
        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk());
        mvc.perform(post(BASE + "/" + teamId + "/approve").header("Authorization", "Bearer " + approver)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"RETURN\",\"comment\":\"队名不合规\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void selfApprovalDenied_I07() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String teamId = createTeam(president, "自批队 " + newUsername("t"), termId);
        addMember(president, teamId, newPerson("MEMBER"));
        addMember(president, teamId, newPerson("MEMBER"));
        mvc.perform(post(BASE + "/" + teamId + "/submit").header("Authorization", "Bearer " + president))
                .andExpect(status().isOk());
        mvc.perform(post(BASE + "/" + teamId + "/approve").header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_DENIED"));
    }

    @Test
    void teamManageRequiresCaptainOrGlobal_TECH11() throws Exception {
        String termId = createTerm();
        Captain captain = newCaptain();
        String teamId = fullTeam(captain.token(), termId);
        String outsider = memberToken();
        String inTeamMember = newPerson("MEMBER");
        addMember(captain.token(), teamId, inTeamMember);

        // 无 team:manage 的普通会员：管理接口 403。
        mvc.perform(put(BASE + "/" + teamId).header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"越权改名\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/" + teamId + "/members").header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + newPerson("MEMBER") + "\"}"))
                .andExpect(status().isForbidden());

        // 在队但非队长（无 team:manage）同样 403。
        String memberUser = newUsername("squad");
        JsonNode memberAccount = createAccount(memberUser, "队员", "MEMBER", "SELF");
        addMember(captain.token(), teamId, memberAccount.get("personId").asText());
        String memberToken = loginToken(memberUser, TEST_PASSWORD);
        mvc.perform(post(BASE + "/" + teamId + "/members").header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + newPerson("MEMBER") + "\"}"))
                .andExpect(status().isForbidden());

        // 他队队长管理本队 403（TEAM 范围只覆盖本队）。
        Captain otherCaptain = newCaptain();
        String otherTeam = createTeam(otherCaptain.token(), "别队 " + newUsername("t"), termId);
        mvc.perform(post(BASE + "/" + teamId + "/members").header("Authorization", "Bearer " + otherCaptain.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + newPerson("MEMBER") + "\"}"))
                .andExpect(status().isForbidden());
        assertThat(otherTeam).isNotBlank();
    }

    @Test
    void teamListAndDetailScopedToOwnTeams_DOM04() throws Exception {
        String termId = createTerm();
        Captain captainA = newCaptain();
        String teamA = fullTeam(captainA.token(), termId);
        Captain captainB = newCaptain();
        String teamB = createTeam(captainB.token(), "乙队 " + newUsername("t"), termId);

        // 甲队队长只看到甲队（SQL 层范围过滤）。
        JsonNode mine = read(mvc.perform(get(BASE).header("Authorization", "Bearer " + captainA.token()))
                .andExpect(status().isOk()).andReturn());
        assertThat(mine.get("total").asLong()).isEqualTo(1);
        assertThat(mine.get("items").get(0).get("id").asText()).isEqualTo(teamA);

        // 甲队队长读乙队详情 403；GLOBAL 导师可见全部。
        mvc.perform(get(BASE + "/" + teamB).header("Authorization", "Bearer " + captainA.token()))
                .andExpect(status().isForbidden());
        String mentor = mentorToken();
        JsonNode all = read(mvc.perform(get(BASE).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        assertThat(all.get("total").asLong()).isGreaterThanOrEqualTo(2);
        mvc.perform(get(BASE + "/" + teamB).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk());
    }

    @Test
    void duplicateSeasonNameRejected_TEAM_NAME_EXISTS() throws Exception {
        String termId = createTerm();
        Captain captain = newCaptain();
        String name = "重名队 " + newUsername("t");
        createTeam(captain.token(), name, termId);
        Captain another = newCaptain();
        mvc.perform(post(BASE).header("Authorization", "Bearer " + another.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"seasonTermId\":\"" + termId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_EXISTS"));
    }

    @Test
    void captainCannotBeRemovedAndMustExist_TEAM_CAPTAIN_REQUIRED() throws Exception {
        String termId = createTerm();
        Captain captain = newCaptain();
        String teamId = createTeam(captain.token(), "队长校验队 " + newUsername("t"), termId);
        mvc.perform(delete(BASE + "/" + teamId + "/members/" + captain.personId())
                        .header("Authorization", "Bearer " + captain.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"尝试移除队长\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_CAPTAIN_REQUIRED"));
        mvc.perform(post(BASE).header("Authorization", "Bearer " + captain.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"无队长队\",\"seasonTermId\":\"" + termId
                                + "\",\"captainPersonId\":\"11111111-1111-1111-1111-111111111111\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_CAPTAIN_REQUIRED"));
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String createTerm() throws Exception {
        String code = newUsername("term");
        MvcResult result = mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"测试赛季\"}"))
                .andExpect(status().isOk()).andReturn();
        return read(result).get("id").asText();
    }

    private String presidentToken() throws Exception {
        String username = newUsername("president");
        createAccount(username, "主席", "PRESIDENT", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String mentorToken() throws Exception {
        String username = newUsername("mentor");
        createAccount(username, "导师", "MENTOR", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        String username = newUsername("member");
        createAccount(username, "普通会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }

    private Captain newCaptain() throws Exception {
        String username = newUsername("captain");
        JsonNode account = createAccount(username, "队长", "MEMBER", "SELF");
        String token = loginToken(username, TEST_PASSWORD);
        return new Captain(token, UUID.fromString(account.get("personId").asText()));
    }

    private String newPerson(String roleCode) throws Exception {
        String username = newUsername("person");
        JsonNode account = createAccount(username, "人员", roleCode, "SELF");
        return account.get("personId").asText();
    }

    private String createTeam(String token, String name, String termId) throws Exception {
        return read(mvc.perform(post(BASE).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"seasonTermId\":\"" + termId + "\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private void addMember(String token, String teamId, String personId) throws Exception {
        mvc.perform(post(BASE + "/" + teamId + "/members").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":\"" + personId + "\",\"reason\":\"组队\"}"))
                .andExpect(status().isOk());
    }

    /** 建队并补齐 3 人（队长 + 2 队员）。 */
    private String fullTeam(String captainToken, String termId) throws Exception {
        String teamId = createTeam(captainToken, "满员队 " + newUsername("t"), termId);
        addMember(captainToken, teamId, newPerson("MEMBER"));
        addMember(captainToken, teamId, newPerson("MEMBER"));
        return teamId;
    }

    private boolean approvalTodoContains(String token, String bizType, String bizId) throws Exception {
        JsonNode todo = read(mvc.perform(get("/api/v1/approvals/todo").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn());
        for (JsonNode item : todo) {
            if (bizType.equals(item.get("bizType").asText()) && bizId.equals(item.get("bizId").asText())) {
                return true;
            }
        }
        return false;
    }

    private record Captain(String token, UUID personId) {
    }
}