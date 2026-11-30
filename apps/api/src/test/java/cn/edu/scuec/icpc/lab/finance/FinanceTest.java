package cn.edu.scuec.icpc.lab.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** FR-31：财务账簿、>500 元双人审批、自批阻断、财务公示。 */
class FinanceTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/finance";

    @Test
    void expenseAboveThresholdNeedsPresidentAndAdvisor() throws Exception {
        String termId = createTerm();
        MemberSession member = becomeMember("finance", "MEMBER");
        String president = loginToken(createAccount(newUsername("fpres"), "财务会长", "PRESIDENT", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);
        String advisor = loginToken(createAccount(newUsername("fadv"), "财务指导", "ADVISOR", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);

        JsonNode entry = createEntry(member.token(), termId, "800");
        assertThat(entry.get("status").asText()).isEqualTo("DRAFT");

        JsonNode submitted = submit(entry.get("id").asText(), member.token());
        assertThat(submitted.get("status").asText()).isEqualTo("PENDING");
        assertThat(submitted.get("pendingApprovals").asLong()).isEqualTo(2);

        JsonNode afterPresident = decide(entry.get("id").asText(), president, "APPROVE", "同意", 200);
        assertThat(afterPresident.get("status").asText()).isEqualTo("PENDING");
        assertThat(afterPresident.get("pendingApprovals").asLong()).isEqualTo(1);

        JsonNode afterAdvisor = decide(entry.get("id").asText(), advisor, "APPROVE", "同意", 200);
        assertThat(afterAdvisor.get("status").asText()).isEqualTo("APPROVED");
        assertThat(afterAdvisor.get("pendingApprovals").asLong()).isZero();

        JsonNode approvals = read(mvc.perform(get(BASE + "/entries/" + entry.get("id").asText() + "/approvals")
                .header("Authorization", "Bearer " + president)).andReturn());
        assertThat(approvals).hasSize(2);
        assertThat(approvals.get(0).get("decision").asText()).isEqualTo("APPROVE");
    }

    @Test
    void applicantCannotApproveOwnEntryAndAnotherLeaderCanReject() throws Exception {
        String termId = createTerm();
        String selfPresident = loginToken(createAccount(newUsername("fself"), "自批会长", "PRESIDENT", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);
        String otherPresident = loginToken(createAccount(newUsername("fother"), "另一会长", "PRESIDENT", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);

        JsonNode entry = createEntry(selfPresident, termId, "600");
        submit(entry.get("id").asText(), selfPresident);

        JsonNode error = decide(entry.get("id").asText(), selfPresident, "APPROVE", null, 403);
        assertThat(error.get("code").asText()).isEqualTo("SELF_APPROVAL_DENIED");

        JsonNode rejected = decide(entry.get("id").asText(), otherPresident, "REJECT", "发票缺失", 200);
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
    }

    @Test
    void smallAmountNeedsSingleApprovalAndDisclosureIsPublished() throws Exception {
        String termId = createTerm();
        MemberSession member = becomeMember("finance3", "MEMBER");
        String president = loginToken(createAccount(newUsername("fsmall"), "小会长", "PRESIDENT", "GLOBAL")
                .get("username").asText(), TEST_PASSWORD);

        JsonNode entry = createEntry(member.token(), termId, "300");
        JsonNode submitted = submit(entry.get("id").asText(), member.token());
        assertThat(submitted.get("pendingApprovals").asLong()).isEqualTo(1);
        assertThat(decide(entry.get("id").asText(), president, "APPROVE", null, 200)
                .get("status").asText()).isEqualTo("APPROVED");

        JsonNode summary = read(mvc.perform(get(BASE + "/summary?termId=" + termId)
                .header("Authorization", "Bearer " + president)).andReturn());
        assertThat(summary.get("total").asDouble()).isEqualTo(300.0);

        MvcResult created = mvc.perform(post(BASE + "/disclosures")
                .header("Authorization", "Bearer " + president)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"termId\":\"" + termId + "\",\"title\":\"2026 秋季账目\",\"content\":\"收入与支出明细\"}"))
                .andReturn();
        assertThat(created.getResponse().getStatus()).isEqualTo(200);
        JsonNode list = read(mvc.perform(get(BASE + "/disclosures?termId=" + termId)
                .header("Authorization", "Bearer " + president)).andReturn());
        assertThat(list.get(0).get("title").asText()).isEqualTo("2026 秋季账目");
    }

    // ---- helpers ----

    private String createTerm() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/org/terms")
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"T" + suffix() + "\",\"name\":\"财务学期 " + suffix() + "\"}"))
                .andReturn();
        return read(result).get("id").asText();
    }

    private JsonNode createEntry(String token, String termId, String amount) throws Exception {
        MvcResult result = mvc.perform(post(BASE + "/entries")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"termId\":\"" + termId + "\",\"category\":\"COMPETITION\","
                        + "\"amount\":" + amount + ",\"description\":\"校赛报名费\"}"))
                .andReturn();
        return read(result);
    }

    private JsonNode submit(String id, String token) throws Exception {
        return read(mvc.perform(post(BASE + "/entries/" + id + "/submit")
                .header("Authorization", "Bearer " + token)).andReturn());
    }

    private JsonNode decide(String id, String token, String decision, String comment, int expectedStatus)
            throws Exception {
        String body = comment == null
                ? "{\"decision\":\"" + decision + "\"}"
                : "{\"decision\":\"" + decision + "\",\"comment\":\"" + comment + "\"}";
        MvcResult result = mvc.perform(post(BASE + "/entries/" + id + "/decision")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
        return read(result);
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String suffix() {
        return String.valueOf(System.nanoTime() % 1000000);
    }
}