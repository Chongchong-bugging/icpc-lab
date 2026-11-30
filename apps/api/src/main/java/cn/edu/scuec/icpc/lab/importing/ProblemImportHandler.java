package cn.edu.scuec.icpc.lab.importing;

import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.security.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 题目批量导入（WP-P1-02 / FR-41 / DATA-11 / DOM-23）。
 * 两阶段（预检 → 确认）由 {@link ImportService} 统一实现；本处理器只负责字段校验、去重与落库。
 * 去重口径：同来源 + 同标题（忽略大小写与连续空白）视为重复，文件内重复与库内重复都逐行报错。
 * 导入题目一律进入 DRAFT，须经审核（FR-42）后才能进入正式题单。
 */
@Component
public class ProblemImportHandler implements ImportHandler {

    static final List<String> COLUMNS = List.of("标题", "来源", "主算法编码", "链接", "难度", "题面");
    private static final int MAX_ERROR_HINT = 300;

    private final JdbcTemplate jdbc;
    private final CurrentUser currentUser;

    public ProblemImportHandler(JdbcTemplate jdbc, CurrentUser currentUser) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
    }

    @Override
    public String kind() {
        return "PROBLEM";
    }

    @Override
    public List<String> requiredColumns() {
        return COLUMNS;
    }

    @Override
    public List<RowIssue> validate(List<Map<String, String>> rows) {
        List<RowIssue> issues = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < rows.size(); index++) {
            Map<String, String> row = rows.get(index);
            String title = value(row, "标题");
            String source = value(row, "来源");
            String categoryCode = value(row, "主算法编码");
            String link = value(row, "链接");
            String difficulty = value(row, "难度");
            String statement = value(row, "题面");

            if (title == null) {
                issues.add(new RowIssue(index, "REQUIRED_FIELD", "标题", "标题不能为空", null));
            } else if (title.length() > 300) {
                issues.add(new RowIssue(index, "FIELD_TOO_LONG", "标题", "标题不能超过 300 字", title));
            }
            if (source == null) {
                issues.add(new RowIssue(index, "REQUIRED_FIELD", "来源", "来源不能为空（如 CODEFORCES / LUOGU）", null));
            } else if (source.length() > 64) {
                issues.add(new RowIssue(index, "FIELD_TOO_LONG", "来源", "来源不能超过 64 字", source));
            }
            if (title != null && source != null) {
                String key = source.trim().toLowerCase(Locale.ROOT) + "\u0000" + titleKey(title);
                if (!seen.add(key)) {
                    issues.add(new RowIssue(index, "DUPLICATE_PROBLEM_IN_FILE", "标题", "文件内同一来源下标题重复", title));
                } else if (jdbc.queryForObject("select count(*) from problem where source_key = ? and title_key = ?",
                        Integer.class, source.trim().toLowerCase(Locale.ROOT), titleKey(title)) > 0) {
                    issues.add(new RowIssue(index, "PROBLEM_EXISTS", "标题", "题库中已存在该来源下的同名题目", title));
                }
            }
            if (categoryCode == null) {
                issues.add(new RowIssue(index, "REQUIRED_FIELD", "主算法编码", "每题必须指定一个主算法编码（DOM-19）", null));
            } else if (activeCategoryId(categoryCode) == null) {
                issues.add(new RowIssue(index, "CATEGORY_NOT_FOUND", "主算法编码",
                        "算法分类不存在或已停用：" + categoryCode, categoryCode));
            }
            if (link != null && (link.length() > 500 || !link.matches("^https?://\\S+$"))) {
                issues.add(new RowIssue(index, "INVALID_LINK", "链接", "链接需为 http(s) 地址且不超过 500 字", link));
            }
            if (difficulty != null && !difficulty.matches("[0-9]{1,2}")) {
                issues.add(new RowIssue(index, "INVALID_DIFFICULTY", "难度", "难度需为 0-99 的整数", difficulty));
            } else if (difficulty != null && Integer.parseInt(difficulty) > 10) {
                issues.add(new RowIssue(index, "INVALID_DIFFICULTY", "难度", "难度建议 0-10，超出请改用标签记录", difficulty));
            }
            if (statement != null && statement.length() > 4000) {
                issues.add(new RowIssue(index, "FIELD_TOO_LONG", "题面", "题面不能超过 4000 字", truncate(statement)));
            }
        }
        return issues;
    }

    @Override
    public void apply(List<Map<String, String>> rows) {
        UUID actor = currentUser.principal().personId();
        for (Map<String, String> row : rows) {
            String title = value(row, "标题");
            String source = value(row, "来源");
            String categoryCode = value(row, "主算法编码");
            UUID categoryId = activeCategoryId(categoryCode);
            if (categoryId == null) {
                throw ApiException.badRequest("CATEGORY_NOT_FOUND", "算法分类不存在或已停用：" + categoryCode);
            }
            UUID problemId = UUID.randomUUID();
            jdbc.update("insert into problem (id, title, source, source_key, title_key, link, difficulty, statement,"
                            + " active, review_status, version_no, created_by, updated_by)"
                            + " values (?, ?, ?, ?, ?, ?, ?, ?, true, 'DRAFT', 1, ?, ?)",
                    problemId, title, source, source.trim().toLowerCase(Locale.ROOT), titleKey(title),
                    value(row, "链接"), value(row, "难度"), value(row, "题面"), actor, actor);
            jdbc.update("insert into problem_algorithm (id, problem_id, category_id, is_primary, primary_key, active)"
                            + " values (?, ?, ?, true, ?, true)",
                    UUID.randomUUID(), problemId, categoryId, problemId);
        }
    }

    private UUID activeCategoryId(String code) {
        if (code == null) {
            return null;
        }
        List<UUID> ids = jdbc.queryForList("select id from algorithm_category where code = ? and active = true",
                UUID.class, code.trim());
        return ids.isEmpty() ? null : ids.get(0);
    }

    private String titleKey(String title) {
        return title.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String value(Map<String, String> row, String column) {
        String value = row.get(column);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String truncate(String value) {
        return value.length() <= MAX_ERROR_HINT ? value : value.substring(0, MAX_ERROR_HINT) + "…";
    }
}