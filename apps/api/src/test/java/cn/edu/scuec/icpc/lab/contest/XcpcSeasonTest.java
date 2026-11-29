package cn.edu.scuec.icpc.lab.contest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-23 验收：同赛季多场网络预选赛（FR-26）、XCPC 队伍人数取规则（BR-13 / DOM-12）、
 * 每场报名独立阵容快照（DOM-15 / AT-06）、成绩证据存在性校验、修订留史（DOM-14）。
 */
class XcpcSeasonTest extends ApiTestSupport {

    private static final String CONTESTS = "/api/v1/contests";
    private static final String TEAMS = "/api/v1/teams";

    @Test
    void seasonListsAllRoundsWithXcpcTeamSize() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        createContest(president, termId, "XCPC_NETWORK", "TEAM", "网络预选赛 第一场", null);
        createContest(president, termId, "XCPC_NETWORK", "TEAM", "网络预选赛 第二场", null);
        createContest(president, termId, "SCHOOL", "PERSON", "校赛", null);

        mvc.perform(get("/api/v1/contest-seasons/" + termId)
                        .header("Authorization", "Bearer " + memberToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roundCount").value(3))
                .andExpect(jsonPath("$.xcpcRoundCount").value(2))
                .andExpect(jsonPath("$.teamSize").value(3))
                .andExpect(jsonPath("$.rounds.length()").value(3));
    }

    @Test
    void xcpcTeamRegistrationRequiresThreeMembers_BR13() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String contestId = createContest(president, termId, "XCPC_NETWORK", "TEAM", "网络预选赛",
                "{\"teamConfirmed\":false}");

        String captainUser = newUsername("captain");
        JsonNode captain = createAccount(captainUser, "队长", "MEMBER", "SELF");
        String captainToken = loginToken(captainUser, TEST_PASSWORD);
        String teamId = createTeam(captainToken, "预选队 " + newUsername("t"), termId);
        addMember(captainToken, teamId, newPerson());

        // 队伍人数规则 BLOCK=3：注册校验阶段直接拒绝 2 人队。
        mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("teamId", teamId, "reason", "报名"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_ELIGIBILITY_FAILED"));

        addMember(captainToken, teamId, newPerson());
        mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("teamId", teamId, "reason", "报名"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjectType").value("TEAM"));
    }

    @Test
    void roundSnapshotIsFrozenAfterRosterChange_DOM15() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String round1 = createContest(president, termId, "XCPC_NETWORK", "TEAM", "网络预选赛 第一场", null);
        String round2 = createContest(president, termId, "XCPC_NETWORK", "TEAM", "网络预选赛 第二场", null);

        String captainUser = newUsername("captain");
        createAccount(captainUser, "队长", "MEMBER", "SELF");
        String captainToken = loginToken(captainUser, TEST_PASSWORD);
        String teamId = createTeam(captainToken, "快照队 " + newUsername("t"), termId);
        addMember(captainToken, teamId, newPerson());
        addMember(captainToken, teamId, newPerson());
        submitAndApprove(captainToken, teamId, president);

        String registrationId = read(mvc.perform(post(CONTESTS + "/" + round1 + "/registrations")
                        .header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("teamId", teamId, "reason", "报名"))))
                .andExpect(status().isOk()).andReturn()).get("id").asText();

        JsonNode before = read(mvc.perform(get("/api/v1/registrations/" + registrationId + "/members")
                        .header("Authorization", "Bearer " + captainToken))
                .andExpect(status().isOk()).andReturn());
        assertThat(before).hasSize(3);
        List<String> names = new ArrayList<>();
        before.forEach(member -> names.add(member.get("personName").asText()));

        // 调队：加第 4 人 → 队伍人数不符回 DRAFT，但第一场快照不变（DOM-15）。
        addMember(captainToken, teamId, newPerson());
        JsonNode after = read(mvc.perform(get("/api/v1/registrations/" + registrationId + "/members")
                        .header("Authorization", "Bearer " + captainToken))
                .andExpect(status().isOk()).andReturn());
        assertThat(after).hasSize(3);
        List<String> namesAfter = new ArrayList<>();
        after.forEach(member -> namesAfter.add(member.get("personName").asText()));
        assertThat(namesAfter).isEqualTo(names);

