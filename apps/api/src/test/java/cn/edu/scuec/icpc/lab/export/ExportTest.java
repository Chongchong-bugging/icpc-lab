package cn.edu.scuec.icpc.lab.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * B4 / WP-P0-25：报表导出（FR-30 / DATA-12 / DATA-13 / TECH-11）。
 * 申请 → 审批（禁自批）→ 惰性生成 → 签名下载；范围在 SQL 内过滤，条件与行数入审计。
 */
class ExportTest extends ApiTestSupport {

    @Test
    void catalogListsReportsAndValidatesRequests_DATA13() throws Exception {
        String mentor = officeMember().token();
        mvc.perform(get("/api/v1/exports/catalog").header("Authorization", "Bearer " + mentor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[?(@.jobType == 'MEMBERS')].headers").exists());

        mvc.perform(post("/api/v1/exports")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"SECRET\",\"format\":\"CSV\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXPORT_JOB_TYPE_UNSUPPORTED"));

        mvc.perform(post("/api/v1/exports")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"MEMBERS\",\"format\":\"XLSX\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXPORT_FORMAT_UNSUPPORTED"));

        // 客户不得自报数据范围（TECH-11）
        mvc.perform(post("/api/v1/exports")
                        .header("Authorization", "Bearer " + mentor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"MEMBERS\",\"filtersJson\":\"{\\\"scope\\\":\\\"global\\\"}\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXPORT_FILTER_INVALID"));

        // MEMBER 无 export:request，导出单独授权（DATA-12）
        MemberSession plain = becomeMember("plain", "MEMBER");
        mvc.perform(post("/api/v1/exports")
                        .header("Authorization", "Bearer " + plain.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"MEMBERS\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void requesterCannotApproveOwnExport_I07() throws Exception {
        String president = presidentToken();
        String jobId = requestExport(president, "MEMBERS");

        mvc.perform(post("/api/v1/exports/" + jobId + "/approve")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_DENIED"));

        mvc.perform(post("/api/v1/exports/" + jobId + "/approve")
                        .header("Authorization", "Bearer " + anotherPresidentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedBy").exists());
    }

    @Test
    void downloadBeforeApprovalIsRejectedThenGeneratesSignedCsv_DATA12() throws Exception {
        MemberSession mentor = officeMember();
        String jobId = requestExport(mentor.token(), "MEMBERS");

        mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + mentor.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EXPORT_NOT_APPROVED"));

        mvc.perform(post("/api/v1/exports/" + jobId + "/approve")
                        .header("Authorization", "Bearer " + presidentToken()))
                .andExpect(status().isOk());

        MvcResult download = mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + mentor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.rowCount").value(1))
                .andExpect(jsonPath("$.downloadUrl").exists())
                .andReturn();
        JsonNode body = objectMapper.readTree(download.getResponse().getContentAsString(StandardCharsets.UTF_8));
        String downloadUrl = body.get("downloadUrl").asText();
        assertThat(downloadUrl).startsWith("/api/v1/files/download?token=");

        // 签名链接无需再次带令牌即可取到 CSV 本体（TECH-13）
        MvcResult file = mvc.perform(get(downloadUrl)).andExpect(status().isOk()).andReturn();
        assertThat(file.getResponse().getContentType()).contains("text/csv");
        String csv = new String(file.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).contains("学号").contains("姓名").contains("会员类型");

        // 二次下载复用同一文件，不重复生成
        mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + mentor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileId").value(body.get("fileId").asText()));

        mvc.perform(get("/api/v1/exports/" + jobId).header("Authorization", "Bearer " + mentor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rowCount").value(1))
                .andExpect(jsonPath("$.finishedAt").exists());
    }

    @Test
    void scopedExportOnlyContainsOwnRows_TECH11() throws Exception {
        MemberSession scoped = officeMember();
        String scopedJob = requestExport(scoped.token(), "MEMBERS");
        mvc.perform(post("/api/v1/exports/" + scopedJob + "/approve")
                        .header("Authorization", "Bearer " + presidentToken()))
                .andExpect(status().isOk());
        int scopedRows = downloadRowCount(scopedJob, scoped.token());
        assertThat(scopedRows).isEqualTo(1);

        // GLOBAL 范围（主席）看到的是全量会员，必然多于 SELF
        String president = presidentToken();
        String globalJob = requestExport(president, "MEMBERS");
        // 主席本人也是申请人，不能自批 → 由另一位主席审批
        mvc.perform(post("/api/v1/exports/" + globalJob + "/approve")
                        .header("Authorization", "Bearer " + anotherPresidentToken()))
                .andExpect(status().isOk());
        int globalRows = downloadRowCount(globalJob, president);
        assertThat(globalRows).isGreaterThan(scopedRows);
    }

    @Test
    void rejectRequiresReasonAndBlocksDownload() throws Exception {
        MemberSession mentor = officeMember();
        String jobId = requestExport(mentor.token(), "ATTENDANCE");

        mvc.perform(post("/api/v1/exports/" + jobId + "/reject")
                        .header("Authorization", "Bearer " + presidentToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXPORT_REJECT_REASON_REQUIRED"));

        mvc.perform(post("/api/v1/exports/" + jobId + "/reject")
                        .header("Authorization", "Bearer " + presidentToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"数据范围应改用学期报表\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value("数据范围应改用学期报表"));

        mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + mentor.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EXPORT_REJECTED"));
    }

    @Test
    void onlyRequesterOrGlobalDownloaderMayFetch() throws Exception {
        MemberSession mentor = officeMember();
        String jobId = requestExport(mentor.token(), "TEAMS");
        mvc.perform(post("/api/v1/exports/" + jobId + "/approve")
                        .header("Authorization", "Bearer " + presidentToken()))
                .andExpect(status().isOk());

        // 另一位有 export:download 但非申请人的干事，且无 GLOBAL 授予
        String officeUser = newUsername("office");
        createAccount(officeUser, "干事", "OFFICE", "SELF");
        String officeToken = loginToken(officeUser, TEST_PASSWORD);
        mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + officeToken))
                .andExpect(status().isForbidden());

        // 无 export:download 的会员直接 403
        MemberSession plain = becomeMember("nodl", "MEMBER");
        mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + plain.token()))
                .andExpect(status().isForbidden());

        // 申请人本人可下载
        mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + mentor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    // ------------------------------------------------------------------ 辅助

    private MemberSession officeMember() throws Exception {
        return becomeMember("office", "OFFICE");
    }

    private String presidentToken() throws Exception {
        String username = newUsername("president");
        createAccount(username, "主席", "PRESIDENT", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String anotherPresidentToken() throws Exception {
        String username = newUsername("president2");
        createAccount(username, "主席二", "PRESIDENT", "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    private String requestExport(String token, String jobType) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/exports")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"" + jobType + "\",\"format\":\"CSV\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("id").asText();
    }

    private int downloadRowCount(String jobId, String token) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/exports/" + jobId + "/download")
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        if (result.getResponse().getStatus() != 200) {
            throw new IllegalStateException("download " + result.getResponse().getStatus() + " "
                    + result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        }
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("rowCount").asInt();
    }
}