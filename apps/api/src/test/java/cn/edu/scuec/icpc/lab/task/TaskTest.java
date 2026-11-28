package cn.edu.scuec.icpc.lab.task;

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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-15 验收：差异化下发（FR-11）、原始/认定分离与待核实不计分（DOM-16）、
 * 去重计数（DOM-30）、完成率口径可配（DOM-33）、个人/团队分列。AT-03 服务端部分。
 */
class TaskTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/tasks";
    private static final String ASSIGNMENTS = "/api/v1/assignments";

    @Test
    void differentiatedAssignmentAndDuplicateRejected_FR11() throws Exception {
        String mentor = mentorToken();
        String problemId = createProblem(mentor);
        String taskId = createTask(mentor, "PERSON", null, problemId);
        String personA = newPerson();
        String personB = newPerson();

        mvc.perform(post(BASE + "/" + taskId + "/assign").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeType\":\"PERSON\",\"assigneeIds\":[\"" + personA + "\",\"" + personB + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // PERSON 任务不能下发给 TEAM（差异化对象校验）。
        mvc.perform(post(BASE + "/" + taskId + "/assign").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeType\":\"TEAM\",\"assigneeIds\":[\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TASK_ASSIGNEE_INVALID"));

        // 重复下发拒绝。
        mvc.perform(post(BASE + "/" + taskId + "/assign").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeType\":\"PERSON\",\"assigneeIds\":[\"" + personA + "\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_ASSIGNMENT_EXISTS"));

        // TEAM 任务下发给队伍。
        String captain = memberToken();
        String teamId = createTeam(captain);
        String teamTask = createTask(mentor, "TEAM", null, problemId);
        mvc.perform(post(BASE + "/" + teamTask + "/assign").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeType\":\"TEAM\",\"assigneeIds\":[\"" + teamId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].assigneeType").value("TEAM"));
    }

    @Test
    void pendingVerificationNotCountedUntilVerified_DOM16() throws Exception {
        String mentor = mentorToken();
        String problemA = createProblem(mentor);
        String problemB = createProblem(mentor);
        String taskId = createTask(mentor, "PERSON", null, problemA, problemB);
        Person person = newPersonWithToken();
        String assignmentId = assignPerson(mentor, taskId, person.personId());

        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemA + "\",\"" + problemB + "\"],\"note\":\"已完成\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.completions.length()").value(2))
                .andExpect(jsonPath("$.completions[0].rawStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.completions[0].verifiedStatus").doesNotExist())
                .andExpect(jsonPath("$.completions[0].counted").value(false));

        // 待核实不计分（DOM-16 / DENY-03）。
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", person.personId()).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(1))
                .andExpect(jsonPath("$.completedTotal").value(0))
                .andExpect(jsonPath("$.rate").value(0.0))
                .andExpect(jsonPath("$.pendingVerifyCount").value(2))
                .andExpect(jsonPath("$.verifiedProblemCount").value(0));

        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.status").value("VERIFIED"))
                .andExpect(jsonPath("$.completions[0].verifiedStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.completions[0].counted").value(true));

        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", person.personId()).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedTotal").value(1))
                .andExpect(jsonPath("$.rate").value(1.0))
                .andExpect(jsonPath("$.verifiedProblemCount").value(2));
    }

    @Test
    void duplicateSubmissionAndCrossTaskDedup_DOM30() throws Exception {
        String mentor = mentorToken();
        String problemId = createProblem(mentor);
        Person person = newPersonWithToken();

        String taskA = createTask(mentor, "PERSON", null, problemId);
        String assignmentA = assignPerson(mentor, taskA, person.personId());
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentA + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\",\"" + problemId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completions.length()").value(1));
        // 再次提交同一题：不新增行。
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentA + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completions.length()").value(1));
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentA + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk());

        // 另一任务含同一题：按（人员、题目）去重后仍只算 1 题。
        String taskB = createTask(mentor, "PERSON", null, problemId);
        String assignmentB = assignPerson(mentor, taskB, person.personId());
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentB + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isOk());
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentB + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk());

        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", person.personId()).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(2))
                .andExpect(jsonPath("$.verifiedProblemCount").value(1));
    }

    @Test
    void waivedInclusionFollowsRuleConfig_DOM33() throws Exception {
        String mentor = mentorToken();
        String admin = adminToken();
        String problemId = createProblem(mentor);
        Person person = newPersonWithToken();
        String taskA = createTask(mentor, "PERSON", null, problemId);
        String assignmentA = assignPerson(mentor, taskA, person.personId());
        String taskB = createTask(mentor, "PERSON", null, problemId);
        assignPerson(mentor, taskB, person.personId());

        mvc.perform(post(ASSIGNMENTS + "/" + assignmentA + "/waive").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"伤病免做\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAIVED"));

        // 默认 task.count_waived=true：免做计入分母且视为完成。
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", person.personId()).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(2))
                .andExpect(jsonPath("$.completedTotal").value(1))
                .andExpect(jsonPath("$.rate").value(0.5));

        setRule(admin, "task.count_waived", "false");
        try {
            mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                            .param("assigneeId", person.personId()).header("Authorization", "Bearer " + mentor))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.requiredTotal").value(1))
                    .andExpect(jsonPath("$.completedTotal").value(0))
                    .andExpect(jsonPath("$.rate").value(0.0));
        } finally {
            setRule(admin, "task.count_waived", "true");
        }
    }

    @Test
    void lateInclusionFollowsRuleConfig_DOM33() throws Exception {
        String mentor = mentorToken();
        String admin = adminToken();
        String problemId = createProblem(mentor);
        Person person = newPersonWithToken();
        String overdue = Instant.now().minus(1, ChronoUnit.DAYS).toString();
        String taskId = createTask(mentor, "PERSON", overdue, problemId);
        String assignmentId = assignPerson(mentor, taskId, person.personId());
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completions[0].rawStatus").value("LATE"));
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk());

        // 默认 task.count_late=true：逾期补做计入。
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", person.personId()).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(1))
                .andExpect(jsonPath("$.rate").value(1.0));

        setRule(admin, "task.count_late", "false");
        try {
            mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                            .param("assigneeId", person.personId()).header("Authorization", "Bearer " + mentor))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.requiredTotal").value(0))
                    .andExpect(jsonPath("$.rate").doesNotExist());
        } finally {
            setRule(admin, "task.count_late", "true");
        }
    }

    @Test
    void zeroDenominatorReturnsNotApplicable_DOM33() throws Exception {
        String mentor = mentorToken();
        String personId = newPerson();
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", personId).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(0))
                .andExpect(jsonPath("$.rate").doesNotExist());
    }

    @Test
    void personAndTeamCountedSeparately_FR11() throws Exception {
        String mentor = mentorToken();
        String problemId = createProblem(mentor);
        String captainUser = newUsername("captain");
        JsonNode captainAccount = createAccount(captainUser, "队长", "MEMBER", "SELF");
        String captainToken = loginToken(captainUser, TEST_PASSWORD);
        String captainPersonId = captainAccount.get("personId").asText();
        String teamId = createTeam(captainToken);

        String personTask = createTask(mentor, "PERSON", null, problemId);
        String personAssignment = assignPerson(mentor, personTask, captainPersonId);
        String teamTask = createTask(mentor, "TEAM", null, problemId);
        String teamAssignment = assignTeam(mentor, teamTask, teamId);

        // 队长以个人身份提交个人任务，以队员身份提交队伍任务。
        mvc.perform(post(ASSIGNMENTS + "/" + personAssignment + "/submit").header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isOk());
        mvc.perform(post(ASSIGNMENTS + "/" + teamAssignment + "/submit").header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isOk());
        mvc.perform(post(ASSIGNMENTS + "/" + personAssignment + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(ASSIGNMENTS + "/" + teamAssignment + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk());

        // 同一题在个人与团队口径各计一次，互不折算（B3-plan §7.3）。
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", captainPersonId).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(1))
                .andExpect(jsonPath("$.rate").value(1.0))
                .andExpect(jsonPath("$.verifiedProblemCount").value(1));
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "TEAM")
                        .param("assigneeId", teamId).header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredTotal").value(1))
                .andExpect(jsonPath("$.rate").value(1.0))
                .andExpect(jsonPath("$.verifiedProblemCount").value(1));
    }

    @Test
    void taskWriteVerifyAndForeignSubmitForbidden_TECH11() throws Exception {
        String mentor = mentorToken();
        String problemId = createProblem(mentor);
        String taskId = createTask(mentor, "PERSON", null, problemId);
        Person owner = newPersonWithToken();
        String assignmentId = assignPerson(mentor, taskId, owner.personId());
        String outsider = memberToken();

        mvc.perform(post(BASE).header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"越权任务\",\"targetType\":\"PERSON\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/" + taskId + "/assign").header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeType\":\"PERSON\",\"assigneeIds\":[\"" + owner.personId() + "\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/verify").header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isForbidden());
        // 非对象本人提交 403。
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/submit").header("Authorization", "Bearer " + outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isForbidden());
        // 非对象本人读取完成率 403。
        mvc.perform(get(BASE + "/completion-rate").param("assigneeType", "PERSON")
                        .param("assigneeId", owner.personId()).header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
    }

    @Test
    void verifyRejectAndStatusGuards_DOM16() throws Exception {
        String mentor = mentorToken();
        String problemId = createProblem(mentor);
        String taskId = createTask(mentor, "PERSON", null, problemId);
        Person person = newPersonWithToken();
        String assignmentId = assignPerson(mentor, taskId, person.personId());

        // 未提交不可核验。
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSIGNMENT_NOT_SUBMITTED"));

        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isOk());
        // REJECT：认定拒绝，回到待补做，不计分。
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"comment\":\"证据不足\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.completions[0].verifiedStatus").value("REJECTED"))
                .andExpect(jsonPath("$.completions[0].counted").value(false));

        // 补做重提 → 认定通过。
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completions[0].verifiedStatus").doesNotExist());
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.status").value("VERIFIED"));

        // 已认定：重复提交/核验拒绝。
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/submit").header("Authorization", "Bearer " + person.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"problemIds\":[\"" + problemId + "\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSIGNMENT_ALREADY_VERIFIED"));
        mvc.perform(post(ASSIGNMENTS + "/" + assignmentId + "/verify").header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFY\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSIGNMENT_NOT_SUBMITTED"));
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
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

    private String newPerson() throws Exception {
        String username = newUsername("person");
        return createAccount(username, "人员", "MEMBER", "SELF").get("personId").asText();
    }

    private Person newPersonWithToken() throws Exception {
        String username = newUsername("person");
        JsonNode account = createAccount(username, "人员", "MEMBER", "SELF");
        return new Person(account.get("personId").asText(), loginToken(username, TEST_PASSWORD));
    }

    private String createProblem(String token) throws Exception {
        MvcResult categories = mvc.perform(get("/api/v1/algorithm-categories").param("includeInactive", "false")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        String categoryId = read(categories).get(0).get("id").asText();
        String title = "任务题 " + newUsername("p");
        MvcResult result = mvc.perform(post("/api/v1/problems").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"source\":\"CODEFORCES\",\"algorithms\":"
                                + "[{\"categoryId\":\"" + categoryId + "\",\"primary\":true}]}"))
                .andExpect(status().isOk()).andReturn();
        return read(result).get("id").asText();
    }

    private String createTask(String token, String targetType, String dueAt, String... problemIds) throws Exception {
        StringBuilder problems = new StringBuilder();
        for (String problemId : problemIds) {
            if (problems.length() > 0) {
                problems.append(',');
            }
            problems.append('"').append(problemId).append('"');
        }
        String body = "{\"kind\":\"WEEKLY\",\"title\":\"周任务 " + newUsername("t") + "\",\"targetType\":\"" + targetType
                + "\",\"problemIds\":[" + problems + "]" + (dueAt == null ? "" : ",\"dueAt\":\"" + dueAt + "\"") + "}";
        return read(mvc.perform(post(BASE).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private String assignPerson(String mentor, String taskId, String personId) throws Exception {
        JsonNode created = read(mvc.perform(post(BASE + "/" + taskId + "/assign")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeType\":\"PERSON\",\"assigneeIds\":[\"" + personId + "\"]}"))
                .andExpect(status().isOk()).andReturn());
        return created.get(0).get("id").asText();
    }

    private String assignTeam(String mentor, String taskId, String teamId) throws Exception {
        JsonNode created = read(mvc.perform(post(BASE + "/" + taskId + "/assign")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeType\":\"TEAM\",\"assigneeIds\":[\"" + teamId + "\"]}"))
                .andExpect(status().isOk()).andReturn());
        return created.get(0).get("id").asText();
    }

    private String createTeam(String captainToken) throws Exception {
        String termId = read(mvc.perform(post("/api/v1/org/terms").header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + newUsername("term") + "\",\"name\":\"任务测试赛季\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        return read(mvc.perform(post("/api/v1/teams").header("Authorization", "Bearer " + captainToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"任务队 " + newUsername("t") + "\",\"seasonTermId\":\"" + termId + "\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private void setRule(String admin, String key, String value) throws Exception {
        mvc.perform(put("/api/v1/rules/" + key).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + value + "\",\"mode\":\"WARN\",\"sourceClause\":\"DOM-33\",\"reason\":\"B3 口径测试\"}"))
                .andExpect(status().isOk());
    }

    private record Person(String personId, String token) {
    }
}