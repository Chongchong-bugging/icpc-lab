package cn.edu.scuec.icpc.lab.recommendation;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FR-36 训练题推荐：按知识点薄弱项、目标与完成情况推荐，并解释依据；允许人工调整（隐藏/优先）。
 * 只做建议展示，不改变任务分配（红线：阈值只提示）。
 */
@Service
public class RecommendationService {

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;
    private final ScopeGuard scopeGuard;
    private final AuditService auditService;

    public RecommendationService(JdbcTemplate jdbc, CurrentUser currentUser, ScopeGuard scopeGuard,
                                 AuditService auditService) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.scopeGuard = scopeGuard;
        this.auditService = auditService;
    }

    public UUID actor() {
        return actorId();
    }

    public RecommendationView recommendMine(int limit) {
        scopeGuard.requireAnyScope("profile:read:self");
        return recommend(actorId(), limit);
    }

    public RecommendationView recommend(UUID personId, int limit) {
        UUID actor = actorId();
        if (personId.equals(actor)) {
            scopeGuard.requireAnyScope("profile:read:self");
        } else {
            scopeGuard.requireAnyScope("report:read");
            scopeGuard.assertCanAccessPerson(personId, "report:read");
        }
        List<WeakCategory> weaknesses = weaknesses(personId);
        List<RecommendationItem> items = new ArrayList<>();
        int size = Math.max(1, Math.min(limit, 30));
        for (WeakCategory weak : weaknesses) {
            List<Object> args = new ArrayList<>();
            args.add(weak.categoryId());
            args.add(weak.categoryId());
            args.add(personId);
            String sql = """
                    select p.id, p.code, p.title, p.difficulty,
                           coalesce(a.action, '') as adjustment
                      from problem p
                      join problem_algorithm pa on pa.problem_id = p.id and pa.is_primary = true
                      left join recommendation_adjustment a
                             on a.problem_id = p.id and a.person_id = ?
                     where p.active = true and p.review_status = 'APPROVED'
                       and (pa.category_id = ? or pa.category_id in
                            (select id from algorithm_category where parent_id = ?))
                       and p.id not in (
                           select tc.problem_id from task_completion tc
                             join task_assignment ta on ta.id = tc.assignment_id
                            where ta.assignee_type = 'PERSON' and ta.assignee_id = ?
                              and tc.counted = true)
                       and coalesce(a.action, '') <> 'HIDE'
                     order by case when a.action = 'PIN' then 0 else 1 end, p.difficulty nulls last, p.code
                     limit ?
                    """;
            List<RecommendationItem> found = jdbc.query(sql, (rs, row) -> new RecommendationItem(
                    rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("title"),
                    rs.getString("difficulty"), weak.categoryName(),
                    "薄弱知识点「" + weak.categoryName() + "」完成率 " + weak.percent() + "%（"
                            + weak.completed() + "/" + weak.total() + "）",
                    "PIN".equals(rs.getString("adjustment"))), personId, weak.categoryId(),
                    weak.categoryId(), personId, size - items.size());
            items.addAll(found);
            if (items.size() >= size) {
                break;
            }
        }
        List<RecommendationItem> limited = items.size() > size ? items.subList(0, size) : items;
        return new RecommendationView(personId, weaknesses, limited,
                weaknesses.isEmpty() ? List.of("暂无完成数据，先通过任务或模拟赛沉淀记录") : List.of());
    }

    @Transactional
    public Map<String, Object> adjust(AdjustCommand command) {
        scopeGuard.requireAnyScope("problem:write");
        if (command.personId() == null || command.problemId() == null
                || command.action() == null || !List.of("HIDE", "PIN").contains(command.action())) {
            throw ApiException.badRequest("RECOMMENDATION_ADJUSTMENT_INVALID", "对象/题目/动作必填，动作仅 HIDE/PIN");
        }
        if (command.reason() == null || command.reason().isBlank()) {
            throw ApiException.badRequest("RECOMMENDATION_ADJUSTMENT_INVALID", "必须说明调整原因");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into recommendation_adjustment (id, person_id, problem_id, action, reason, created_by)
                values (?, ?, ?, ?, ?, ?)
                """, id, command.personId(), command.problemId(), command.action(),
                command.reason(), actorId());
        auditService.record("recommendation.adjust", "recommendation_adjustment", id, null,
                Map.of("action", command.action()), command.reason());
        return Map.of("id", id, "action", command.action());
    }

    public List<Map<String, Object>> adjustments(UUID personId) {
        return jdbc.query("""
                select a.id, a.problem_id, p.title, a.action, a.reason, a.created_at
                  from recommendation_adjustment a join problem p on p.id = a.problem_id
                 where a.person_id = ? order by a.created_at desc limit 100
                """, (rs, row) -> Map.<String, Object>of(
                "id", rs.getObject("id", UUID.class),
                "problemId", rs.getObject("problem_id", UUID.class),
                "title", rs.getString("title"),
                "action", rs.getString("action"),
                "reason", rs.getString("reason")), personId);
    }

    private List<WeakCategory> weaknesses(UUID personId) {
        List<WeakCategory> rows = jdbc.query("""
                select cat.id, cat.name,
                       (select count(*) from problem pr
                          join problem_algorithm pa on pa.problem_id = pr.id and pa.is_primary = true
                         where pr.active = true and pr.review_status = 'APPROVED'
                           and (pa.category_id = cat.id or pa.category_id in
                                (select id from algorithm_category where parent_id = cat.id))) as total,
                       (select count(distinct tc.problem_id) from task_completion tc
                          join task_assignment ta on ta.id = tc.assignment_id
                          join problem_algorithm pa on pa.problem_id = tc.problem_id and pa.is_primary = true
                         where ta.assignee_type = 'PERSON' and ta.assignee_id = ?
                           and tc.counted = true
                           and (pa.category_id = cat.id or pa.category_id in
                                (select id from algorithm_category where parent_id = cat.id))) as completed
                  from algorithm_category cat
                 where cat.parent_id is null and cat.active = true
                 order by cat.name
                """, (rs, row) -> {
            long total = rs.getLong("total");
            long completed = rs.getLong("completed");
            int percent = total == 0 ? 0 : (int) Math.round(completed * 100.0 / total);
            return new WeakCategory(rs.getObject("id", UUID.class), rs.getString("name"),
                    total, completed, percent);
        }, personId);
        List<WeakCategory> weak = new ArrayList<>(rows.stream()
                .filter(row -> row.total() > 0 && row.percent() < 60)
                .sorted((a, b) -> Integer.compare(a.percent(), b.percent()))
                .limit(3).toList());
        if (weak.isEmpty()) {
            weak.addAll(rows.stream().filter(row -> row.total() > 0)
                    .sorted((a, b) -> Integer.compare(a.percent(), b.percent())).limit(1).toList());
        }
        return weak;
    }

    private UUID actorId() {
        return currentUser.principal().personId();
    }

    public record RecommendCommand(UUID personId, Integer limit) {
    }

    public record AdjustCommand(UUID personId, UUID problemId, String action, String reason) {
    }

    public record WeakCategory(UUID categoryId, String categoryName, long total, long completed,
                               int percent) {
    }

    public record RecommendationItem(UUID problemId, String code, String title, String difficulty,
                                     String categoryName, String reason, boolean pinned) {
    }

    public record RecommendationView(UUID personId, List<WeakCategory> weaknesses,
                                     List<RecommendationItem> items, List<String> notes) {
    }
}