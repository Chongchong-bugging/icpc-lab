package cn.edu.scuec.icpc.lab.problem;

import cn.edu.scuec.icpc.lab.audit.AuditService;
import cn.edu.scuec.icpc.lab.category.AlgorithmCategory;
import cn.edu.scuec.icpc.lab.category.AlgorithmCategoryRepository;
import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.common.PageResponse;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import cn.edu.scuec.icpc.lab.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 题目与标签服务（WP-P0-12 / FR-06 / DOM-19 / DOM-22 / DOM-23）。
 * 每题恰好一个主算法；同来源同标题重复必须显式拒绝，不得静默覆盖。
 */
@Service
public class ProblemService {

    private static final Set<String> TAG_TYPES = Set.of("TYPE", "SKILL", "YEAR", "LEVEL");
    private static final int MAX_PAGE_SIZE = 100;

    private final ProblemRepository problems;
    private final TagRepository tags;
    private final AlgorithmCategoryRepository categories;
    private final JdbcTemplate jdbc;
    private final ScopeGuard scopeGuard;
    private final CurrentUser currentUser;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public ProblemService(ProblemRepository problems, TagRepository tags, AlgorithmCategoryRepository categories,
                          JdbcTemplate jdbc, ScopeGuard scopeGuard, CurrentUser currentUser,
                          AuditService auditService, ObjectMapper objectMapper) {
        this.problems = problems;
        this.tags = tags;
        this.categories = categories;
        this.jdbc = jdbc;
        this.scopeGuard = scopeGuard;
        this.currentUser = currentUser;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------ 查询

    @Transactional(readOnly = true)
    public PageResponse<ProblemView> list(String source, UUID categoryId, UUID tagId, String keyword,
                                          Boolean active, int page, int size) {
        scopeGuard.requireAnyScope("problem:read");
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Filter filter = filter(source, categoryId, tagId, keyword, active);
        String where = filter.where();
        List<Object> params = filter.params();
        Long total = jdbc.queryForObject("select count(*) from problem p" + where, Long.class, params.toArray());
        List<Object> paged = new ArrayList<>(params);
        paged.add(safeSize);
        paged.add((long) safePage * safeSize);
        List<UUID> ids = jdbc.queryForList("select p.id from problem p" + where
                + " order by p.created_at desc, p.id limit ? offset ?", UUID.class, paged.toArray());
        return new PageResponse<>(views(ids), safePage, safeSize, total == null ? 0 : total);
    }

    /**
     * 题目导出（WP-P1-02 / FR-41 / DATA-12 / DATA-13）：与列表同源同权限、筛选条件一致，
     * 同步返回 CSV 并记录导出审计（筛选条件 + 行数）。超过 5000 行要求收窄筛选条件。
     */
    @Transactional(readOnly = true)
    public String exportCsv(java.util.List<UUID> categoryIds, String difficulty, String source,
                            Boolean hasSolution, String keyword, Boolean active) {
        scopeGuard.requireAnyScope("problem:read");
        Filter filter = searchFilter(categoryIds, difficulty, source, hasSolution, keyword, active,
                !scopeGuard.has("problem:write"));
        List<Map<String, Object>> rows = jdbc.queryForList("select p.id, p.code, p.title, p.source, p.link,"
                + " p.difficulty, p.review_status, p.active,"
                + " (select ac.code from problem_algorithm pa join algorithm_category ac on ac.id = pa.category_id"
                + "  where pa.problem_id = p.id and pa.is_primary = true) as primary_code"
                + " from problem p" + filter.where() + " order by p.created_at desc, p.id limit 5001",
                filter.params().toArray());
        if (rows.size() > 5000) {
            throw ApiException.badRequest("EXPORT_TOO_LARGE", "单次导出不超过 5000 行，请收窄筛选条件");
        }
        Map<UUID, List<String>> tagsByProblem = new LinkedHashMap<>();
        if (!rows.isEmpty()) {
            List<UUID> ids = rows.stream().map(row -> (UUID) row.get("id")).toList();
            String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
            for (Map<String, Object> row : jdbc.queryForList("select pt.problem_id, t.name from problem_tag pt"
                    + " join tag t on t.id = pt.tag_id where pt.problem_id in (" + placeholders + ")"
                    + " order by t.name", ids.toArray())) {
                tagsByProblem.computeIfAbsent((UUID) row.get("problem_id"), key -> new ArrayList<>())
                        .add(String.valueOf(row.get("name")));
            }
        }
        StringBuilder csv = new StringBuilder("\uFEFF编码,标题,来源,主算法,难度,审核状态,链接,标签,启用\n");
        for (Map<String, Object> row : rows) {
            csv.append(escape(row.get("code"))).append(',')
                    .append(escape(row.get("title"))).append(',')
                    .append(escape(row.get("source"))).append(',')
                    .append(escape(row.get("primary_code"))).append(',')
                    .append(escape(row.get("difficulty"))).append(',')
                    .append(escape(row.get("review_status"))).append(',')
                    .append(escape(row.get("link"))).append(',')
                    .append(escape(String.join("|", tagsByProblem.getOrDefault((UUID) row.get("id"), List.of()))))
                    .append(',')
                    .append(Boolean.TRUE.equals(row.get("active")) ? "是" : "否").append('\n');
        }
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("source", source);
        filters.put("categoryIds", categoryIds == null || categoryIds.isEmpty() ? null
                : categoryIds.stream().map(UUID::toString).toList());
        filters.put("difficulty", difficulty);
        filters.put("hasSolution", hasSolution);
        filters.put("keyword", keyword);
        filters.put("active", active);
        auditService.record("problem.export", "problem", null, null,
                Map.of("filters", filterSummary(filters), "rowCount", rows.size()), null);
        return csv.toString();
    }

    private Map<String, Object> filterSummary(Map<String, Object> filters) {
        Map<String, Object> summary = new LinkedHashMap<>();
        filters.forEach((key, value) -> {
            if (value != null) {
                summary.put(key, value);
            }
        });
        return summary;
    }

    private String escape(Object value) {
        String text = value == null ? "" : String.valueOf(value);
        if (text.contains(",") || text.contains("\"") || text.contains("\n")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    private Filter filter(String source, UUID categoryId, UUID tagId, String keyword, Boolean active) {
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1 = 1");
        if (source != null && !source.isBlank()) {
            where.append(" and p.source_key = ?");
            params.add(source.trim().toLowerCase(Locale.ROOT));
        }
        if (active != null) {
            where.append(" and p.active = ?");
            params.add(active);
        }
        if (categoryId != null) {
            where.append(" and exists (select 1 from problem_algorithm pa where pa.problem_id = p.id"
                    + " and pa.category_id = ? and pa.active = true)");
            params.add(categoryId);
        }
        if (tagId != null) {
            where.append(" and exists (select 1 from problem_tag pt where pt.problem_id = p.id and pt.tag_id = ?)");
            params.add(tagId);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (lower(p.title) like ? or lower(coalesce(p.code, '')) like ?)");
            String like = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
            params.add(like);
            params.add(like);
        }
        return new Filter(where.toString(), params);
    }

    private Filter searchFilter(List<UUID> categoryIds, String difficulty, String source, Boolean hasSolution,
                                String keyword, Boolean active, boolean approvedOnly) {
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1 = 1");
        if (approvedOnly) {
            where.append(" and p.review_status = 'APPROVED'");
        }
        if (categoryIds != null && !categoryIds.isEmpty()) {
            where.append(" and exists (select 1 from problem_algorithm pa where pa.problem_id = p.id"
                            + " and pa.active = true and pa.category_id in (")
                    .append(String.join(",", categoryIds.stream().map(id -> "?").toList())).append("))");
            params.addAll(categoryIds);
        }
        if (difficulty != null && !difficulty.isBlank()) {
            where.append(" and lower(coalesce(p.difficulty, '')) = ?");
            params.add(difficulty.trim().toLowerCase(Locale.ROOT));
        }
        if (source != null && !source.isBlank()) {
            where.append(" and p.source_key = ?");
            params.add(source.trim().toLowerCase(Locale.ROOT));
        }
        if (active != null) {
            where.append(" and p.active = ?");
            params.add(active);
        }
        if (hasSolution != null) {
            where.append(hasSolution
                    ? " and p.solution_url is not null and trim(p.solution_url) <> ''"
                    : " and (p.solution_url is null or trim(p.solution_url) = '')");
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (lower(p.title) like ? or lower(coalesce(p.code, '')) like ?)");
            String like = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
            params.add(like);
            params.add(like);
        }
        return new Filter(where.toString(), params);
    }

    private record Filter(String where, List<Object> params) {
    }

    @Transactional(readOnly = true)
    public ProblemView get(UUID id) {
        scopeGuard.requireAnyScope("problem:read");
        return views(List.of(require(id).getId())).get(0);
    }

    /**
     * 多维组合检索（WP-P1-03 / FR-44）：算法分类（含子类，按分类 id 列表）/ 难度 / 来源（OJ 或比赛）/
     * 是否有题解 / 完成状态 / 关键词 可任意组合；完成状态以 `task_completion.counted = true` 为准（Q-P1-02）。
     * 查询他人完成情况需要报表范围（report:read）。
     */
    @Transactional(readOnly = true)
    public PageResponse<ProblemView> search(List<UUID> categoryIds, String difficulty, String source,
                                            Boolean hasSolution, Boolean completed, String keyword,
                                            Boolean active, UUID personId, int page, int size) {
        scopeGuard.requireAnyScope("problem:read");
        UUID completionOf = personId == null ? currentUser.principal().personId() : personId;
        if (!completionOf.equals(currentUser.principal().personId())) {
            scopeGuard.requireAnyScope("report:read");
            scopeGuard.assertCanAccessPerson(completionOf, "problem:read");
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1 = 1");
        if (!scopeGuard.has("problem:write")) {
            where.append(" and p.review_status = 'APPROVED'");
        }
        if (categoryIds != null && !categoryIds.isEmpty()) {
            where.append(" and exists (select 1 from problem_algorithm pa where pa.problem_id = p.id"
                    + " and pa.active = true and pa.category_id in (")
                    .append(String.join(",", categoryIds.stream().map(id -> "?").toList())).append("))");
            params.addAll(categoryIds);
        }
        if (difficulty != null && !difficulty.isBlank()) {
            where.append(" and lower(coalesce(p.difficulty, '')) = ?");
            params.add(difficulty.trim().toLowerCase(Locale.ROOT));
        }
        if (source != null && !source.isBlank()) {
            where.append(" and p.source_key = ?");
            params.add(source.trim().toLowerCase(Locale.ROOT));
        }
        if (active != null) {
            where.append(" and p.active = ?");
            params.add(active);
        }
        if (hasSolution != null) {
            where.append(hasSolution
                    ? " and p.solution_url is not null and trim(p.solution_url) <> ''"
                    : " and (p.solution_url is null or trim(p.solution_url) = '')");
        }
        if (completed != null) {
            String completionExists = " exists (select 1 from task_completion tc"
                    + " join task_assignment ta on ta.id = tc.assignment_id"
                    + " where tc.problem_id = p.id and tc.counted = true and ta.assignee_id = ?)";
            where.append(completed ? " and" + completionExists : " and not" + completionExists);
            params.add(completionOf);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (lower(p.title) like ? or lower(coalesce(p.code, '')) like ?)");
            String like = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
            params.add(like);
            params.add(like);
        }
        Long total = jdbc.queryForObject("select count(*) from problem p" + where, Long.class, params.toArray());
        List<Object> paged = new ArrayList<>(params);
        paged.add(safeSize);
        paged.add((long) safePage * safeSize);
        List<UUID> ids = jdbc.queryForList("select p.id from problem p" + where
                + " order by p.created_at desc, p.id limit ? offset ?", UUID.class, paged.toArray());
        return new PageResponse<>(views(ids), safePage, safeSize, total == null ? 0 : total);
    }

    // ------------------------------------------------------------------ 个人检索视图（FR-44）

    @Transactional(readOnly = true)
    public List<SavedView> savedViews() {
        scopeGuard.requireAnyScope("problem:read");
        return jdbc.query("select id, name, filters_json, created_at from problem_view where person_id = ?"
                        + " order by created_at desc",
                (rs, rowNum) -> new SavedView(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("filters_json"), rs.getObject("created_at", OffsetDateTime.class)),
                currentUser.principal().personId());
    }

    @Transactional
    public SavedView saveView(SaveViewCommand command) {
        scopeGuard.requireAnyScope("problem:read");
        String name = command.name() == null ? "" : command.name().trim();
        if (name.isEmpty() || name.length() > 64) {
            throw ApiException.badRequest("PROBLEM_VIEW_INVALID", "视图名称必填且不超过 64 字");
        }
        String filters = command.filtersJson() == null ? "{}" : command.filtersJson().trim();
        try {
            if (!objectMapper.readTree(filters).isObject()) {
                throw ApiException.badRequest("PROBLEM_VIEW_INVALID", "筛选条件必须是 JSON 对象");
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw ApiException.badRequest("PROBLEM_VIEW_INVALID", "筛选条件必须是合法 JSON");
        }
        UUID personId = currentUser.principal().personId();
        Integer existing = jdbc.queryForObject("select count(*) from problem_view where person_id = ? and name = ?",
                Integer.class, personId, name);
        if (existing != null && existing > 0) {
            throw ApiException.conflict("PROBLEM_VIEW_EXISTS", "同名视图已存在：" + name);
        }
        UUID id = UUID.randomUUID();
        jdbc.update("insert into problem_view (id, person_id, name, filters_json) values (?, ?, ?, ?)",
                id, personId, name, filters);
        auditService.record("problem.view.save", "problem_view", id, null, Map.of("name", name), null);
        return new SavedView(id, name, filters, OffsetDateTime.now());
    }

    @Transactional
    public void deleteView(UUID id) {
        scopeGuard.requireAnyScope("problem:read");
        List<UUID> owners = jdbc.queryForList("select person_id from problem_view where id = ?", UUID.class, id);
        if (owners.isEmpty()) {
            throw ApiException.notFound("检索视图不存在");
        }
        if (!owners.get(0).equals(currentUser.principal().personId())) {
            throw ApiException.forbidden("FORBIDDEN", "只能删除本人的检索视图");
        }
        jdbc.update("delete from problem_view where id = ?", id);
        auditService.record("problem.view.delete", "problem_view", id, Map.of("name", id.toString()), null, null);
    }

    // ------------------------------------------------------------------ 统计与下钻（FR-43）

    /**
     * 算法统计（FR-43）：按主算法统计题量、难度分布、训练覆盖率与完成率、薄弱知识点。
     * 完成率分母为该分类下已审核题目数；个人无任何训练任务时返回 assessed=false 与 rate=null（未评估）。
     */
    @Transactional(readOnly = true)
    public StatsView stats(UUID termId, UUID categoryId, UUID personId) {
        scopeGuard.requireAnyScope("problem:read");
        UUID target = personId == null ? currentUser.principal().personId() : personId;
        if (!target.equals(currentUser.principal().personId())) {
            scopeGuard.requireAnyScope("report:read");
            scopeGuard.assertCanAccessPerson(target, "report:read");
        }
        Integer assignments = jdbc.queryForObject("select count(*) from task_assignment where assignee_id = ?",
                Integer.class, target);
        boolean assessed = assignments != null && assignments > 0;

        StringBuilder sql = new StringBuilder("select ac.id, ac.code, ac.name,"
                + " count(distinct p.id) as total,"
                + " count(distinct case when lower(coalesce(p.difficulty, '')) = 'easy' then p.id end) as easy,"
                + " count(distinct case when lower(coalesce(p.difficulty, '')) = 'medium' then p.id end) as medium,"
                + " count(distinct case when lower(coalesce(p.difficulty, '')) = 'hard' then p.id end) as hard,"
                + " count(distinct case when coalesce(trim(p.difficulty), '') = '' then p.id end) as unlabeled,"
                + " count(distinct case when exists (select 1 from task_completion tc"
                + "   join task_assignment ta on ta.id = tc.assignment_id"
                + "   where tc.problem_id = p.id and tc.counted = true and ta.assignee_id = ?) then p.id end)"
                + "   as completed"
                + " from algorithm_category ac"
                + " join problem_algorithm pa on pa.category_id = ac.id and pa.active = true and pa.is_primary = true"
                + " join problem p on p.id = pa.problem_id and p.active = true and p.review_status = 'APPROVED'"
                + " where ac.active = true");
        List<Object> params = new ArrayList<>();
        params.add(target);
        if (categoryId != null) {
            sql.append(" and ac.id = ?");
            params.add(categoryId);
        }
        if (termId != null) {
            sql.append(" and exists (select 1 from task_assignment ta join task t on t.id = ta.task_id"
                    + " join training_plan tp on tp.id = t.plan_id where t.problem_ids is not null"
                    + " and tp.term_id = ? and ta.assignee_id = ?)");
            params.add(termId);
            params.add(target);
        }
        sql.append(" group by ac.id, ac.code, ac.name order by ac.name");
        List<CategoryStat> categories = new ArrayList<>();
        int totalProblems = 0;
        List<String> weak = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(sql.toString(), params.toArray())) {
            int total = ((Number) row.get("total")).intValue();
            int completed = ((Number) row.get("completed")).intValue();
            totalProblems += total;
            Double rate = total == 0 ? null : (double) completed / total;
            if (assessed && rate != null && rate < 0.5) {
                weak.add(String.valueOf(row.get("name")));
            }
            categories.add(new CategoryStat((UUID) row.get("id"), String.valueOf(row.get("code")),
                    String.valueOf(row.get("name")), total, ((Number) row.get("easy")).intValue(),
                    ((Number) row.get("medium")).intValue(), ((Number) row.get("hard")).intValue(),
                    ((Number) row.get("unlabeled")).intValue(), completed, rate));
        }
        Integer activeCategories = jdbc.queryForObject(
                "select count(*) from algorithm_category where active = true and parent_id is not null",
                Integer.class);
        int covered = (int) categories.stream().filter(category -> category.total() > 0).count();
        Integer denominator = activeCategories == null ? null : activeCategories;
        Double coverage = denominator == null || denominator == 0 ? null : (double) covered / denominator;
        return new StatsView(termId, target, assessed, totalProblems, coverage, categories, List.copyOf(weak));
    }

    /** 统计下钻到人员（FR-43）：按分类统计每个人已计入的完成题数与完成率；无训练数据即「未评估」。 */
    @Transactional(readOnly = true)
    public List<PersonStat> personStats(UUID categoryId, UUID termId) {
        scopeGuard.requireAnyScope("problem:read");
        StringBuilder sql = new StringBuilder("select pe.id, pe.name,"
                + " (select count(*) from problem p join problem_algorithm pa on pa.problem_id = p.id"
                + "   and pa.active = true and pa.is_primary = true and pa.category_id = ac.id"
                + "   where p.active = true and p.review_status = 'APPROVED') as total,"
                + " (select count(distinct tc.problem_id) from task_completion tc"
                + "   join task_assignment ta on ta.id = tc.assignment_id"
                + "   join task t on t.id = ta.task_id"
                + "   join problem p on p.id = tc.problem_id"
                + "   join problem_algorithm pa on pa.problem_id = p.id and pa.active = true and pa.is_primary = true"
                + "   where tc.counted = true and ta.assignee_id = pe.id and pa.category_id = ac.id"
                + "   and p.active = true and p.review_status = 'APPROVED') as completed"
                + " from person pe"
                + " cross join algorithm_category ac"
                + " where ac.active = true and ac.id = ?"
                + " and exists (select 1 from task_assignment ta where ta.assignee_id = pe.id)");
        if (termId != null) {
            sql.append(" and exists (select 1 from task_assignment ta join task t on t.id = ta.task_id"
                    + " join training_plan tp on tp.id = t.plan_id where tp.term_id = ? and ta.assignee_id = pe.id)");
        }
        sql.append(" order by pe.name");
        List<Object> params = new ArrayList<>();
        params.add(categoryId);
        if (termId != null) {
            params.add(termId);
        }
        List<PersonStat> result = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(sql.toString(), params.toArray())) {
            int total = ((Number) row.get("total")).intValue();
            int completed = ((Number) row.get("completed")).intValue();
            result.add(new PersonStat((UUID) row.get("id"), String.valueOf(row.get("name")), total, completed,
                    total == 0 ? null : (double) completed / total));
        }
        return result;
    }

    // ------------------------------------------------------------------ 写入

    @Transactional
    public ProblemView create(SaveCommand command) {
        scopeGuard.requireGlobal("problem:write");
        String title = requireTitle(command.title());
        String source = normalizeSource(command.source());
        String sourceKey = source.toLowerCase(Locale.ROOT);
        String titleKey = normalizeKey(title);
        if (problems.existsBySourceKeyAndTitleKey(sourceKey, titleKey)) {
            throw ApiException.conflict("PROBLEM_DUPLICATE", "该来源下已存在同名题目，请先核对再提交（DOM-23）");
        }
        List<ValidatedAlgorithm> algorithms = validateAlgorithms(command.algorithms());
        Problem problem = new Problem();
        problem.setTitle(title);
        problem.setCode(trimToNull(command.code()));
        problem.setSource(source);
        problem.setSourceKey(sourceKey);
        problem.setTitleKey(titleKey);
        problem.setLink(trimToNull(command.link()));
        problem.setDifficulty(trimToNull(command.difficulty()));
        problem.setStatement(trimToNull(command.statement()));
        problem.setSolutionUrl(trimToNull(command.solutionUrl()));
        problem.setReviewStatus("DRAFT");
        problem.setVersionNo(1);
        problem.setCreatedBy(currentUser.principal().personId());
        problem.setUpdatedBy(problem.getCreatedBy());
        problems.saveAndFlush(problem);
        applyAlgorithms(problem.getId(), algorithms);
        applyTags(problem.getId(), command.tagIds());
        recordVersion(problem.getId(), 1, "创建题目");
        auditService.record("problem.create", "problem", problem.getId(), null, snapshot(problem), null);
        return views(List.of(problem.getId())).get(0);
    }

    @Transactional
    public ProblemView update(UUID id, SaveCommand command) {
        scopeGuard.requireGlobal("problem:write");
        Problem problem = require(id);
        Map<String, Object> before = snapshot(problem);
        if (command.title() != null) {
            String title = requireTitle(command.title());
            String sourceKey = command.source() == null ? problem.getSourceKey() : normalizeSource(command.source()).toLowerCase(Locale.ROOT);
            String titleKey = normalizeKey(title);
            problems.findBySourceKeyAndTitleKey(sourceKey, titleKey)
                    .filter(other -> !other.getId().equals(id))
                    .ifPresent(other -> {
                        throw ApiException.conflict("PROBLEM_DUPLICATE", "该来源下已存在同名题目，请先核对再提交（DOM-23）");
                    });
            problem.setTitle(title);
            problem.setTitleKey(titleKey);
        }
        if (command.source() != null) {
            String source = normalizeSource(command.source());
            problem.setSource(source);
            problem.setSourceKey(source.toLowerCase(Locale.ROOT));
        }
        if (command.code() != null) {
            problem.setCode(trimToNull(command.code()));
        }
        if (command.link() != null) {
            problem.setLink(trimToNull(command.link()));
        }
        if (command.difficulty() != null) {
            problem.setDifficulty(trimToNull(command.difficulty()));
        }
        if (command.statement() != null) {
            problem.setStatement(trimToNull(command.statement()));
        }
        if (command.solutionUrl() != null) {
            problem.setSolutionUrl(trimToNull(command.solutionUrl()));
        }
        if ("APPROVED".equals(problem.getReviewStatus())) {
            if (command.reason() == null || command.reason().isBlank()) {
                throw ApiException.badRequest("PROBLEM_REVISION_REASON_REQUIRED", "已审核题目修订必须填写原因（FR-42）");
            }
            problem.setReviewStatus("PENDING_REVIEW");
        }
        int nextVersion = problem.getVersionNo() + 1;
        problem.setVersionNo(nextVersion);
        problem.setUpdatedBy(currentUser.principal().personId());
        problems.save(problem);
        if (command.algorithms() != null) {
            applyAlgorithms(id, validateAlgorithms(command.algorithms()));
        }
        applyTags(id, command.tagIds());
        recordVersion(id, nextVersion, command.reason());
        auditService.record("problem.update", "problem", id, before, snapshot(problem), command.reason());
        return views(List.of(id)).get(0);
    }

    @Transactional
    public ProblemView deactivate(UUID id, String reason) {
        scopeGuard.requireGlobal("problem:write");
        Problem problem = require(id);
        if (!problem.isActive()) {
            return views(List.of(id)).get(0);
        }
        Map<String, Object> before = snapshot(problem);
        problem.setActive(false);
        problem.setUpdatedBy(currentUser.principal().personId());
        problems.save(problem);
        auditService.record("problem.deactivate", "problem", id, before, snapshot(problem), reason);
        return views(List.of(id)).get(0);
    }

    // ------------------------------------------------------------------ 审核与版本（FR-42）

    @Transactional
    public ProblemView submit(UUID id) {
        scopeGuard.requireGlobal("problem:write");
        Problem problem = require(id);
        String status = problem.getReviewStatus();
        if (!"DRAFT".equals(status) && !"RETURNED".equals(status)) {
            throw ApiException.conflict("PROBLEM_STATE_INVALID", "只有草稿或退回的题目可以提交审核");
        }
        Map<String, Object> before = snapshot(problem);
        problem.setReviewStatus("PENDING_REVIEW");
        problem.setUpdatedBy(currentUser.principal().personId());
        problems.saveAndFlush(problem);
        auditService.record("problem.submit", "problem", id, before, snapshot(problem), null);
        return views(List.of(id)).get(0);
    }

    @Transactional
    public ProblemView review(UUID id, ReviewCommand command) {
        scopeGuard.requireGlobal("problem:write");
        Problem problem = require(id);
        if (!"PENDING_REVIEW".equals(problem.getReviewStatus())) {
            throw ApiException.conflict("PROBLEM_STATE_INVALID", "只有待审核的题目可以审核");
        }
        if (currentUser.principal().personId().equals(problem.getCreatedBy())) {
            throw ApiException.forbidden("SELF_REVIEW_DENIED", "不得审核本人创建的题目（I-07）");
        }
        String decision = command.decision() == null ? "" : command.decision().trim().toUpperCase(Locale.ROOT);
        if (!"APPROVE".equals(decision) && !"RETURN".equals(decision)) {
            throw ApiException.badRequest("INVALID_DECISION", "审核决定只能是 APPROVE 或 RETURN");
        }
        if ("RETURN".equals(decision) && (command.comment() == null || command.comment().isBlank())) {
            throw ApiException.badRequest("PROBLEM_REVIEW_COMMENT_REQUIRED", "退回必须填写审核意见");
        }
        Map<String, Object> before = snapshot(problem);
        problem.setReviewStatus("APPROVE".equals(decision) ? "APPROVED" : "RETURNED");
        problem.setReviewedBy(currentUser.principal().personId());
        problem.setReviewedAt(OffsetDateTime.now());
        problem.setReviewComment(trimToNull(command.comment()));
        problem.setUpdatedBy(problem.getReviewedBy());
        problems.saveAndFlush(problem);
        auditService.record("problem.review", "problem", id, before, snapshot(problem), command.comment());
        return views(List.of(id)).get(0);
    }

    @Transactional(readOnly = true)
    public List<VersionView> versions(UUID id) {
        scopeGuard.requireAnyScope("problem:read");
        require(id);
        return jdbc.query("select version_no, reason, created_at from problem_version"
                        + " where problem_id = ? order by version_no desc",
                (rs, rowNum) -> new VersionView(rs.getInt("version_no"), rs.getString("reason"),
                        rs.getObject("created_at", OffsetDateTime.class)), id);
    }

    private void recordVersion(UUID problemId, int versionNo, String reason) {
        try {
            String json = objectMapper.writeValueAsString(views(List.of(problemId)).get(0));
            jdbc.update("insert into problem_version (id, problem_id, version_no, snapshot, reason, created_by)"
                            + " values (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), problemId, versionNo, json, reason, currentUser.principal().personId());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("序列化题目快照失败", e);
        }
    }
    private void applyAlgorithms(UUID problemId, List<ValidatedAlgorithm> algorithms) {
        jdbc.update("update problem_algorithm set is_primary = false, primary_key = null"
                + " where problem_id = ? and primary_key is not null", problemId);
        Map<UUID, UUID> existing = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "select id, category_id from problem_algorithm where problem_id = ?", problemId)) {
            existing.put((UUID) row.get("category_id"), (UUID) row.get("id"));
        }
        Set<UUID> desired = new HashSet<>();
        for (ValidatedAlgorithm algorithm : algorithms) {
            desired.add(algorithm.categoryId());
            UUID rowId = existing.get(algorithm.categoryId());
            if (rowId == null) {
                jdbc.update("insert into problem_algorithm (id, problem_id, category_id, is_primary, primary_key, active)"
                                + " values (?, ?, ?, ?, ?, true)",
                        UUID.randomUUID(), problemId, algorithm.categoryId(), algorithm.primary(),
                        algorithm.primary() ? problemId : null);
            } else {
                jdbc.update("update problem_algorithm set active = true, is_primary = ?, primary_key = ? where id = ?",
                        algorithm.primary(), algorithm.primary() ? problemId : null, rowId);
            }
        }
        for (Map.Entry<UUID, UUID> row : existing.entrySet()) {
            if (!desired.contains(row.getKey())) {
                jdbc.update("update problem_algorithm set active = false, is_primary = false, primary_key = null"
                        + " where id = ?", row.getValue());
            }
        }
    }

    private void applyTags(UUID problemId, List<UUID> tagIds) {
        if (tagIds == null) {
            return;
        }
        Set<UUID> unique = new HashSet<>();
        for (UUID tagId : tagIds) {
            if (tagId == null) {
                throw ApiException.badRequest("VALIDATION_ERROR", "标签 id 不能为空");
            }
            if (!unique.add(tagId)) {
                continue;
            }
            Tag tag = tags.findById(tagId).orElseThrow(() -> ApiException.badRequest("TAG_NOT_FOUND", "标签不存在：" + tagId));
            if (!tag.isActive()) {
                throw ApiException.badRequest("TAG_INACTIVE", "标签已停用：" + tag.getName());
            }
        }
        jdbc.update("delete from problem_tag where problem_id = ?", problemId);
        for (UUID tagId : unique) {
            jdbc.update("insert into problem_tag (problem_id, tag_id) values (?, ?)", problemId, tagId);
        }
    }

    private List<ValidatedAlgorithm> validateAlgorithms(List<AlgorithmInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            throw ApiException.badRequest("PRIMARY_ALGORITHM_REQUIRED", "每题必须指定恰好一个主算法（DOM-19）");
        }
        Set<UUID> seen = new HashSet<>();
        List<ValidatedAlgorithm> result = new ArrayList<>();
        int primaries = 0;
        for (AlgorithmInput input : inputs) {
            if (input == null || input.categoryId() == null) {
                throw ApiException.badRequest("VALIDATION_ERROR", "算法分类不能为空");
            }
            if (!seen.add(input.categoryId())) {
                throw ApiException.badRequest("VALIDATION_ERROR", "同一算法分类重复出现");
            }
            AlgorithmCategory category = categories.findById(input.categoryId())
                    .orElseThrow(() -> ApiException.badRequest("CATEGORY_NOT_FOUND", "算法分类不存在"));
            if (!category.isActive()) {
                throw ApiException.badRequest("CATEGORY_INACTIVE", "算法分类已停用：" + category.getName());
            }
            boolean primary = Boolean.TRUE.equals(input.primary());
            if (primary) {
                primaries++;
            }
            result.add(new ValidatedAlgorithm(input.categoryId(), primary));
        }
        if (primaries == 0) {
            throw ApiException.badRequest("PRIMARY_ALGORITHM_REQUIRED", "每题必须指定恰好一个主算法（DOM-19）");
        }
        if (primaries > 1) {
            throw ApiException.badRequest("MULTIPLE_PRIMARY_ALGORITHMS", "每题只能有一个主算法（DOM-19）");
        }
        return result;
    }

    // ------------------------------------------------------------------ 标签

    @Transactional(readOnly = true)
    public List<TagView> listTags(String type) {
        scopeGuard.requireAnyScope("problem:read");
        List<Tag> result = type == null || type.isBlank()
                ? tags.findAllByOrderByNameAsc()
                : tags.findAllByTypeOrderByNameAsc(type.trim().toUpperCase(Locale.ROOT));
        return result.stream().map(this::toTagView).toList();
    }

    @Transactional
    public TagView createTag(TagCommand command) {
        scopeGuard.requireGlobal("category:write");
        String name = command.name() == null ? "" : command.name().trim();
        if (name.isEmpty() || name.length() > 64) {
            throw ApiException.badRequest("VALIDATION_ERROR", "标签名称必填且不超过 64 字");
        }
        String type = command.type() == null ? "TYPE" : command.type().trim().toUpperCase(Locale.ROOT);
        if (!TAG_TYPES.contains(type)) {
            throw ApiException.badRequest("TAG_TYPE_INVALID", "标签类型只能是 TYPE/SKILL/YEAR/LEVEL");
        }
        if (tags.existsByNameAndType(name, type)) {
            throw ApiException.conflict("TAG_EXISTS", "标签已存在：" + name);
        }
        Tag tag = new Tag();
        tag.setName(name);
        tag.setType(type);
        tags.save(tag);
        auditService.record("tag.create", "tag", tag.getId(), null, toTagSnapshot(tag), null);
        return toTagView(tag);
    }

    @Transactional
    public TagView deactivateTag(UUID id) {
        scopeGuard.requireGlobal("category:write");
        Tag tag = tags.findById(id).orElseThrow(() -> ApiException.notFound("标签不存在"));
        if (tag.isActive()) {
            Map<String, Object> before = toTagSnapshot(tag);
            tag.setActive(false);
            tags.save(tag);
            auditService.record("tag.deactivate", "tag", id, before, toTagSnapshot(tag), null);
        }
        return toTagView(tag);
    }

    // ------------------------------------------------------------------ 视图

    private List<ProblemView> views(List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<AlgorithmRow>> algorithmsByProblem = new LinkedHashMap<>();
        Map<UUID, List<TagView>> tagsByProblem = new LinkedHashMap<>();
        String in = String.join(",", ids.stream().map(id -> "?").toList());
        for (Map<String, Object> row : jdbc.queryForList(
                "select pa.problem_id, pa.category_id, pa.is_primary, ac.name as category_name,"
                        + " ac.code as category_code from problem_algorithm pa"
                        + " join algorithm_category ac on ac.id = pa.category_id"
                        + " where pa.problem_id in (" + in + ") and pa.active = true"
                        + " order by pa.is_primary desc, ac.name", ids.toArray())) {
            UUID problemId = (UUID) row.get("problem_id");
            algorithmsByProblem.computeIfAbsent(problemId, key -> new ArrayList<>()).add(new AlgorithmRow(
                    (UUID) row.get("category_id"), (String) row.get("category_code"),
                    (String) row.get("category_name"), Boolean.TRUE.equals(row.get("is_primary"))));
        }
        for (Map<String, Object> row : jdbc.queryForList(
                "select pt.problem_id, t.id, t.name, t.type, t.active from problem_tag pt"
                        + " join tag t on t.id = pt.tag_id where pt.problem_id in (" + in + ") order by t.name",
                ids.toArray())) {
            UUID problemId = (UUID) row.get("problem_id");
            tagsByProblem.computeIfAbsent(problemId, key -> new ArrayList<>()).add(new TagView(
                    (UUID) row.get("id"), (String) row.get("name"), (String) row.get("type"),
                    Boolean.TRUE.equals(row.get("active"))));
        }
        List<ProblemView> views = new ArrayList<>();
        for (UUID id : ids) {
            Problem problem = require(id);
            views.add(new ProblemView(problem.getId(), problem.getCode(), problem.getTitle(), problem.getSource(),
                    problem.getLink(), problem.getDifficulty(), problem.getStatement(), problem.getSolutionUrl(),
                    problem.isActive(),
                    problem.getCreatedBy(), problem.getUpdatedBy(), problem.getReviewStatus(), problem.getVersionNo(),
                    algorithmsByProblem.getOrDefault(id, List.of()), tagsByProblem.getOrDefault(id, List.of())));
        }
        return views;
    }

    private Problem require(UUID id) {
        return problems.findById(id).orElseThrow(() -> ApiException.notFound("题目不存在"));
    }

    private String requireTitle(String title) {
        String value = title == null ? "" : title.trim();
        if (value.isEmpty() || value.length() > 300) {
            throw ApiException.badRequest("VALIDATION_ERROR", "题目标题必填且不超过 300 字");
        }
        return value;
    }

    private String normalizeSource(String source) {
        String value = source == null || source.isBlank() ? "OTHER" : source.trim();
        if (value.length() > 64) {
            throw ApiException.badRequest("VALIDATION_ERROR", "题目来源不超过 64 字");
        }
        return value;
    }

    private String normalizeKey(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Map<String, Object> snapshot(Problem problem) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", problem.getTitle());
        map.put("code", problem.getCode());
        map.put("source", problem.getSource());
        map.put("difficulty", problem.getDifficulty());
        map.put("solutionUrl", problem.getSolutionUrl());
        map.put("active", problem.isActive());
        map.put("reviewStatus", problem.getReviewStatus());
        map.put("versionNo", problem.getVersionNo());
        return map;
    }

    private Map<String, Object> toTagSnapshot(Tag tag) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", tag.getName());
        map.put("type", tag.getType());
        map.put("active", tag.isActive());
        return map;
    }

