package com.example.shop.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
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
@Import({LocalRbacSmokeTest.ProbeController.class, LocalRbacSmokeTest.FixtureDatabase.class})
@TestExecutionListeners(DependencyInjectionTestExecutionListener.class)
class LocalRbacSmokeTest {
    private static final String PERMISSION_PATH = "/api/local-rbac-probe/permission";
    private static final String ROLE_PATH = "/api/local-rbac-probe/role";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;

    @DynamicPropertySource
    static void signingSecret(DynamicPropertyRegistry registry) {
        byte[] random = new byte[48];
        new SecureRandom().nextBytes(random);
        String secret = HexFormat.of().formatHex(random);
        registry.add("fastddd.security.jwt.secret", () -> secret);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureDatabase {
        @Bean
        HikariDataSource dataSource() {
            String engineUrl = System.getenv("RBAC_JDBC_URL");
            if (engineUrl != null && engineUrl.isBlank()) {
                throw new IllegalStateException(
                        "RBAC_JDBC_URL is set but empty: unset it to run on the in-memory H2 database");
            }
            boolean engineDatabase = engineUrl != null;
            String url = engineDatabase ? engineUrl : "jdbc:h2:mem:local_rbac_" + UUID.randomUUID() + ";MODE=MySQL";
            String engine = engineOf(url);
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(url);
            config.setDriverClassName(engineDatabase ? engineVariable("RBAC_JDBC_DRIVER") : "org.h2.Driver");
            config.setUsername(engineDatabase ? engineVariable("RBAC_DB_USER") : "sa");
            config.setPassword(engineDatabase ? engineVariable("RBAC_DB_PASSWORD") : "");
            config.setMinimumIdle(1);

            HikariDataSource dataSource = new HikariDataSource(config);
            // Check and seed over one connection, then give the application this same test pool.
            try (Connection connection = dataSource.getConnection()) {
                requireEmptyDatabase(connection, engine);
                var seed = new ResourceDatabasePopulator(new ClassPathResource("init-data.sql"));
                seed.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
                seed.populate(connection);
                return dataSource;
            } catch (SQLException | RuntimeException e) {
                dataSource.close();
                throw new IllegalStateException("Unable to initialize the local RBAC test database: " + e.getMessage(), e);
            }
        }
    }

    private static String engineVariable(String name) {
        String value = System.getenv(name);
        if (value == null) {
            throw new IllegalStateException(name + " is not set: engine mode needs RBAC_JDBC_DRIVER, RBAC_DB_USER and "
                    + "RBAC_DB_PASSWORD together with RBAC_JDBC_URL. Unset RBAC_JDBC_URL to run on the in-memory H2 "
                    + "database");
        }
        return value;
    }

    private static void requireEmptyDatabase(Connection connection, String engine) throws SQLException {
        if (engine.equals("mysql") && (connection.getCatalog() == null || connection.getCatalog().isBlank())) {
            throw new IllegalStateException("RBAC_JDBC_URL names no database");
        }
        String tables = switch (engine) {
            case "h2" -> "SELECT CONCAT(table_schema, '.', table_name) FROM information_schema.tables "
                    + "WHERE table_schema = SCHEMA() ORDER BY 1";
            case "mysql" -> "SELECT CONCAT(table_schema, '.', table_name) FROM information_schema.tables "
                    + "WHERE table_schema = DATABASE() ORDER BY 1";
            default -> "SELECT n.nspname || '.' || c.relname FROM pg_class c "
                    + "JOIN pg_namespace n ON n.oid = c.relnamespace "
                    + "WHERE n.nspname NOT IN ('pg_catalog', 'information_schema') AND n.nspname !~ '^pg_toast' "
                    + "AND c.relkind IN ('r', 'p', 'v', 'm', 'f') ORDER BY 1";
        };
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(tables + " LIMIT 5")) {
            if (rows.next()) {
                List<String> found = new ArrayList<>();
                do {
                    found.add(rows.getString(1));
                } while (rows.next());
                throw new IllegalStateException("The RBAC test database already holds tables or views, for example "
                        + String.join(", ", found) + ". Give the test an empty database for every run");
            }
        }
    }

    /** The engines this test was run on; another one cannot be checked for being empty. */
    private static String engineOf(String url) {
        for (String engine : List.of("h2", "mysql", "postgresql")) {
            if (url.startsWith("jdbc:" + engine + ":")) {
                return engine;
            }
        }
        throw new IllegalStateException("RBAC_JDBC_URL does not start with jdbc:h2:, jdbc:mysql: or jdbc:postgresql:, "
                + "the engines this test was run on, so it cannot tell whether that database is empty. Unset "
                + "RBAC_JDBC_URL to run on the in-memory H2 database");
    }