        // 第二场需重新确认队伍后才能报名。
        mvc.perform(post(CONTESTS + "/" + round2 + "/registrations")
                        .header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("teamId", teamId, "reason", "报名"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_ELIGIBILITY_FAILED"));
    }

    @Test
    void resultEvidenceMustExistAndRevisionKeepsHistory() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String mentor = mentorToken();
        String contestId = createContest(president, termId, "XCPC_NETWORK", "TEAM", "网络预选赛",
                "{\"teamConfirmed\":false}");

        String captainUser = newUsername("captain");
        createAccount(captainUser, "队长", "MEMBER", "SELF");
        String captainToken = loginToken(captainUser, TEST_PASSWORD);
        String teamId = createTeam(captainToken, "证据队 " + newUsername("t"), termId);
        addMember(captainToken, teamId, newPerson());
        addMember(captainToken, teamId, newPerson());
        submitAndApprove(captainToken, teamId, president);
        String registrationId = read(mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("teamId", teamId, "reason", "报名"))))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/review")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"comment\":\"名单核对\"}"))
                .andExpect(status().isOk());

        // 不存在的证据文件 → 400（不落 500）。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("registrationId", registrationId, "rankNo", 1,
                                "evidenceFileId", UUID.randomUUID().toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EVIDENCE_FILE_NOT_FOUND"));

        String resultId = read(mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("registrationId", registrationId, "rankNo", 2,
                                "award", "银牌", "awardLevel", "SECOND"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subjectType").value("TEAM")).andReturn())
                .get("id").asText();
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/publish")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk());

        mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("registrationId", registrationId, "rankNo", 1,
                                "award", "银牌", "awardLevel", "SECOND", "reason", "复核赛站榜单"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.rankNo").value(1));
        mvc.perform(get(CONTESTS + "/" + contestId + "/results/" + resultId + "/revisions")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reason").value("复核赛站榜单"));
    }

    @Test
    void sameSeasonResultsArePerRound() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String mentor = mentorToken();
        List<String> roundIds = List.of(
                createContest(president, termId, "XCPC_NETWORK", "PERSON", "网络预选赛 第一场", "{\"memberOnly\":true}"),
                createContest(president, termId, "XCPC_NETWORK", "PERSON", "网络预选赛 第二场", "{\"memberOnly\":true}"));
        for (String roundId : roundIds) {
            MemberSession athlete = becomeMember("xcpc", "MEMBER");
            String registrationId = read(mvc.perform(post(CONTESTS + "/" + roundId + "/registrations")
                            .header("Authorization", "Bearer " + athlete.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"报名\"}"))
                    .andExpect(status().isOk()).andReturn()).get("id").asText();
            mvc.perform(post("/api/v1/registrations/" + registrationId + "/review")
                            .header("Authorization", "Bearer " + mentor)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"decision\":\"APPROVE\"}"))
                    .andExpect(status().isOk());
            mvc.perform(post(CONTESTS + "/" + roundId + "/results")
                            .header("Authorization", "Bearer " + mentor)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(toJson(Map.of("registrationId", registrationId, "rankNo", 1))))
                    .andExpect(status().isOk());
        }

        JsonNode season = read(mvc.perform(get("/api/v1/contest-seasons/" + termId)
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk()).andReturn());
        assertThat(season.get("xcpcRoundCount").asInt()).isEqualTo(2);
        for (JsonNode round : season.get("rounds")) {
            assertThat(round.get("resultCount").asLong()).isEqualTo(1);
            assertThat(round.get("registrationCount").asLong()).isEqualTo(1);
        }
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String createTerm() throws Exception {
        String code = newUsername("term");
        return read(mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"XCPC 赛季\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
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
        createAccount(username, "会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }

    private String createContest(String token, String termId, String typeCode, String mode, String name,
                                 String eligibilityJson) throws Exception {
        Instant open = Instant.now().minus(1, ChronoUnit.HOURS);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seasonTermId", termId);
        body.put("contestTypeCode", typeCode);
        body.put("name", name + " " + newUsername("r"));
        body.put("registrationMode", mode);
        body.put("batch", "2026 赛季");
        body.put("registrationOpenAt", open.toString());
        body.put("registrationCloseAt", open.plus(2, ChronoUnit.DAYS).toString());
        body.put("eligibilityJson", eligibilityJson);
        body.put("reason", "建赛");
        String id = read(mvc.perform(post(CONTESTS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(body)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("status", "OPEN");
        update.put("reason", "开放报名");
        mvc.perform(put(CONTESTS + "/" + id).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(update)))
                .andExpect(status().isOk());
        return id;
    }

    private String newPerson() throws Exception {
        String username = newUsername("person");
        return createAccount(username, "队员", "MEMBER", "SELF").get("personId").asText();
    }

    private String createTeam(String token, String name, String termId) throws Exception {
        return read(mvc.perform(post(TEAMS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("name", name, "seasonTermId", termId))))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private void addMember(String token, String teamId, String personId) throws Exception {
        mvc.perform(post(TEAMS + "/" + teamId + "/members").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("personId", personId, "reason", "组队"))))
                .andExpect(status().isOk());
    }

    private void submitAndApprove(String captainToken, String teamId, String approver) throws Exception {
        mvc.perform(post(TEAMS + "/" + teamId + "/submit").header("Authorization", "Bearer " + captainToken))
                .andExpect(status().isOk());
        mvc.perform(post(TEAMS + "/" + teamId + "/approve").header("Authorization", "Bearer " + approver)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk());
    }
}