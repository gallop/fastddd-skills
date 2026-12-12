package com.example.shop.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false",
        "spring.liquibase.enabled=false"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import(LocalRbacSmokeTest.FixtureDatabase.class)
class OrderItemCancellationTest {
    private static final String ITEMS = "/api/orderItems";
    private static final String CANCEL_PATH = ITEMS + "/{id}/cancel";
    private static final String CANCEL_PERMISSION = "order:item:cancel";
    private static final String NOT_CANCELLABLE = "ORDER_ITEM_NOT_CANCELLABLE";
    private static final AtomicLong IDS = new AtomicLong(9201);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;

    @DynamicPropertySource
    static void signingSecret(DynamicPropertyRegistry registry) {
        LocalRbacSmokeTest.signingSecret(registry);
    }

    @Test
    void userWithCancelPermissionCanCancelCreatedItemAndTheDetailEndpointReadsItBack() throws Exception {
        long id = insertItem("created");
        assertCancelled(cancel(id, loginWithPermission(CANCEL_PERMISSION)));
        assertEquals("cancelled", persistedStatus(id));
        mvc.perform(get(ITEMS + "/{id}", id).header(HttpHeaders.AUTHORIZATION, loginWithEveryPermission()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("cancelled"))
                .andExpect(jsonPath("$.data.name").value("cancel-check-" + id));
    }

    @Test
    void aSecondCancelSucceedsWithTheSameItem() throws Exception {
        long id = insertItem("created");
        String bearer = loginWithPermission(CANCEL_PERMISSION);
        String firstId = responseId(assertCancelled(cancel(id, bearer)));
        String secondId = responseId(assertCancelled(cancel(id, bearer)));
        assertEquals(Long.toString(id), firstId);
        assertEquals(firstId, secondId);
        assertEquals("cancelled", persistedStatus(id));
    }

    @Test
    void closedItemIsRejectedAndUnchanged() throws Exception {
        assertRejectedState("closed");
    }

    @Test
    void activeItemIsRejectedAndUnchanged() throws Exception {
        assertRejectedState("active");
    }

    @Test
    void userWithUnrelatedPermissionIsForbiddenAndItemIsUnchanged() throws Exception {
        long id = insertItem("created");
        String bearer = loginWithPermission("system:user:view");
        cancel(id, bearer).andExpect(status().isForbidden());
        assertEquals("created", persistedStatus(id));
    }

    @Test
    void anonymousUserIsRejectedAndItemIsUnchanged() throws Exception {
        long id = insertItem("created");
        mvc.perform(post(CANCEL_PATH, id)).andExpect(status().isUnauthorized());
        assertEquals("created", persistedStatus(id));
    }

    @Test
    void seedGrantsTheCancelPermissionToTheAdminRole() {
        Integer grants = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM sys_role_permission rp
                JOIN sys_role r ON r.id = rp.role_id
                JOIN sys_permission p ON p.id = rp.permission_id
                WHERE r.role_code = 'ADMIN' AND p.permission_code = ?
                  AND r.status = 1 AND r.deleted = 0
                  AND p.status = 1 AND p.deleted = 0 AND rp.deleted = 0
                """, Integer.class, CANCEL_PERMISSION);
        assertEquals(1, grants);
    }

    private void assertRejectedState(String state) throws Exception {
        long id = insertItem(state);
        cancel(id, loginWithPermission(CANCEL_PERMISSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errCode").value(NOT_CANCELLABLE));
        assertEquals(state, persistedStatus(id));
    }

    private static ResultActions assertCancelled(ResultActions actions) throws Exception {
        return actions.andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("cancelled"));
    }

    private String responseId(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsByteArray())
                .path("data").path("id").asText();
    }

    private ResultActions cancel(long id, String bearer) throws Exception {
        return mvc.perform(post(CANCEL_PATH, id).header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private long insertItem(String state) {
        long id = IDS.getAndIncrement();
        jdbc.update("""
                INSERT INTO t_order_item (id, name, status, deleted, create_time, update_time)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, id, "cancel-check-" + id, state);
        return id;
    }

    private String persistedStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM t_order_item WHERE id = ?", String.class, id);
    }

    private String loginWithPermission(String permission) throws Exception {
        String suffix = UUID.randomUUID().toString();
        String user = "cancel-" + suffix;
        String role = "cancel-probe-" + suffix;
        String password = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO sys_user (username, password) VALUES (?, ?)", user, passwords.encode(password));
        jdbc.update("INSERT INTO sys_role (role_code, role_name) VALUES (?, ?)", role, role);
        int granted = jdbc.update("""
                INSERT INTO sys_role_permission (role_id, permission_id)
                SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
                WHERE r.role_code = ? AND p.permission_code = ?
                """, role, permission);
        assertEquals(1, granted, "Expected permission to exist in the application seed");
        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT u.id, r.id FROM sys_user u CROSS JOIN sys_role r
                WHERE u.username = ? AND r.role_code = ?
                """, user, role);
        byte[] reply = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("username", user, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.permissions", hasItem(permission)))
                .andReturn().getResponse().getContentAsByteArray();
        String bearer = "Bearer " + json.readTree(reply).path("data").path("accessToken").asText();
        mvc.perform(get("/api/auth/userinfo").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles", hasItem(role)))
                .andExpect(jsonPath("$.data.roles", not(hasItem("ADMIN"))));
        return bearer;
    }

    /**
     * Logs in a user whose role holds every permission of the application seed, so that the readback does not
     * depend on which code the project put on the detail endpoint.
     */
    private String loginWithEveryPermission() throws Exception {
        List<String> seeded = jdbc.queryForList("""
                SELECT permission_code FROM sys_permission
                WHERE permission_code IS NOT NULL AND status = 1 AND deleted = 0
                """, String.class);
        assertFalse(seeded.isEmpty(), "Expected the application seed to define permissions");
        String suffix = UUID.randomUUID().toString();
        String user = "reader-" + suffix;
        String role = "reader-probe-" + suffix;
        String password = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO sys_user (username, password) VALUES (?, ?)", user, passwords.encode(password));
        jdbc.update("INSERT INTO sys_role (role_code, role_name) VALUES (?, ?)", role, role);
        int granted = jdbc.update("""
                INSERT INTO sys_role_permission (role_id, permission_id)
                SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
                WHERE r.role_code = ? AND p.permission_code IS NOT NULL AND p.status = 1 AND p.deleted = 0
                """, role);
        assertEquals(seeded.size(), granted, "Expected the role to receive every seeded permission");
        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT u.id, r.id FROM sys_user u CROSS JOIN sys_role r
                WHERE u.username = ? AND r.role_code = ?
                """, user, role);
        // Two codes the other checks rely on: their presence shows that the grants reached the token.
        byte[] reply = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("username", user, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.permissions", hasItems("system:user:view", CANCEL_PERMISSION)))
                .andReturn().getResponse().getContentAsByteArray();
        String bearer = "Bearer " + json.readTree(reply).path("data").path("accessToken").asText();
        mvc.perform(get("/api/auth/userinfo").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles", hasItem(role)))
                .andExpect(jsonPath("$.data.roles", not(hasItem("ADMIN"))));
        return bearer;
    }
}
