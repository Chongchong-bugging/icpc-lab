package cn.edu.scuec.icpc.lab.summer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P0-20 验收：BR-14 六训一休+周六下午集体活动、BR-16 起止日期人工填写（不预置）、
 * 临时变更必须留因且只追加、生成与发布分离、AT-07 年级分档报名。
 */
class SummerCalendarTest extends ApiTestSupport {

    private static final String CALENDARS = "/api/v1/summer-calendars";
    private static final String CONTESTS = "/api/v1/contests";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void templateFollowsBr14MondayToSaturdayTrainingSundayRest() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        LocalDate end = monday.plusDays(13); // 两周

        JsonNode created = createCalendar(mentor, termId, monday, end);
        assertThat(created.get("status").asText()).isEqualTo("DRAFT");
        assertThat(created.get("dayCount").asInt()).isEqualTo(14);

        JsonNode days = read(mvc.perform(get(CALENDARS + "/" + created.get("id").asText() + "/days")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn());

        int training = 0;
        int rest = 0;
        List<LocalDate> afternoons = new ArrayList<>();
        for (JsonNode day : days) {
            LocalDate date = LocalDate.parse(day.get("dayDate").asText());
            if ("REST".equals(day.get("kind").asText())) {
                rest++;
                assertThat(date.getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
            } else {
                training++;
                assertThat(day.get("kind").asText()).isEqualTo("TRAINING");
            }
            if (day.hasNonNull("afternoonKind")) {
                assertThat(day.get("afternoonKind").asText()).isEqualTo("ACTIVITY");
                afternoons.add(date);
            }
        }
        assertThat(training).isEqualTo(12);
        assertThat(rest).isEqualTo(2);
        // 周六下午集体活动（BR-14）。
        assertThat(afternoons).hasSize(2).allMatch(d -> d.getDayOfWeek() == DayOfWeek.SATURDAY);
        assertThat(LocalDate.parse(days.get(0).get("dayDate").asText())).isEqualTo(monday);
        assertThat(LocalDate.parse(days.get(days.size() - 1).get("dayDate").asText())).isEqualTo(end);
    }

    @Test
    void datesMustBeProvidedAndOrdered_BR16() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        LocalDate start = LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));

        // 不预置：缺起止日期直接拒绝（BR-16 人工确认）。
        mvc.perform(post(CALENDARS).header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("termId", termId, "name", "缺日期"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SUMMER_CALENDAR_INVALID"));

        mvc.perform(post(CALENDARS).header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "termId", termId, "name", "倒序", "startDate", start.toString(),
                                "endDate", start.minusDays(1).toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SUMMER_CALENDAR_INVALID"));

        createCalendar(mentor, termId, start, start.plusDays(6));
        // 同学期同名重复。
        mvc.perform(post(CALENDARS).header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "termId", termId, "name", newUsername("dup"), "startDate", start.toString(),
                                "endDate", start.plusDays(6).toString()))))
                .andExpect(status().isOk());
    }

    @Test
    void temporaryChangeRequiresReasonAndKeepsHistory_BR14() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        String calendarId = createCalendar(mentor, termId, monday, monday.plusDays(6)).get("id").asText();
        UUID dayId = UUID.fromString(read(mvc.perform(get(CALENDARS + "/" + calendarId + "/days")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk()).andReturn()).get(0).get("id").asText());

        // 无原因不得变更（BR-14）。
        mvc.perform(put(CALENDARS + "/" + calendarId + "/days/" + dayId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"REST\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SUMMER_CHANGE_REASON_REQUIRED"));

        mvc.perform(put(CALENDARS + "/" + calendarId + "/days/" + dayId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"MAKEUP\",\"title\":\"补训\",\"reason\":\"场地检修顺延\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("MAKEUP"))
                .andExpect(jsonPath("$.changeCount").value(1));

        Map<String, Object> change = jdbc.queryForMap(
                "select before_kind, after_kind, before_title, after_title, reason, changed_by "
                        + "from summer_calendar_change where day_id = ?", dayId);
        assertThat(change.get("before_kind")).isEqualTo("TRAINING");
        assertThat(change.get("after_kind")).isEqualTo("MAKEUP");
        assertThat(change.get("reason")).isEqualTo("场地检修顺延");

        // 只追加：再改一次，历史保留两条（不覆盖旧行）。
        mvc.perform(put(CALENDARS + "/" + calendarId + "/days/" + dayId)
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"TRAINING\",\"title\":\"恢复训练\",\"reason\":\"场地恢复\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changeCount").value(2));
        Integer history = jdbc.queryForObject(
                "select count(*) from summer_calendar_change where day_id = ?", Integer.class, dayId);
        assertThat(history).isEqualTo(2);
    }

    @Test
    void publishIsSeparateFromGeneration_AT07() throws Exception {
        String termId = createTerm();
        String mentor = mentorToken();
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        String calendarId = createCalendar(mentor, termId, monday, monday.plusDays(6)).get("id").asText();

        // 生成后仍是草稿，普通会员看不到正式发布。
        mvc.perform(get(CALENDARS + "/" + calendarId).header("Authorization", "Bearer " + memberToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));

        // 发布需要 plan:publish：导师/会员都无权。
        mvc.perform(post(CALENDARS + "/" + calendarId + "/publish")
                        .header("Authorization", "Bearer " + mentor))
                .andExpect(status().isForbidden());
        mvc.perform(post(CALENDARS + "/" + calendarId + "/publish")
                        .header("Authorization", "Bearer " + memberToken()))
                .andExpect(status().isForbidden());

        mvc.perform(post(CALENDARS + "/" + calendarId + "/publish")
                        .header("Authorization", "Bearer " + presidentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.publishedAt").exists());

        // 已发布不可重复发布。
        mvc.perform(post(CALENDARS + "/" + calendarId + "/publish")
                        .header("Authorization", "Bearer " + presidentToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUMMER_CALENDAR_STATE_INVALID"));
    }

    @Test
    void registrationSplitsNewbieAndHighGradeBands_AT07() throws Exception {
        String termId = createTerm();
        String president = presidentToken();
        String newbieContest = createContest(president, termId, "{\"gradeBand\":\"NEWBIE\"}");
        String highContest = createContest(president, termId, "{\"gradeBand\":\"HIGH\"}");

        JsonNode freshman = newPerson("freshman", 1);
        JsonNode sophomore = newPerson("sophomore", 2);

        // 新生档只收大一；高年级档只收大二及以上（BR-15 混合年级待确认）。
        String freshmanToken = loginToken(freshman.get("username").asText(), TEST_PASSWORD);
        String sophomoreToken = loginToken(sophomore.get("username").asText(), TEST_PASSWORD);

        mvc.perform(post(CONTESTS + "/" + newbieContest + "/registrations")
                        .header("Authorization", "Bearer " + freshmanToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
        mvc.perform(post(CONTESTS + "/" + newbieContest + "/registrations")
                        .header("Authorization", "Bearer " + sophomoreToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_ELIGIBILITY_FAILED"));

        mvc.perform(post(CONTESTS + "/" + highContest + "/registrations")
                        .header("Authorization", "Bearer " + sophomoreToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mvc.perform(post(CONTESTS + "/" + highContest + "/registrations")
                        .header("Authorization", "Bearer " + freshmanToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REGISTRATION_ELIGIBILITY_FAILED"));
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
                        .content("{\"code\":\"" + code + "\",\"name\":\"暑训学期\"}"))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
    }

    private JsonNode createCalendar(String token, String termId, LocalDate start, LocalDate end)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termId", termId);
        body.put("name", "暑训 " + newUsername("s"));
        body.put("startDate", start.toString());
        body.put("endDate", end.toString());
        return read(mvc.perform(post(CALENDARS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn());
    }

    /** 建赛并置为 OPEN。 */
    private String createContest(String token, String termId, String eligibilityJson) throws Exception {
        Instant open = Instant.now().minus(1, ChronoUnit.HOURS);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seasonTermId", termId);
        body.put("contestTypeCode", "SCHOOL");
        body.put("name", "暑训报名 " + newUsername("c"));
        body.put("registrationMode", "PERSON");
        body.put("batch", "SUMMER");
        body.put("registrationOpenAt", open.toString());
        body.put("registrationCloseAt", open.plus(7, ChronoUnit.DAYS).toString());
        body.put("eligibilityJson", eligibilityJson);
        body.put("reason", "建赛");
        String id = read(mvc.perform(post(CONTESTS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn()).get("id").asText();
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("status", "OPEN");
        update.put("reason", "开放报名");
        mvc.perform(put(CONTESTS + "/" + id).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk());
        return id;
    }

    private JsonNode newPerson(String prefix, int grade) throws Exception {
        String username = newUsername(prefix);
        JsonNode account = createAccount(username, prefix, "MEMBER", "SELF");
        jdbc.update("update person set grade = ? where id = ?", grade,
                UUID.fromString(account.get("personId").asText()));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("username", username);
        result.put("personId", account.get("personId").asText());
        return objectMapper.valueToTree(result);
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
}