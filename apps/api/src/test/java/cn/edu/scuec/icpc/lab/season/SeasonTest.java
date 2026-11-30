package cn.edu.scuec.icpc.lab.season;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** P1-3：FR-25 报名补正、FR-27 内部排序与赛站名额、FR-28 备战与每周模拟赛提示。 */
class SeasonTest extends ApiTestSupport {

    private static final String CONTESTS = "/api/v1/contests";
    private static final String TEAMS = "/api/v1/teams";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void correctionResubmitsAndKeepsRevisionHistory_FR25() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String contestId = createContest(president, termId, "SCHOOL");
        String member = memberToken();
        String registrationId = read(mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"formJson\":\"{\\\"note\\\":\\\"原报名\\\"}\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        // 校内驳回后补正：回到 SUBMITTED 并留下原因与版本
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/review")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"comment\":\"信息不全\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/supplement")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"formJson\":\"{\\\"note\\\":\\\"补充材料\\\"}\",\"reason\":\"补齐学号\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.versionNo").value(2));
        MvcResult revisions = mvc.perform(get("/api/v1/registrations/" + registrationId + "/revisions")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk()).andReturn();
        JsonNode rows = read(revisions);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("reason").asText()).isEqualTo("补齐学号");
        // 无原因补正 → 400；不存在的报名 → 404
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/supplement")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"formJson\":\"{}\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REGISTRATION_REASON_REQUIRED"));
    }

    @Test
    void rankingIsManualAndLocksAfterConfirmation_FR27() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String teamId = fullTeam(memberCaptainToken(), termId);
        String rankingId = read(mvc.perform(post("/api/v1/season-rankings")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"name\":\"2026 春季内部排序\","
                                + "\"ruleNote\":\"公式未确认，人工登记名次与依据\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        mvc.perform(post("/api/v1/season-rankings/" + rankingId + "/entries")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamId\":\"" + teamId + "\",\"rankNo\":1,\"points\":88,"
                                + "\"selected\":true,\"note\":\"网络赛第 1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entryCount").value(1))
                .andExpect(jsonPath("$.selectedCount").value(1));
        mvc.perform(post("/api/v1/season-rankings/" + rankingId + "/confirm")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"负责人确认\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(post("/api/v1/season-rankings/" + rankingId + "/entries")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamId\":\"" + teamId + "\",\"rankNo\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SEASON_RANKING_CONFIRMED"));
        mvc.perform(post("/api/v1/season-rankings/" + rankingId + "/confirm")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isConflict());
    }

    @Test
    void allocationCannotExceedStationQuota_FR27() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String captain = memberCaptainToken();
        String first = fullTeam(captain, termId);
        String second = fullTeam(captain, termId);
        mvc.perform(post("/api/v1/station-quotas")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"station\":\"武汉站\",\"quota\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quota").value(1));
        mvc.perform(post("/api/v1/station-quotas/allocate")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"station\":\"武汉站\",\"teamIds\":[\""
                                + first + "\",\"" + second + "\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STATION_QUOTA_EXCEEDED"));
        mvc.perform(post("/api/v1/station-quotas/allocate")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"station\":\"武汉站\",\"teamIds\":[\""
                                + first + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allocated").value(1));
    }

    @Test
    void mockRecordsDriveWeeklyHint_FR28_BR17() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String teamId = fullTeam(memberCaptainToken(), termId);
        mvc.perform(post("/api/v1/station-quotas")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"station\":\"武汉站\",\"quota\":2}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/station-quotas/allocate")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"station\":\"武汉站\",\"teamIds\":[\""
                                + teamId + "\"]}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/season-preparations").param("termId", termId)
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].warnings[0]").value(org.hamcrest.Matchers.containsString("少于建议的每周 3 次")));
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/v1/team-mocks")
                            .header("Authorization", "Bearer " + president)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"termId\":\"" + termId + "\",\"teamId\":\"" + teamId + "\","
                                    + "\"name\":\"周赛 " + i + "\",\"heldAt\":\""
                                    + Instant.now().minus(i, ChronoUnit.DAYS) + "\",\"completed\":true,"
                                    + "\"scoreSummary\":\"5 题\",\"reviewNote\":\"复盘：图论偏弱\"}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/season-preparations").param("termId", termId)
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].warnings").isEmpty())
                .andExpect(jsonPath("$[0].mocksLast7Days").value(3));
        mvc.perform(post("/api/v1/season-summaries")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"station\":\"武汉站\","
                                + "\"content\":\"网络赛第 2，图论需补强\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.station").value("武汉站"));
        mvc.perform(post("/api/v1/team-mocks")
                        .header("Authorization", "Bearer " + president)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_MOCK_INVALID"));
    }

    @Test
    void seasonWritesAreRestrictedToContestWriters_ENG07() throws Exception {
        String termId = createTerm();
        String member = memberToken();
        mvc.perform(post("/api/v1/season-rankings")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"name\":\"越权排序\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/station-quotas")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"termId\":\"" + termId + "\",\"station\":\"越权站\",\"quota\":1}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/station-quotas").param("termId", termId))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String createTerm() throws Exception {
        String code = newUsername("term");
        return read(mvc.perform(post("/api/v1/org/terms")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"赛季\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String presidentToken() throws Exception {
        String username = newUsername("president");
        createAccount(username, "主席", "PRESIDENT", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String memberToken() throws Exception {
        String username = newUsername("member");
        createAccount(username, "会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }

    /** 有 team:create 的会员（报名与组队用）。 */
    private String memberCaptainToken() throws Exception {
        String username = newUsername("captain");
        createAccount(username, "队长", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }

    private String createContest(String token, String termId, String typeCode) throws Exception {
        Instant open = Instant.now().minus(1, ChronoUnit.HOURS);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seasonTermId", termId);
        body.put("contestTypeCode", typeCode);
        body.put("name", "校赛 " + newUsername("c"));
        body.put("registrationMode", "PERSON");
        body.put("batch", "2026");
        body.put("registrationOpenAt", open.toString());
        body.put("registrationCloseAt", open.plus(7, ChronoUnit.DAYS).toString());
        body.put("reason", "建赛");
        String id = read(mvc.perform(post(CONTESTS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        mvc.perform(put(CONTESTS + "/" + id).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"OPEN\",\"reason\":\"开放报名\"}"))
                .andExpect(status().isOk());
        return id;
    }

    private String fullTeam(String captainToken, String termId) throws Exception {
        String teamId = read(mvc.perform(post(TEAMS).header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "赛季队 " + newUsername("t"), "seasonTermId", termId))))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        for (int i = 0; i < 2; i++) {
            String member = createAccount(newUsername("mate"), "队员", "MEMBER", "SELF").get("personId").asText();
            mvc.perform(post(TEAMS + "/" + teamId + "/members").header("Authorization", "Bearer " + captainToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "personId", member, "reason", "组队"))))
                    .andExpect(status().isOk());
        }
        return teamId;
    }

    @SuppressWarnings("unused")
    private static List<UUID> ids(UUID... values) {
        return List.of(values);
    }
}