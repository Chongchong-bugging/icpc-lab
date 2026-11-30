package cn.edu.scuec.icpc.lab.system;

import static org.assertj.core.api.Assertions.assertThat;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 备份快照与恢复前校验（WP-P0-33 / NFR-06 / AT-12）。
 */
@SpringBootTest
@AutoConfigureMockMvc
class BackupTest extends ApiTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void sysadminCreatesBackupAndListsIt_AT12() throws Exception {
        String token = adminToken();

        MvcResult created = mockMvc.perform(post("/api/v1/system/backups")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.formatVersion").value(1))
                .andExpect(jsonPath("$.tableCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(40)))
                .andExpect(jsonPath("$.rowCount").isNumber())
                .andExpect(jsonPath("$.sha256").isString())
                .andExpect(jsonPath("$.fileId").isString())
                .andReturn();
        String id = readJson(created).get("id").toString();
        assertThat(id).isNotBlank();

        mockMvc.perform(get("/api/v1/system/backups")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + id + "')]").exists());
    }

    @Test
    void verifyChecksChecksumAndTableSet_AT12() throws Exception {
        String token = adminToken();
        MvcResult created = mockMvc.perform(post("/api/v1/system/backups")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String id = readJson(created).get("id").toString();

        mockMvc.perform(post("/api/v1/system/backups/" + id + "/verify")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.checks[0].name").value("附件 sha256 与记录一致"))
                .andExpect(jsonPath("$.message").value("备份校验通过，可按 runbook 恢复"));

        mockMvc.perform(get("/api/v1/system/backups")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + id + "')].status").value("VERIFIED"));
    }

    @Test
    void backupEndpointsAreSysadminOnly_AT12() throws Exception {
        String president = loginToken(
                createAccount(newUsername("bak-pres"), "备份测试主席", "PRESIDENT", "GLOBAL").get("username").asText(),
                TEST_PASSWORD);
        String member = becomeMember("bak-mem", "MEMBER").token();

        mockMvc.perform(get("/api/v1/system/backups")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/system/backups")
                        .header("Authorization", "Bearer " + president))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/system/backups")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/system/backups/" + java.util.UUID.randomUUID() + "/verify")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownBackupVerificationIsNotFound() throws Exception {
        mockMvc.perform(post("/api/v1/system/backups/" + java.util.UUID.randomUUID() + "/verify")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readJson(MvcResult result) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readValue(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8), Map.class);
    }
}