    @Test
    void passwordLoginLoadsTheProfileAndGrants() throws Exception {
        Account account = createAccount(1, 0);
        grantAdmin(account);

        JsonNode tokens = tokens(login(account, account.password())
                .andExpect(jsonPath("$.data.permissions", hasItem("system:user:view"))));
        String bearer = "Bearer " + tokens.path("accessToken").asText();
        mvc.perform(get("/api/auth/userinfo").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.username").value(account.username()))
                .andExpect(jsonPath("$.data.roles", hasItem("ADMIN")))
                .andExpect(jsonPath("$.data.permissions", hasItem("system:user:view")));
        mvc.perform(get(PERMISSION_PATH).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
        mvc.perform(get(ROLE_PATH).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
    }

    @Test
    void badCredentialsAndInactiveAccountsReceiveNoToken() throws Exception {
        Account active = createAccount(1, 0);
        Account disabled = createAccount(0, 0);
        Account deleted = createAccount(1, 1);
        Account unknown = new Account(randomUsername(), UUID.randomUUID().toString());

        assertNoToken(login(active, UUID.randomUUID().toString()));
        assertNoToken(login(disabled, disabled.password()));
        assertNoToken(login(deleted, deleted.password()));
        assertNoToken(login(unknown, unknown.password()));
    }

    @Test
    void anonymousAndUnassignedUsersAreDenied() throws Exception {
        mvc.perform(get(PERMISSION_PATH)).andExpect(status().isUnauthorized());

        Account account = createAccount(1, 0);
        String bearer = "Bearer " + tokens(login(account, account.password())).path("accessToken").asText();
        mvc.perform(get(PERMISSION_PATH).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden());
        mvc.perform(get(ROLE_PATH).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden());
    }

    @Test
    void deletedMembershipDoesNotGrantPermissionsOrRoles() throws Exception {
        Account account = createAccount(1, 0);
        grantAdmin(account);
        revokeMembership(account);

        JsonNode tokens = tokens(login(account, account.password())
                .andExpect(jsonPath("$.data.permissions").isEmpty()));
        String bearer = "Bearer " + tokens.path("accessToken").asText();
        mvc.perform(get(PERMISSION_PATH).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden());
        mvc.perform(get(ROLE_PATH).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden());
    }

    @Test
    void permissionCodeCannotBecomeAnAdminRole() throws Exception {
        Account account = createAccount(1, 0);
        jdbc.update("INSERT INTO sys_role (role_code, role_name) VALUES ('RBAC_PROBE', 'Probe role')");
        jdbc.update("""
                INSERT INTO sys_permission (permission_name, permission_code, resource_type)
                VALUES ('Probe permission', 'ROLE_ADMIN', 1)
                """);
        jdbc.update("""
                INSERT INTO sys_role_permission (role_id, permission_id)
                SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
                WHERE r.role_code = 'RBAC_PROBE' AND p.permission_code = 'ROLE_ADMIN'
                """);
        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT u.id, r.id FROM sys_user u CROSS JOIN sys_role r
                WHERE u.username = ? AND r.role_code = 'RBAC_PROBE'
                """, account.username());

        JsonNode tokens = tokens(login(account, account.password())
                .andExpect(jsonPath("$.data.permissions").isEmpty()));
        mvc.perform(get(ROLE_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.path("accessToken").asText()))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshReissuesCurrentRolesAndPermissions() throws Exception {
        Account account = createAccount(1, 0);
        grantAdmin(account);
        JsonNode original = tokens(login(account, account.password()));
        JsonNode refreshed = tokens(refresh(original.path("refreshToken").asText()));

        String authorized = "Bearer " + refreshed.path("accessToken").asText();
        mvc.perform(get(PERMISSION_PATH).header(HttpHeaders.AUTHORIZATION, authorized))
                .andExpect(status().isOk());
        mvc.perform(get(ROLE_PATH).header(HttpHeaders.AUTHORIZATION, authorized))
                .andExpect(status().isOk());

        revokeMembership(account);
        JsonNode afterRevocation = tokens(refresh(refreshed.path("refreshToken").asText()));
        String unassigned = "Bearer " + afterRevocation.path("accessToken").asText();
        mvc.perform(get(PERMISSION_PATH).header(HttpHeaders.AUTHORIZATION, unassigned))
                .andExpect(status().isForbidden());
        mvc.perform(get(ROLE_PATH).header(HttpHeaders.AUTHORIZATION, unassigned))
                .andExpect(status().isForbidden());
    }

    @Test
    void disabledAccountCannotRefresh() throws Exception {
        Account account = createAccount(1, 0);
        JsonNode original = tokens(login(account, account.password()));
        jdbc.update("UPDATE sys_user SET status = 0 WHERE username = ?", account.username());

        assertNoToken(refresh(original.path("refreshToken").asText()));
    }

    private Account createAccount(int status, int deleted) {
        Account account = new Account(randomUsername(), UUID.randomUUID().toString());
        jdbc.update("INSERT INTO sys_user (username, password, status, deleted) VALUES (?, ?, ?, ?)",
                account.username(), passwords.encode(account.password()), status, deleted);
        return account;
    }

    private static String randomUsername() {
        return "rbac-" + UUID.randomUUID();
    }

    private void grantAdmin(Account account) {
        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT u.id, r.id FROM sys_user u CROSS JOIN sys_role r
                WHERE u.username = ? AND r.role_code = 'ADMIN'
                """, account.username());
    }

    private void revokeMembership(Account account) {
        jdbc.update("""
                UPDATE sys_user_role SET deleted = 1
                WHERE user_id = (SELECT id FROM sys_user WHERE username = ?)
                """, account.username());
    }

    private ResultActions login(Account account, String password) throws Exception {
        return mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("username", account.username(), "password", password))));
    }

    private ResultActions refresh(String token) throws Exception {
        return mvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("refreshToken", token))));
    }

    private JsonNode tokens(ResultActions actions) throws Exception {
        byte[] body = actions.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(body).path("data");
    }

    private static void assertNoToken(ResultActions actions) throws Exception {
        actions.andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.data.accessToken").doesNotExist())
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist());
    }

    private record Account(String username, String password) {
    }

    @RestController
    static class ProbeController {
        @GetMapping(PERMISSION_PATH)
        @PreAuthorize("hasAuthority('system:user:view')")
        public String permission() {
            return "allowed";
        }

        @GetMapping(ROLE_PATH)
        @PreAuthorize("hasRole('ADMIN')")
        public String role() {
            return "allowed";
        }
    }
}
