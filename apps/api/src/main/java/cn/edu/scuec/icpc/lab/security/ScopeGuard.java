package cn.edu.scuec.icpc.lab.security;

import cn.edu.scuec.icpc.lab.common.ApiException;
import cn.edu.scuec.icpc.lab.identity.Person;
import cn.edu.scuec.icpc.lab.identity.PersonRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 数据范围守卫（TECH-11 / 权限矩阵 §2、§5）。
 * 越权统一 403，不泄露对象是否存在；SELF 只允许本人，DEPARTMENT 允许本人部门，TEAM 允许本人所在队伍，GLOBAL 放行。
 */
@Component
public class ScopeGuard {

    private final CurrentUser currentUser;
    private final PersonRepository personRepository;
    private final JdbcTemplate jdbcTemplate;

    public ScopeGuard(CurrentUser currentUser, PersonRepository personRepository, JdbcTemplate jdbcTemplate) {
        this.currentUser = currentUser;
        this.personRepository = personRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean has(String permission) {
        return currentUser.principal().hasPermission(permission);
    }

    /** 管理员类操作只接受 GLOBAL 范围的授予（如 account/role/rule）。 */
    public void requireGlobal(String permission) {
        AccountPrincipal principal = currentUser.principal();
        boolean allowed = principal.grants().stream()
                .anyMatch(grant -> grant.permission().equals(permission) && grant.scopeType() == ScopeType.GLOBAL);
        if (!allowed) {
            throw ApiException.forbidden("FORBIDDEN", "无该操作的全局权限");
        }
    }

    /** 至少有一个范围内的授予（SELF/TEAM/DEPARTMENT/GLOBAL）。 */
    public void requireAnyScope(String permission) {
        if (!has(permission)) {
            throw ApiException.forbidden("FORBIDDEN", "缺少权限：" + permission);
        }
    }

    public boolean canAccessPerson(UUID targetPersonId, String permission) {
        AccountPrincipal principal = currentUser.principal();
        List<ScopeGrant> grants = principal.grants().stream()
                .filter(grant -> grant.permission().equals(permission))
                .toList();
        if (grants.isEmpty()) {
            return false;
        }
        if (grants.stream().anyMatch(grant -> grant.scopeType() == ScopeType.GLOBAL)) {
            return true;
        }
        if (!Objects.equals(principal.personId(), targetPersonId)
                && grants.stream().noneMatch(grant -> grant.scopeType() == ScopeType.DEPARTMENT)) {
            return false;
        }
        Person target = personRepository.findById(targetPersonId).orElse(null);
        if (target == null) {
            return false;
        }
        if (Objects.equals(principal.personId(), targetPersonId)) {
            return true;
        }
        return grants.stream()
                .filter(grant -> grant.scopeType() == ScopeType.DEPARTMENT)
                .anyMatch(grant -> grant.scopeId() != null
                        && grant.scopeId().equals(target.getDepartmentId()));
    }

    public void assertCanAccessPerson(UUID targetPersonId, String permission) {
        if (!canAccessPerson(targetPersonId, permission)) {
            throw ApiException.forbidden("FORBIDDEN", "超出数据范围");
        }
    }

    /** 禁止自批：审批人不得等于申请人/发起人（I-07）。 */
    public void assertNotSelf(UUID subjectPersonId) {
        if (Objects.equals(currentUser.principal().personId(), subjectPersonId)) {
            throw ApiException.forbidden("SELF_APPROVAL_DENIED", "不得审批本人提交的事项");
        }
    }

    // ------------------------------------------------------------------ TEAM 数据范围（WP-P0-19 / DOM-04 / TECH-11）

    /** 是否持有某权限的 GLOBAL 授予（列表接口据此决定是否注入 SQL 范围条件）。 */
    public boolean hasGlobal(String permission) {
        return currentUser.principal().grants().stream()
                .anyMatch(grant -> grant.permission().equals(permission) && grant.scopeType() == ScopeType.GLOBAL);
    }

    /** 本人在队（left_at 为空）的队伍 id 集合；SQL 层查询，供列表过滤注入。 */
    public List<UUID> teamIdsOf(UUID personId) {
        return jdbcTemplate.queryForList(
                "select team_id from team_member where person_id = ? and left_at is null",
                UUID.class, personId);
    }

    /**
     * 队伍访问判定：GLOBAL 放行；TEAM 授予且 scope_id 命中放行；
     * 其余持有该权限者仅当本人是该队在队成员时放行（成员看本队）。
     */
    public boolean canAccessTeam(UUID teamId, String permission) {
        AccountPrincipal principal = currentUser.principal();
        List<ScopeGrant> grants = principal.grants().stream()
                .filter(grant -> grant.permission().equals(permission))
                .toList();
        if (grants.isEmpty()) {
            return false;
        }
        if (grants.stream().anyMatch(grant -> grant.scopeType() == ScopeType.GLOBAL)) {
            return true;
        }
        if (grants.stream().anyMatch(grant -> grant.scopeType() == ScopeType.TEAM
                && teamId.equals(grant.scopeId()))) {
            return true;
        }
        return teamIdsOf(principal.personId()).contains(teamId);
    }

    public void assertCanAccessTeam(UUID teamId, String permission) {
        if (!canAccessTeam(teamId, permission)) {
            throw ApiException.forbidden("FORBIDDEN", "超出数据范围");
        }
    }
}