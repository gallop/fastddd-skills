package com.example.shop.security;

import com.gallop.fastddd.security.spi.SecurityPermissionService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Component
public class AppPermissionService implements SecurityPermissionService {
    private static final Pattern PERMISSION_CODE =
            Pattern.compile("[a-z][a-z0-9_]*(?::[a-z][a-z0-9_]*){2}");

    private static final String ACTIVE_MEMBERSHIP = """
            FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id AND ur.deleted = 0
            JOIN sys_role r ON r.id = ur.role_id AND r.status = 1 AND r.deleted = 0
            """;
    private static final String ACTIVE_USER_BY_ID = " WHERE u.id = ? AND u.status = 1 AND u.deleted = 0";
    private static final String ROLES_SQL =
            "SELECT DISTINCT r.role_code " + ACTIVE_MEMBERSHIP + ACTIVE_USER_BY_ID + " ORDER BY r.role_code";
    private static final String PERMISSIONS_SQL = "SELECT DISTINCT p.permission_code " + ACTIVE_MEMBERSHIP + """
            JOIN sys_role_permission rp ON rp.role_id = r.id AND rp.deleted = 0
            JOIN sys_permission p ON p.id = rp.permission_id AND p.status = 1 AND p.deleted = 0
            """ + ACTIVE_USER_BY_ID + " ORDER BY p.permission_code";

    private final JdbcTemplate jdbc;

    public AppPermissionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> getRolesByUserId(String userId) {
        Long id = databaseId(userId);
        return id == null ? List.of() : jdbc.queryForList(ROLES_SQL, String.class, id);
    }

    @Override
    public List<String> getPermissionsByUserId(String userId) {
        Long id = databaseId(userId);
        if (id == null) {
            return List.of();
        }
        // Keep application permission codes out of the ROLE_ authority namespace.
        return jdbc.queryForList(PERMISSIONS_SQL, String.class, id).stream()
                .filter(code -> PERMISSION_CODE.matcher(code).matches())
                .toList();
    }

    private static Long databaseId(String userId) {
        try {
            return Long.valueOf(userId);
        } catch (NumberFormatException invalidId) {
            return null;
        }
    }
}
