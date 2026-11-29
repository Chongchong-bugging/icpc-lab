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
 * WP-P0-21 验收：校赛成绩登记与发布、正式成绩修订留前后值（DOM-14）、
 * 成绩导入先校验后写且幂等、奖项去重与获奖人次（DOM-34）、排名人工登记（Q-08）、
 * 成绩只对校内审核通过的报名登记、发布需 result:verify。
 */
class ResultTest extends ApiTestSupport {

    private static final String CONTESTS = "/api/v1/contests";
    private static final String TEAMS = "/api/v1/teams";

    @Test
    void resultEntryRequiresApprovedRegistrationAndResultWrite() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "SCHOOL", "PERSON", openWindow(), null);
        MemberSession applicant = becomeMember("athlete", "MEMBER");
        String mentor = mentorToken();
        String registrationId = register(contestId, applicant.token(), Map.of());

        // 未通过校内审核不得登记成绩。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(entryBody(registrationId, 1, "金牌", "GOLD")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESULT_REGISTRATION_NOT_APPROVED"));

        approveRegistration(registrationId, mentor);

        // 普通会员没有 result:write。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + applicant.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(entryBody(registrationId, 1, "金牌", "GOLD")))
                .andExpect(status().isForbidden());

        String resultId = read(mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(entryBody(registrationId, 1, "金牌", "GOLD")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.rankNo").value(1))
                .andExpect(jsonPath("$.award").value("金牌"))
                .andReturn()).get("id").asText();

        mvc.perform(get(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + applicant.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(resultId))
                .andExpect(jsonPath("$[0].status").value("DRAFT"));
    }

    @Test
    void officialResultRevisionKeepsBeforeAndAfter_DOM14() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "SCHOOL", "PERSON", openWindow(), null);
        MemberSession athlete = becomeMember("reviser", "MEMBER");
        String registrationId = register(contestId, athlete.token(), Map.of());
        String mentor = mentorToken();
        approveRegistration(registrationId, mentor);

        String resultId = read(mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(entryBody(registrationId, 2, null, null)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();

        String president = presidentToken();
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/publish")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(1));

        // 正式成绩修改必须留因。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(entryBody(registrationId, 1, "金牌", "GOLD")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RESULT_REVISION_REASON_REQUIRED"));

        mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"registrationId":"%s","rankNo":1,"award":"金牌","awardLevel":"GOLD",
                                 "reason":"复核裁判成绩单后更正名次"}
                                """.formatted(registrationId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        JsonNode revisions = read(mvc.perform(get(CONTESTS + "/" + contestId + "/results/" + resultId + "/revisions")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk()).andReturn());
        assertThat(revisions).hasSize(1);
        assertThat(revisions.get(0).get("reason").asText()).contains("复核");
        assertThat(revisions.get(0).get("beforeJson").asText()).contains("\"rankNo\":2");
        assertThat(revisions.get(0).get("afterJson").asText()).contains("\"rankNo\":\"1\"");
    }

    @Test
    void importIsValidatedFirstThenIdempotent() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "SCHOOL", "PERSON", openWindow(), null);
        String mentor = mentorToken();
        List<String> registrations = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            MemberSession athlete = becomeMember("importer", "MEMBER");
            String id = register(contestId, athlete.token(), Map.of());
            approveRegistration(id, mentor);
            registrations.add(id);
        }

        // 含无效行 → 整体不写。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/import")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importBody(List.of(
                                Map.of("registrationId", registrations.get(0), "rankNo", 1),
                                Map.of("registrationId", UUID.randomUUID().toString(), "rankNo", 2)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RESULT_IMPORT_INVALID"));
        assertThat(read(mvc.perform(get(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)).andReturn())).isEmpty();

        mvc.perform(post(CONTESTS + "/" + contestId + "/results/import")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importBody(List.of(
                                Map.of("registrationId", registrations.get(0), "rankNo", 1),
                                Map.of("registrationId", registrations.get(1), "rankNo", 2)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(2));

        // 相同内容重复导入 → unchanged，不产生修订。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/import")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importBody(List.of(
                                Map.of("registrationId", registrations.get(0), "rankNo", 1),
                                Map.of("registrationId", registrations.get(1), "rankNo", 2)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unchanged").value(2))
                .andExpect(jsonPath("$.updated").value(0));

        // 名次变更 → updated。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/import")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importBody(List.of(
                                Map.of("registrationId", registrations.get(0), "rankNo", 2),
                                Map.of("registrationId", registrations.get(1), "rankNo", 1)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(2));
    }

    @Test
    void awardsDedupeTeamAwardAndCountPersonTimes_DOM34() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "SCHOOL", "TEAM", openWindow(), null);
        String mentor = mentorToken();
        String president = presidentToken();
        String captainUser = newUsername("captain");
        JsonNode captain = createAccount(captainUser, "队长", "MEMBER", "SELF");
        String captainToken = loginToken(captainUser, TEST_PASSWORD);
        String teamId = createTeam(captainToken, "校赛队 " + newUsername("t"), termId);
        addMember(captainToken, teamId, newPerson());
        addMember(captainToken, teamId, newPerson());
        submitAndApprove(captainToken, teamId, president);

        String registrationId = register(contestId, captainToken, Map.of("teamId", teamId));
        approveRegistration(registrationId, mentor);

        String resultId = read(mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"registrationId":"%s","rankNo":1,"award":"一等奖","awardLevel":"FIRST"}
                                """.formatted(registrationId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjectType").value("TEAM"))
                .andReturn()).get("id").asText();
        assertThat(resultId).isNotBlank();

        // 团队奖项计 1 项，获奖人员 3 人次。
        mvc.perform(get(CONTESTS + "/" + contestId + "/results/awards")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAwards").value(1))
                .andExpect(jsonPath("$.teamAwards").value(1))
                .andExpect(jsonPath("$.personTimes").value(3))
                .andExpect(jsonPath("$.lines[0].award").value("一等奖"))
                .andExpect(jsonPath("$.lines[0].count").value(1));
    }

    @Test
    void rankingOrdersByRankNoAndPublishNeedsVerify() throws Exception {
        String termId = createTerm();
        String contestId = createContest(presidentToken(), termId, "SCHOOL", "PERSON", openWindow(), null);
        String mentor = mentorToken();
        String president = presidentToken();

        List<String> registrations = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            MemberSession athlete = becomeMember("ranker", "MEMBER");
            String id = register(contestId, athlete.token(), Map.of());
            approveRegistration(id, mentor);
            registrations.add(id);
        }
        // 先登记第 2 名再登记第 1 名，验证按名次排序。
        entry(contestId, mentor, registrations.get(0), 2);
        entry(contestId, mentor, registrations.get(1), 1);

        JsonNode results = read(mvc.perform(get(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());
        assertThat(results.get(0).get("registrationId").asText()).isEqualTo(registrations.get(1));
        assertThat(results.get(1).get("rankNo").asInt()).isEqualTo(2);

        // 导师有 result:write 但无 result:verify，不能发布正式成绩。
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/publish")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isForbidden());
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/publish")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(2));
        mvc.perform(post(CONTESTS + "/" + contestId + "/results/publish")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESULT_NOTHING_TO_PUBLISH"));
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String entryBody(String registrationId, Integer rankNo, String award, String awardLevel) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("registrationId", registrationId);
        body.put("rankNo", rankNo);
        if (award != null) {
            body.put("award", award);
        }
        if (awardLevel != null) {
            body.put("awardLevel", awardLevel);
        }
        return toJson(body);
    }

    private String importBody(List<Map<String, Object>> rows) {
        return toJson(Map.of("rows", rows));
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void entry(String contestId, String token, String registrationId, int rankNo) throws Exception {
        mvc.perform(post(CONTESTS + "/" + contestId + "/results")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(entryBody(registrationId, rankNo, null, null)))
                .andExpect(status().isOk());
    }

    private void approveRegistration(String registrationId, String mentor) throws Exception {
        mvc.perform(post("/api/v1/registrations/" + registrationId + "/review")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"comment\":\"参赛名单核对通过\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_EXTERNAL"));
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

    private String openWindow() {
        return Instant.now().minus(1, ChronoUnit.HOURS).toString();
    }

    private String createContest(String token, String termId, String typeCode, String mode, String openAt,
                                 String eligibilityJson) throws Exception {
        Instant open = Instant.parse(openAt);
        Instant close = open.isBefore(Instant.now())
                ? open.plus(1, ChronoUnit.DAYS)
                : Instant.now().plus(7, ChronoUnit.DAYS);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seasonTermId", termId);
        body.put("contestTypeCode", typeCode);
        body.put("name", "赛事 " + newUsername("r"));
        body.put("registrationMode", mode);
        body.put("batch", "2026 春季");
        body.put("registrationOpenAt", openAt);
        body.put("registrationCloseAt", close.toString());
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

    private String register(String contestId, String token, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>(extra);
        body.putIfAbsent("reason", "报名");
        return read(mvc.perform(post(CONTESTS + "/" + contestId + "/registrations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(body)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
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

    @SuppressWarnings("unused")
    private record Captain(String token, UUID personId) {
    }
}