    private TagView toTagView(Tag tag) {
        return new TagView(tag.getId(), tag.getName(), tag.getType(), tag.isActive());
    }

    // ------------------------------------------------------------------ 命令与视图

    public record AlgorithmInput(UUID categoryId, Boolean primary) {
    }

    public record SaveCommand(String code, String title, String source, String link, String difficulty,
                              String statement, String solutionUrl, List<AlgorithmInput> algorithms,
                              List<UUID> tagIds, String reason) {
    }

    public record ReviewCommand(String decision, String comment) {
    }

    public record SaveViewCommand(String name, String filtersJson) {
    }

    public record SavedView(UUID id, String name, String filtersJson, OffsetDateTime createdAt) {
    }

    public record CategoryStat(UUID id, String code, String name, int total, int easy, int medium, int hard,
                               int unknown, int completed, Double rate) {
    }

    public record StatsView(UUID termId, UUID personId, boolean assessed, int totalProblems, Double coverage,
                            java.util.List<CategoryStat> categories, java.util.List<String> weak) {
    }

    public record PersonStat(UUID id, String name, int total, int completed, Double rate) {
    }
    public record VersionView(int versionNo, String reason, OffsetDateTime createdAt) {
    }

    public record TagCommand(String name, String type) {
    }

    public record AlgorithmRow(UUID categoryId, String categoryCode, String categoryName, boolean primary) {
    }

    public record TagView(UUID id, String name, String type, boolean active) {
    }

    public record ProblemView(UUID id, String code, String title, String source, String link, String difficulty,
                              String statement, String solutionUrl, boolean active, UUID createdBy, UUID updatedBy,
                              String reviewStatus, int versionNo,
                              List<AlgorithmRow> algorithms, List<TagView> tags) {
    }

    private record ValidatedAlgorithm(UUID categoryId, boolean primary) {
    }
}