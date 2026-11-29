package cn.edu.scuec.icpc.lab.contest;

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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-22 验收：赛事类型字典（DATA-04）、配置化字段/截止/批次、个人与团队报名、
 * 校内审核与外部确认分离（AT-08 / DOM-28）、阵容快照（DOM-15 / AT-06）、
 * 重复报名与撤回、DOM-36 分状态统计、权限与禁自批（ENG-07 / I-07）。
 */
class ContestTest extends ApiTestSupport {

    private static final String CONTESTS = "/api/v1/contests";
    private static final String TEAMS = "/api/v1/teams";

    @Test
    void contestTypesAreSeededAndConfigurable_DATA04() throws Exception {
        String member = memberToken();
        JsonNode types = read(mvc.perform(get("/api/v1/contest-types")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk()).andReturn());
        assertThat(types.findValuesAsText("code"))
                .contains("SCHOOL", "XCPC_NETWORK", "LANQIAO", "MATI", "TIANTI", "BAIDU", "WUHAN_OTHER");

        String termId = createTerm();
        String id = createContest(presidentToken(), termId, "LANQIAO", "PERSON", openWindow(),
                "{\"memberOnly\":true}", "[\"name\",\"grade\",\"major\"]");
        mvc.perform(get(CONTESTS + "/" + id).header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.registrationMode").value("PERSON"))
                .andExpect(jsonPath("$.batch").value("2026 春季"))
                .andExpect(jsonPath("$.fieldsJson").value("[\"name\",\"grade\",\"major\"]"));
    }

    @Test
    void registrationRespectsStatusWindowAndMode() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String member = memberToken();

        String draft = createContestDraft(president, termId, "LANQIAO", "PERSON", openWindow(), null);
        mvc.perform(post(CONTESTS + "/" + draft + "/registrations")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_CLOSED"));

        String closed = createContest(president, termId, "LANQIAO", "PERSON",
                pastWindow(), null);
        mvc.perform(post(CONTESTS + "/" + closed + "/registrations")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_CLOSED"));

        // 团队赛事不接受个人报名。
        String teamOnly = createContest(president, termId, "TIANTI", "TEAM", openWindow(), null);
        mvc.perform(post(CONTESTS + "/" + teamOnly + "/registrations")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REGISTRATION_MODE_INVALID"));
    }

    @Test
    void internalApprovalIsPendingExternalNotSuccess_AT08() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "WUHAN_OTHER", "PERSON", openWindow(),
                "{\"memberOnly\":true}", null);
        MemberSession applicant = becomeMember("contestant", "MEMBER");
        String mentor = mentorToken();

        // 未入会账号资格不符。
        String outsiderUser = newUsername("outsider");
        createAccount(outsiderUser, "未入会", "MEMBER", "SELF");
        String outsider = loginToken(outsiderUser, TEST_PASSWORD);
        mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_ELIGIBILITY_FAILED"));

        String registrationId = register(contestId, applicant.token(), Map.of());
        mvc.perform(get(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("SUBMITTED"));

        // 校内通过后进入「待外部确认」，此时不是报名成功（DOM-28）。
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/review")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"comment\":\"材料齐全\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_EXTERNAL"))
                .andExpect(jsonPath("$.externalConfirmedAt").doesNotExist());

        // 没有主办方回执不得直接确认成功。
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/external-confirm")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\":true,\"note\":\"组委会名单已公布\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.externalConfirmedAt").exists());

        // 申请人收到状态通知。
        mvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + applicant.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'CONTEST_REGISTRATION_UPDATED')]").exists());
    }

    @Test
    void teamRegistrationSnapshotsRoster_DOM15() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "TIANTI", "TEAM", openWindow(),
                "{\"teamSize\":3,\"teamConfirmed\":true}", null);
        Captain captain = newCaptain();
        String teamId = fullTeam(captain.token(), termId);
        submitAndApprove(captain.token(), teamId, mentorToken());

        String registrationId = register(contestId, captain.token(), Map.of("teamId", teamId));
        JsonNode snapshot = read(mvc.perform(get("/api/v1/registrations/" + registrationId + "/members")
                        .header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk()).andReturn());
        assertThat(snapshot.size()).isEqualTo(3);
        assertThat(snapshot.findValuesAsText("role")).contains("CAPTAIN");

        // 调队后再查：快照仍是提交时的 3 人，不随当前阵容变化（DOM-15）。
        String leaving = snapshot.get(1).get("personId").asText();
        mvc.perform(delete(TEAMS + "/" + teamId + "/members/" + leaving)
                        .header("Authorization", "Bearer " + captain.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"战术调整\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
        JsonNode after = read(mvc.perform(get("/api/v1/registrations/" + registrationId + "/members")
                        .header("Authorization", "Bearer " + captain.token()))
                .andExpect(status().isOk()).andReturn());
        assertThat(after.size()).isEqualTo(3);
        assertThat(after.findValuesAsText("personId")).contains(leaving);
    }

    @Test
    void onlyCaptainCanRegisterTeam_REGISTRATION_NOT_CAPTAIN() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "TIANTI", "TEAM", openWindow(), null);
        Captain captain = newCaptain();
        String teamId = fullTeam(captain.token(), termId);
        submitAndApprove(captain.token(), teamId, mentorToken());

        // 不在队的普通会员：不是队长，禁止队伍报名。
        String outsider = memberToken();
        mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("teamId", teamId))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REGISTRATION_NOT_CAPTAIN"));
    }

    @Test
    void duplicateWithdrawAndStatusStats_DOM36() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "MATI", "PERSON", openWindow(), null);
        MemberSession first = becomeMember("s1", "MEMBER");
        MemberSession second = becomeMember("s2", "MEMBER");
        String mentor = mentorToken();

        String registrationId = register(contestId, first.token(), Map.of());
        mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + first.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_EXISTS"));

        register(contestId, second.token(), Map.of());
        JsonNode stats = read(mvc.perform(get(CONTESTS + "/" + contestId + "/registration-stats")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        assertThat(stats.get("byStatus").get("SUBMITTED").asLong()).isEqualTo(2);
        assertThat(stats.get("teamCount").asLong()).isZero();
        assertThat(stats.get("personCount").asLong()).isEqualTo(2);

        // 撤回后单独计数，不再计入有效人数。
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/withdraw")
                        .header("Authorization", "Bearer " + first.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"时间冲突\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WITHDRAWN"));
        JsonNode after = read(mvc.perform(get(CONTESTS + "/" + contestId + "/registration-stats")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        assertThat(after.get("byStatus").get("WITHDRAWN").asLong()).isEqualTo(1);
        assertThat(after.get("byStatus").get("SUBMITTED").asLong()).isEqualTo(1);
        assertThat(after.get("personCount").asLong()).isEqualTo(1);

        // 撤回后可重新报名，版本号递增，旧快照保留。
        String again = register(contestId, first.token(), Map.of("note", "改期后重报"));
        mvc.perform(get("/api/v1/registrations/" + again).header("Authorization", "Bearer " + first.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.versionNo").value(2));
    }

    @Test
    void reviewerCannotApproveOwnRegistration_I07() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "BAIDU", "PERSON", openWindow(), null);
        String mentor = mentorToken();
        String registrationId = register(contestId, mentor, Map.of());
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/review")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_DENIED"));
    }

    @Test
    void permissionsEnforced_ENG07() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "LANQIAO", "PERSON", openWindow(), null);
        String member = memberToken();

        mvc.perform(post(CONTESTS).header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "seasonTermId", termId, "contestTypeCode", "LANQIAO", "name", "越权建赛"))))
                .andExpect(status().isForbidden());
        mvc.perform(get(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mvc.perform(get(CONTESTS + "/" + contestId + "/registration-stats")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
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
                        .content("{\"code\":\"" + code + "\",\"name\":\"竞赛赛季\"}"))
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
        createAccount(username, "普通会员", "MEMBER", "SELF");
        return loginToken(username, TEST_PASSWORD);
    }

    private String openWindow() {
        return Instant.now().minus(1, ChronoUnit.HOURS).toString();
    }

    private String pastWindow() {
        return Instant.now().minus(2, ChronoUnit.DAYS).toString();
    }

    /** 建赛并置为 OPEN（创建默认 DRAFT，显式开放是独立动作，便于审计）。 */
    private String createContest(String token, String termId, String typeCode, String mode, String openAt,
                                 String eligibilityJson) throws Exception {
        return createContest(token, termId, typeCode, mode, openAt, eligibilityJson, null);
    }

    private String createContest(String token, String termId, String typeCode, String mode, String openAt,
                                 String eligibilityJson, String fieldsJson) throws Exception {
        String id = createContestDraft(token, termId, typeCode, mode, openAt, eligibilityJson);
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("status", "OPEN");
        update.put("reason", "开放报名");
        mvc.perform(put(CONTESTS + "/" + id).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
        if (fieldsJson != null) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("fieldsJson", fieldsJson);
            fields.put("reason", "配置报名字段");
            mvc.perform(put(CONTESTS + "/" + id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(fields)))
                    .andExpect(status().isOk());
        }
        return id;
    }

    private String createContestDraft(String token, String termId, String typeCode, String mode, String openAt,
                                      String eligibilityJson) throws Exception {
        Instant open = Instant.parse(openAt);
        Instant close = open.isBefore(Instant.now())
                ? open.plus(1, ChronoUnit.DAYS)
                : Instant.now().plus(7, ChronoUnit.DAYS);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seasonTermId", termId);
        body.put("contestTypeCode", typeCode);
        body.put("name", "赛事 " + newUsername("c"));
        body.put("registrationMode", mode);
        body.put("batch", "2026 春季");
        body.put("registrationOpenAt", openAt);
        body.put("registrationCloseAt", close.toString());
        body.put("eligibilityJson", eligibilityJson);
        body.put("reason", "建赛");
        return read(mvc.perform(post(CONTESTS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String register(String contestId, String token, Map<String, Object> body) throws Exception {
        return read(mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private Captain newCaptain() throws Exception {
        String username = newUsername("captain");
        JsonNode account = createAccount(username, "队长", "MEMBER", "SELF");
        String token = loginToken(username, TEST_PASSWORD);
        return new Captain(token, UUID.fromString(account.get("personId").asText()));
    }

    private String newPerson() throws Exception {
        String username = newUsername("person");
        return createAccount(username, "队员", "MEMBER", "SELF").get("personId").asText();
    }

    private String createTeam(String token, String name, String termId) throws Exception {
        return read(mvc.perform(post(TEAMS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name, "seasonTermId", termId))))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private void addMember(String token, String teamId, String personId) throws Exception {
        mvc.perform(post(TEAMS + "/" + teamId + "/members").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "personId", personId, "reason", "组队"))))
                .andExpect(status().isOk());
    }

    private String fullTeam(String captainToken, String termId) throws Exception {
        String teamId = createTeam(captainToken, "竞赛队 " + newUsername("t"), termId);
        addMember(captainToken, teamId, newPerson());
        addMember(captainToken, teamId, newPerson());
        return teamId;
    }

    private void submitAndApprove(String captainToken, String teamId, String approver) throws Exception {
        mvc.perform(post(TEAMS + "/" + teamId + "/submit").header("Authorization", "Bearer " + captainToken))
                .andExpect(status().isOk());
        mvc.perform(post(TEAMS + "/" + teamId + "/approve").header("Authorization", "Bearer " + approver)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk());
    }

    private record Captain(String token, UUID personId) {
    }
}