package com.example.shop.security;

import com.gallop.fastddd.security.spi.SecurityIdentityService;
import com.gallop.fastddd.security.spi.SecurityPermissionService;
import com.gallop.fastddd.security.spi.SecurityUserDetails;
import com.gallop.fastddd.security.spi.SecurityUserInfo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class AppIdentityService implements SecurityIdentityService, SecurityPermissionService {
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

    public AppIdentityService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public SecurityUserDetails loadUserByUsername(String username) {
        return jdbc.query("""
                SELECT id, username, password
                FROM sys_user
                WHERE username = ? AND status = 1 AND deleted = 0
                """, (row, index) -> SecurityUserDetails.builder()
                .userId(Long.toString(row.getLong("id")))
                .username(row.getString("username"))
                .password(row.getString("password"))
                .enabled(true)
                .build(), username).stream().findFirst().map(user -> {
            List<GrantedAuthority> authorities = new ArrayList<>();
            getRolesByUserId(user.getUserId()).forEach(role ->
                    authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
            getPermissionsByUserId(user.getUserId()).forEach(code ->
                    authorities.add(new SimpleGrantedAuthority(code)));
            user.setAuthorities(authorities);
            return user;
        }).orElse(null);
    }

    @Override
    public SecurityUserInfo getUserInfo(String userId) {
        Long id = databaseId(userId);
        if (id == null) {
            return null;
        }
        return jdbc.query("""
                SELECT id, username, real_name, email, phone, avatar, user_type, status
                FROM sys_user
                WHERE id = ? AND status = 1 AND deleted = 0
                """, (row, index) -> SecurityUserInfo.builder()
                .id(Long.toString(row.getLong("id")))
                .username(row.getString("username"))
                .realName(row.getString("real_name"))
                .email(row.getString("email"))
                .phone(row.getString("phone"))
                .avatar(row.getString("avatar"))
                .userType(row.getObject("user_type", Integer.class))
                .status(row.getInt("status"))
                .enabled(true)
                .build(), id).stream().findFirst().orElse(null);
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
