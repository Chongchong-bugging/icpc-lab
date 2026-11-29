package cn.edu.scuec.icpc.lab.security;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WP-P0-26 权限回归（TECH-09 / TECH-10 / NFR-02/03）：
 * 以 docs/security/权限矩阵.md §4 与 SeedRunner.rolePermissions() 为基线，
 * 锁住 11 个角色在 B4 新增竞赛/导出权限码上的「有/无」，多一条或少一条都失败。
 */
class PermissionRegressionTest extends ApiTestSupport {

    private record RoleExpectation(List<String> mustHave, List<String> mustNotHave) {
    }

    private static final Map<String, RoleExpectation> BASELINE = baseline();

    private static Map<String, RoleExpectation> baseline() {
        Map<String, RoleExpectation> map = new LinkedHashMap<>();
        map.put("APPLICANT", new RoleExpectation(
                List.of("profile:read:self", "application:create", "contest:read", "rule:read"),
                List.of("registration:create", "plan:read", "task:read", "team:create",
                        "export:request", "export:approve", "result:write")));
        map.put("MEMBER", new RoleExpectation(
                List.of("contest:read", "registration:create", "team:create", "member:read",
                        "plan:read", "task:read", "attendance:read", "file:upload"),
                List.of("contest:write", "registration:review", "result:write", "result:verify",
                        "export:request", "export:approve", "export:download",
                        "plan:write", "plan:publish", "team:approve", "attendance:write")));
        map.put("TEAM_MEMBER", new RoleExpectation(
                List.of("contest:read", "registration:create", "team:create", "plan:read", "task:read"),
                List.of("contest:write", "result:write", "export:approve", "plan:publish")));
        map.put("CAPTAIN", new RoleExpectation(
                List.of("contest:read", "registration:create", "team:manage", "team:create",
                        "profile:read:scoped", "report:read", "report:read:scoped"),
                List.of("contest:write", "registration:review", "result:write",
                        "export:approve", "plan:publish", "team:approve")));
        map.put("MENTOR", new RoleExpectation(
                List.of("plan:read", "plan:write", "task:write", "task:assign", "registration:review",
                        "result:write", "export:request", "team:approve", "attendance:amend"),
                List.of("plan:publish", "plan:approve", "contest:write", "result:verify",
                        "export:approve", "export:download", "member:write")));
        map.put("MINISTER", new RoleExpectation(
                List.of("plan:publish", "contest:write", "registration:review", "result:verify",
                        "member:write", "member:exit", "export:request"),
                List.of("export:approve", "account:read", "role:assign", "system:config", "job:run")));
        map.put("PRESIDENT", new RoleExpectation(
                List.of("contest:write", "result:verify", "plan:publish", "export:approve",
                        "export:request", "export:download", "audit:read", "rule:write"),
                List.of("account:read", "role:assign", "system:config", "job:run")));
        map.put("COUNCIL", new RoleExpectation(
                List.of("member:exit", "report:read", "contest:read", "plan:read", "member:read"),
                List.of("contest:write", "task:write", "registration:review",
                        "export:request", "export:approve", "member:write")));
        map.put("ADVISOR", new RoleExpectation(
                List.of("export:approve", "export:download", "result:verify", "plan:approve",
                        "application:review", "member:assess"),
                List.of("task:write", "plan:write", "member:write", "contest:write",
                        "registration:create", "team:create")));
        map.put("OFFICE", new RoleExpectation(
                List.of("export:request", "export:download", "application:review", "report:read"),
                List.of("export:approve", "result:write", "plan:write", "task:write",
                        "contest:write", "registration:review")));
        map.put("SYSADMIN", new RoleExpectation(
                List.of("account:read", "role:assign", "audit:read", "system:config",
                        "job:run", "contest:read"),
                List.of("export:approve", "application:review", "result:verify",
                        "plan:approve", "plan:publish", "team:approve")));
        return map;
    }

    private Set<String> permissionsOf(String token) throws Exception {
        JsonNode me = objectMapper.readTree(mvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        Set<String> codes = new TreeSet<>();
        me.get("permissions").forEach(node -> codes.add(node.asText()));
        return codes;
    }

    private String tokenOf(String roleCode) throws Exception {
        String username = newUsername("perm" + roleCode.toLowerCase());
        createAccount(username, "权限基线 " + roleCode, roleCode, "GLOBAL");
        return loginToken(username, TEST_PASSWORD);
    }

    @Test
    @DisplayName("11 个角色的权限码基线（含 B4 的 contest/registration/result/export 码）")
    void rolePermissionBaselineMatchesMatrix() throws Exception {
        for (Map.Entry<String, RoleExpectation> entry : BASELINE.entrySet()) {
            String role = entry.getKey();
            RoleExpectation expected = entry.getValue();
            Set<String> actual = permissionsOf(tokenOf(role));

            assertThat(actual)
                    .as("%s 缺少应有权限", role)
                    .containsAll(expected.mustHave());
            assertThat(actual)
                    .as("%s 不应持有的权限", role)
                    .doesNotContainAnyElementsOf(expected.mustNotHave());
        }
    }

    @Test
    @DisplayName("AT-11：普通会员访问账号/角色/导出审批等全局端点被拒 403")
    void memberCannotReachGlobalAdminEndpoints_AT11() throws Exception {
        String member = tokenOf("MEMBER");
        mvc.perform(get("/api/v1/roles").header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/accounts").header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/exports/all").header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/exports/" + UUID.randomUUID() + "/approve")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AT-11：队长/离任部长角色同样不得读取账号与审计类资源")
    void captainAndCouncilCannotReadAdminResources_AT11() throws Exception {
        for (String role : List.of("CAPTAIN", "COUNCIL")) {
            String token = tokenOf(role);
            mvc.perform(get("/api/v1/accounts").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/roles").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("ENG-07：SYSADMIN 不得替业务角色审批（导出审批/申请审核/成绩发布）")
    void sysadminCannotApproveBusinessActions_ENG07() throws Exception {
        String sysadmin = tokenOf("SYSADMIN");
        mvc.perform(post("/api/v1/exports/" + UUID.randomUUID() + "/approve")
                        .header("Authorization", "Bearer " + sysadmin))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/applications/" + UUID.randomUUID() + "/review")
                        .header("Authorization", "Bearer " + sysadmin)
                        .contentType("application/json")
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/contests/" + UUID.randomUUID() + "/results/publish")
                        .header("Authorization", "Bearer " + sysadmin))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AT-11：未认证请求 401，且不泄露资源存在性")
    void unauthenticatedRequestsAreRejected_AT11() throws Exception {
        mvc.perform(get("/api/v1/teams"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/exports/all"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}