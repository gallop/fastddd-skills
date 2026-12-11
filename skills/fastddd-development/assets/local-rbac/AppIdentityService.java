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

@Component
public class AppIdentityService implements SecurityIdentityService {
    private final JdbcTemplate jdbc;
    private final SecurityPermissionService permissionService;

    public AppIdentityService(JdbcTemplate jdbc, SecurityPermissionService permissionService) {
        this.jdbc = jdbc;
        this.permissionService = permissionService;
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
            // The grants come from the permission SPI, so both classes read the same rows.
            permissionService.getRolesByUserId(user.getUserId()).forEach(role ->
                    authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
            permissionService.getPermissionsByUserId(user.getUserId()).forEach(code ->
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

    private static Long databaseId(String userId) {
        try {
            return Long.valueOf(userId);
        } catch (NumberFormatException invalidId) {
            return null;
        }
    }
}
