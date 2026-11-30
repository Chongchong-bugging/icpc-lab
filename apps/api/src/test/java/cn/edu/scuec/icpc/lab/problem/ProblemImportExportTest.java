package cn.edu.scuec.icpc.lab.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P1-02 验收（FR-41）：题目批量导入的字段校验、文件内/库内去重、错误行下载，
 * 以及与服务端同权限同筛选的 CSV 导出和导出审计（DATA-11 / DATA-12 / DATA-13）。
 */
class ProblemImportExportTest extends ApiTestSupport {

    private static final String IMPORTS = "/api/v1/imports";
    private static final String PROBLEMS = "/api/v1/problems";

    @Test
    void previewReportsDuplicatesAndFieldErrorsThenRejectsApply() throws Exception {
        String token = adminToken();
        String code = rootCategoryCode(token);
        String title = "导入题 " + newUsername("im");
        String csv = "标题,来源,主算法编码,链接,难度,题面\n"
                + title + ",CODEFORCES," + code + ",https://codeforces.com/1,5,题意\n"
                + title + ",CODEFORCES," + code + ",,,\n"
                + title + " 二,CODEFORCES,NO_SUCH_ALGO,,,\n"
                + title + " 三,CODEFORCES," + code + ",not-a-url,99,\n";

        JsonNode preview = preview(token, csv);
        assertThat(preview.get("totalRows").asInt()).isEqualTo(4);
        assertThat(preview.get("validRows").asInt()).isEqualTo(1);
        assertThat(preview.get("invalidRows").asInt()).isEqualTo(3);
        List<String> codes = new java.util.ArrayList<>();
        preview.get("errors").forEach(error -> codes.add(error.get("code").asText()));
        assertThat(codes).contains("DUPLICATE_PROBLEM_IN_FILE", "CATEGORY_NOT_FOUND", "INVALID_LINK", "INVALID_DIFFICULTY");

        // 错误行未修正前整批拒绝（DOM-24）
        mvc.perform(multipart(IMPORTS + "/" + preview.get("id").asText() + "/apply")
                        .file(file(csv))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORT_HAS_ERRORS"));
    }

    @Test
    void cleanFileImportsAsDraftAndIsIdempotent() throws Exception {
        String token = adminToken();
        String code = rootCategoryCode(token);
        String first = "导入成功题A " + newUsername("ok");
        String second = "导入成功题B " + newUsername("ok");
        String csv = "标题,来源,主算法编码,链接,难度,题面\n"
                + first + ",CODEFORCES," + code + ",https://codeforces.com/100,3,题意A\n"
                + second + ",LUOGU," + code + ",,,\n";

        JsonNode preview = preview(token, csv);
        assertThat(preview.get("validRows").asInt()).isEqualTo(2);
        assertThat(preview.get("invalidRows").asInt()).isEqualTo(0);

        MvcResult applied = mvc.perform(multipart(IMPORTS + "/" + preview.get("id").asText() + "/apply")
                        .file(file(csv))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = read(applied);
        assertThat(body.get("status").asText()).isEqualTo("APPLIED");

        // 同一文件重复预检返回原批次（幂等）
        JsonNode again = preview(token, csv);
        assertThat(again.get("id").asText()).isEqualTo(preview.get("id").asText());
        assertThat(again.get("duplicate").asBoolean()).isTrue();

        MvcResult listed = mvc.perform(get(PROBLEMS).param("keyword", first)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page = read(listed);
        assertThat(page.get("total").asLong()).isEqualTo(1);
        JsonNode problem = page.get("items").get(0);
        assertThat(problem.get("title").asText()).isEqualTo(first);
        assertThat(problem.get("reviewStatus").asText()).isEqualTo("DRAFT");
        assertThat(problem.get("source").asText()).isEqualTo("CODEFORCES");
        assertThat(problem.get("algorithms").get(0).get("primary").asBoolean()).isTrue();
    }

    @Test
    void exportCsvFollowsSameFiltersAndRecordsAudit() throws Exception {
        String token = adminToken();
        String code = rootCategoryCode(token);
        String keyword = "EXPORT" + newUsername("x").replaceAll("[^0-9a-zA-Z]", "");
        String csv = "标题,来源,主算法编码,链接,难度,题面\n"
                + keyword + " 甲,CODEFORCES," + code + ",,,\n"
                + keyword + " 乙,LUOGU," + code + ",,,\n";
        JsonNode preview = preview(token, csv);
        mvc.perform(multipart(IMPORTS + "/" + preview.get("id").asText() + "/apply")
                        .file(file(csv))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        MvcResult result = mvc.perform(get(PROBLEMS + "/export.csv")
                        .param("keyword", keyword)
                        .param("source", "CODEFORCES")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String exported = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(exported).startsWith("\uFEFF编码,标题,来源,主算法");
        assertThat(exported).contains(keyword + " 甲");
        assertThat(exported).doesNotContain(keyword + " 乙");
        assertThat(result.getResponse().getHeader("X-Exported-Rows")).isEqualTo("1");

        MvcResult audit = mvc.perform(get("/api/v1/audit-logs").param("action", "problem.export")
                        .param("page", "0").param("size", "10")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page = read(audit);
        assertThat(page.get("total").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void unsupportedKindIsRejected() throws Exception {
        String token = adminToken();
        mvc.perform(multipart(IMPORTS + "/preview").file(file("标题,来源,主算法编码\n甲,CODEFORCES,X\n"))
                        .param("kind", "OJ_PROBLEM")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORT_KIND_INVALID"));
    }

    // ------------------------------------------------------------------ 辅助

    private JsonNode preview(String token, String csv) throws Exception {
        MvcResult result = mvc.perform(multipart(IMPORTS + "/preview").file(file(csv))
                        .param("kind", "PROBLEM")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return read(result);
    }

    private MockMultipartFile file(String csv) {
        return new MockMultipartFile("file", "problems.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String rootCategoryCode(String token) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/algorithm-categories").param("includeInactive", "false")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = read(result);
        assertThat(body.size()).isGreaterThanOrEqualTo(1);
        return body.get(0).get("code").asText();
    }
}