package cn.edu.scuec.icpc.lab.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.scuec.icpc.lab.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * WP-P1-05 验收：知识点学习路线（前置 → 目标 → 后继）与环路拒绝（FR-39 / DOM-20）。
 */
class CategoryRouteTest extends ApiTestSupport {

    private static final String BASE = "/api/v1/algorithm-categories";

    @Test
    void routeOrdersPrerequisitesThenTargetThenDownstream_FR39() throws Exception {
        String admin = adminToken();
        String target = createCategory(admin, "目标分类");
        String prerequisite = createCategory(admin, "前置分类");
        String downstream = createCategory(admin, "后继分类");
        relate(admin, target, prerequisite);
        relate(admin, downstream, target);

        String member = becomeMember("route", "MEMBER").token();
        MvcResult result = mvc.perform(get(BASE + "/" + target + "/route")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(target))
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.steps[0].name").value(org.hamcrest.Matchers.startsWith("前置分类")))
                .andExpect(jsonPath("$.steps[0].target").value(false))
                .andExpect(jsonPath("$.steps[1].name").value(org.hamcrest.Matchers.startsWith("目标分类")))
                .andExpect(jsonPath("$.steps[1].target").value(true))
                .andExpect(jsonPath("$.steps[2].name").value(org.hamcrest.Matchers.startsWith("后继分类")))
                .andExpect(jsonPath("$.steps[2].downstream").value(true))
                .andReturn();
        JsonNode steps = objectMapper.readTree(result.getResponse().getContentAsString()).get("steps");
        assertThat(steps.get(0).get("order").asInt()).isEqualTo(1);
        assertThat(steps.get(1).get("order").asInt()).isEqualTo(2);
        assertThat(steps.get(2).get("order").asInt()).isEqualTo(3);
        assertThat(steps.get(1).get("prerequisites").get(0).asText()).startsWith("前置分类");
    }

    @Test
    void routeRejectsCyclesAtWriteTime_DOM20() throws Exception {
        String admin = adminToken();
        String first = createCategory(admin, "环A");
        String second = createCategory(admin, "环B");
        relate(admin, first, second);

        mvc.perform(post(BASE + "/" + second + "/relations")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prerequisiteId\":\"" + first + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_RELATION_CYCLE"));
    }

    @Test
    void routeOfUnknownCategoryIsNotFound() throws Exception {
        String member = becomeMember("route404", "MEMBER").token();
        mvc.perform(get(BASE + "/" + UUID.randomUUID() + "/route")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ 辅助

    private String createCategory(String token, String name) throws Exception {
        String code = "RT" + newUsername("c").replaceAll("[^0-9a-zA-Z]", "");
        String uniqueName = name + " " + newUsername("n").replaceAll("[^0-9a-zA-Z]", "");
        MvcResult result = mvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"" + uniqueName + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private void relate(String token, String categoryId, String prerequisiteId) throws Exception {
        mvc.perform(post(BASE + "/" + categoryId + "/relations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prerequisiteId\":\"" + prerequisiteId + "\"}"))
                .andExpect(status().isOk());
    }
}