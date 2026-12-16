/*
 * RequiresPermissionConsistencyTest template
 * ==========================================
 * Purpose: a pure static reflection test verifying that permission codes referenced by the
 *          project's permission annotation are consistent with the seeded sys_permission rows.
 *          No Spring context, no DB, no Mockito; runs with mvn test (surefire includes *Test by default).
 *
 * The defaults match the init-project scaffold of the FastDDD Maven plugin: sys_permission is seeded
 * in src/main/resources/init-data.sql with three-segment codes such as system:user:view.
 *
 * Usage (copy into src/test/java/<base package>/security/ and adapt per the comments):
 *   1. Set SCAN_BASE_PACKAGE to the project's base package and declare this test in
 *      <base package>.security. The test requires that exact pairing so that a narrower scope
 *      cannot pass by checking only some endpoints.
 *      A scan that finds no annotated endpoint fails as well: it cannot be told from a scan that
 *      looks in the wrong place. Set ALLOW_EMPTY_SCAN to true only for a project that has no
 *      annotated endpoint yet.
 *   2. ANNOTATION_CLASS defaults to <base package>.security.RequiresPermission, where the minimal
 *      annotation from the security reference of the fastddd-development skill lives. Point it at the
 *      project's own annotation when it lives elsewhere. The annotation must expose String[] value();
 *      a logical() attribute is optional and is checked only when present. Spring's @PreAuthorize
 *      carries a SpEL string instead and is not read by this template as-is.
 *   3. SEED_SOURCES covers the scaffold's init-data.sql and defaults to its MySQL dialect. Set
 *      the dialect for each source, and add patterns for permission seeds in other files.
 *   4. Fill in ALLOWED_AND (a whitelist of deliberate AND usages; empty for most projects)
 *   5. Adjust PERMISSION_CODE_FORMAT when the project's code naming convention differs.
 *      The reader handles literal permission_code values in explicit-column INSERT ... VALUES
 *      statements and, for PostgreSQL and H2, in INSERT ... SELECT * FROM (VALUES ...) statements.
 *      Adapt it or use a database-backed check for procedural or computed seeds.
 *
 * Four checks:
 *   Check 1 (hard failure): usedCodes ⊆ seededCodes — referenced but unseeded → the permission
 *                        check finds no row and rejects every role
 *   Check 2 (soft WARN): seeded codes that no annotation references — orphans to review
 *   Check 3 (hard failure): multi-value annotations whose logical is not OR (unless whitelisted) —
 *                        an unintended AND requires holding every code and locks roles out
 *   Check 4 (soft WARN): codes outside the module:resource:operation form, and write codes whose
 *                        module:resource:view read sibling is not seeded — typo detection
 *
 * Parser self-tests cover the supported dialect forms, the statements that must fail and the
 * false-positive regression.
 */

// ======== Replace with the project's package ========
// package com.yourproject.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Permission-code consistency contract test.
 *
 * <p>Purely static: reflects over all Controllers' class-/method-level permission annotations,
 * and reads seed SQL file text to extract the seeded permission-code set. No Spring context, no DB,
 * no Mockito. Runs with {@code mvn test}.
 *
 * <p>Catches manual-sync mistakes that mocked tests cannot see (the permission aspect is mocked there):
 * <ul>
 *   <li>referenced in an annotation but never seeded → the permission check finds no row and
 *       rejects every role (how that surfaces — 400, 403 — depends on the project's enforcement)</li>
 *   <li>multi-value annotation evaluated as AND by mistake → every role is locked out</li>
 * </ul>
 * Role grants (sys_role_permission) are not covered — add request-level tests that demonstrate an
 * allowed role succeeds and a denied role is rejected, and run them against a disposable database.
 */
@DisplayName("Permission annotations ↔ seed consistency")
class RequiresPermissionConsistencyTest {

    // ======== Project customization — adapt these constants to the target project ========

    /** Root package to scan for Controllers (fully qualified). */
    private static final String SCAN_BASE_PACKAGE = "com.yourproject";

    /** Fully-qualified class name of the permission annotation (replace when the project's own lives elsewhere). */
    private static final String ANNOTATION_CLASS = "com.yourproject.security.RequiresPermission";

    /**
     * Set to true only while no endpoint carries the permission annotation yet. An empty scan fails the test by
     * default: it cannot be told from a scan of the wrong package or annotation class.
     */
    private static final boolean ALLOW_EMPTY_SCAN = false;

    /**
     * Locations of seed SQL files (classpath resource patterns). The scaffold seeds sys_permission in
     * init-data.sql; add the project's migration or extra seed files here when they insert permission rows.
     * Only literal permission_code values are read: from explicit-column INSERT ... VALUES statements into
     * sys_permission and, for PostgreSQL and H2, from INSERT ... SELECT * FROM (VALUES ...) statements.
     * SQL comments and strings in other columns do not count as seeds.
     */
    private static final List<SeedSource> SEED_SOURCES = List.of(
            new SeedSource("classpath*:init-data.sql", SqlDialect.MYSQL)
    );

    /**
     * Whitelist of deliberate multi-value AND usages (an empty set for most projects).
     * Format: "fully.qualified.ClassName" or "fully.qualified.ClassName#methodName".
     */
    private static final Set<String> ALLOWED_AND = Set.of();

    private enum SqlDialect { MYSQL, POSTGRESQL, H2 }

    private record SeedSource(String resourcePattern, SqlDialect dialect) {}

    private static final Pattern PERMISSION_CODE_FORMAT =
            Pattern.compile("[a-z][a-z0-9_]*(?::[a-z][a-z0-9_]*){2}");
    private static final String READ_OPERATION = "view";

    // ======== Generic logic below — usually no changes needed ========

    private static final Set<String> MYSQL_INSERT_MODIFIERS =
            Set.of("low_priority", "high_priority", "delayed", "ignore");
    private static final Pattern DOLLAR_DELIMITER = Pattern.compile("\\$(?:[\\p{L}_][\\p{L}\\p{N}_]*)?\\$");
    private static final String DELIMITER_MESSAGE = "MySQL client directives such as DELIMITER are not supported in "
            + "seed sources: keep permission seeds as plain INSERT ... VALUES statements";

    private enum TokenType { WORD, IDENTIFIER, STRING, ESCAPE_STRING, DOLLAR_STRING, EXECUTABLE_COMMENT, SYMBOL }

    private record SqlToken(TokenType type, String text) {
        boolean keyword(String word) {
            return type == TokenType.WORD && text.equalsIgnoreCase(word);
        }

        boolean symbol(String symbol) {
            return type == TokenType.SYMBOL && text.equals(symbol);
        }

        boolean identifier() {
            return type == TokenType.WORD || type == TokenType.IDENTIFIER;
        }

        boolean identifierNamed(String name, SqlDialect dialect) {
            if (type == TokenType.WORD || (type == TokenType.IDENTIFIER && dialect == SqlDialect.MYSQL)) {
                return text.equalsIgnoreCase(name);
            }
            return type == TokenType.IDENTIFIER
                    && text.equals(dialect == SqlDialect.H2 ? name.toUpperCase(Locale.ROOT) : name);
        }
    }

    private record PermOccurrence(String location, String[] codes, Object logical) {}
    private record SqlTuple(List<List<SqlToken>> fields, int end) {}

    @Test
    @DisplayName("Check 1 + Check 3: used ⊆ seeded + multi-value must be OR")
    void check1AndCheck3() throws Exception {
        List<PermOccurrence> occurrences = scanAnnotations();
        boolean check3Applies = logicalAttribute() != null;
        List<String> andViolations = new ArrayList<>();

        for (PermOccurrence o : occurrences) {
            // Check 3: multi-value with logical != OR → violation (an unintended AND locks everything out)
            if (check3Applies && o.codes.length > 1 && isNotOr(o.logical) && !ALLOWED_AND.contains(o.location)) {
                andViolations.add(o.location + " -> " + List.of(o.codes) + " (logical=" + o.logical + ")");
            }
        }
        if (!check3Applies) {
            System.out.println("[WARN] Check 3 skipped: " + ANNOTATION_CLASS + " has no logical() attribute.");
        }

        Set<String> usedCodes = usedCodes(occurrences);
        Set<String> seededCodes = scanSeedCodes();

        // Check 1 (hard): used ⊆ seeded
        List<String> unseeded = new ArrayList<>(usedCodes);
        unseeded.removeAll(seededCodes);
        assertThat(unseeded)
                .as("Check 1 failed: the following %d permission code(s) are referenced by annotations but have no "
                        + "sys_permission row. Add them to the seed file(s) %s.", unseeded.size(), SEED_SOURCES)
                .isEmpty();

        // Check 3 (hard): multi-value must be OR
        assertThat(andViolations)
                .as("Check 3 failed: the following %d multi-value annotations do not evaluate as OR → every role is locked out. "
                        + "Set logical = <Annotation>.Logical.OR. For a deliberate AND, register the location in ALLOWED_AND.",
                        andViolations.size())
                .isEmpty();
    }

    @Test
    @DisplayName("Check 2 + Check 4: orphan codes + naming convention (soft WARN)")
    void check2AndCheck4() throws Exception {
        Set<String> seededCodes = scanSeedCodes();
        Set<String> usedCodes = usedCodes(scanAnnotations());

        // Check 2 (soft): seeded codes that no annotation references
        List<String> orphans = new ArrayList<>(seededCodes);
        orphans.removeAll(usedCodes);
        if (!orphans.isEmpty()) {
            System.out.println("[WARN] Check 2: the following " + orphans.size()
                    + " seeded permission code(s) are not referenced by any Controller annotation "
                    + "(deprecated codes, or endpoints still to come): " + orphans);
        }

        // Check 4 (soft): module:resource:operation form, and a seeded read sibling for every write code
        List<String> namingProblems = new ArrayList<>();
        Set<String> allCodes = new TreeSet<>(seededCodes);
        allCodes.addAll(usedCodes);
        for (String code : allCodes) {
            if (!PERMISSION_CODE_FORMAT.matcher(code).matches()) {
                namingProblems.add(code + " -> expected lowercase module:resource:operation");
                continue;
            }
            int lastColon = code.lastIndexOf(':');
            boolean readCode = READ_OPERATION.equals(code.substring(lastColon + 1));
            String readSibling = code.substring(0, lastColon + 1) + READ_OPERATION;
            if (!readCode && !seededCodes.contains(readSibling)) {
                namingProblems.add(code + " -> write code without a seeded read sibling '" + readSibling + "' (resource typo?)");
            }
        }
        if (!namingProblems.isEmpty()) {
            System.out.println("[WARN] Check 4: the following " + namingProblems.size()
                    + " permission code(s) break the module:resource:operation convention: " + namingProblems);
        }
    }

    @Test
    @DisplayName("Only the permission_code column supplies seeds")
    void seedSqlParsingSelfTest() {
        assertThat(seedCodesIn("""
                -- INSERT INTO sys_permission (permission_code) VALUES ('order:commented:view');
                /* INSERT INTO sys_permission (permission_code) VALUES ('order:blocked:view'); */
                INSERT IGNORE /* inline comment */ INTO `app`.`sys_permission`
                  (remark, `permission_code`, create_time) VALUES
                    ('order:item:cancel', 'order:item:view', COALESCE(NULL, CURRENT_TIMESTAMP)),
                    ('semi; colon -- it''s quoted', 'order:item:create', CURRENT_TIMESTAMP)
                  ON DUPLICATE KEY UPDATE remark = 'order:item:delete';
                INSERT INTO sys_role_permission (role_id, permission_id) VALUES (1, 2);
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:read')
                """, SqlDialect.MYSQL)).containsExactlyInAnyOrder("order:item:view", "order:item:create", "order:item:read");
    }

    @Test
    @DisplayName("MySQL accepts modifiers, optional INTO, VALUE and row alias upserts")
    void mysqlInsertFormsSelfTest() {
        assertThat(seedCodesIn("""
                INSERT LOW_PRIORITY sys_permission (permission_code) VALUE ('order:low:view');
                INSERT HIGH_PRIORITY IGNORE INTO sys_permission (permission_code) VALUES ('order:high:view');
                INSERT DELAYED INTO sys_permission (`permission_code`) VALUES ('order:delayed:view');
                INSERT IGNORE sys_permission (permission_code) VALUES ('order:ignore:view');
                INSERT INTO sys_permission (permission_code, remark) VALUES ('order:alias:view', 'n')
                  AS new ON DUPLICATE KEY UPDATE remark = new.remark;
                INSERT INTO sys_permission (permission_code, remark) VALUES ('order:alias2:view', 'n')
                  AS new(code, note) ON DUPLICATE KEY UPDATE remark = note;
                """, SqlDialect.MYSQL)).containsExactlyInAnyOrder("order:low:view", "order:high:view",
                "order:delayed:view", "order:ignore:view", "order:alias:view", "order:alias2:view");
    }

    @Test
    @DisplayName("PostgreSQL accepts standalone RETURNING, aliases and OVERRIDING")
    void postgresqlInsertFormsSelfTest() {
        assertThat(seedCodesIn("""
                INSERT INTO public."sys_permission" AS p ("permission_code")
                  VALUES ('order:item:return') RETURNING p.permission_code;
                INSERT INTO "app-data".sys_permission (permission_code)
                  OVERRIDING SYSTEM VALUE VALUES ('order:system:view');
                INSERT INTO sys_permission (permission_code)
                  OVERRIDING USER VALUE VALUES ('order:user:view') ON CONFLICT DO NOTHING;
                """, SqlDialect.POSTGRESQL)).containsExactlyInAnyOrder("order:item:return",
                "order:system:view", "order:user:view");
    }

    @Test
    @DisplayName("Unsupported writes cannot be counted as independent seed inserts")
    void unsupportedSeedInsertFormSelfTest() {
        for (String unsupported : List.of(
                "REPLACE sys_permission (permission_code) VALUES ('order:replace:view');",
                "REPLACE INTO `shop`.`sys_permission` (`permission_code`) VALUES ('order:replace:view');",
                "/*!80000 INSERT sys_permission (permission_code) VALUES ('order:conditional:view') */;")) {
            assertThatThrownBy(() -> seedCodesIn(unsupported, SqlDialect.MYSQL))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Unsupported sys_permission seed syntax");
        }
        for (String unsupported : List.of(
                "WITH s AS (SELECT 1) INSERT INTO sys_permission (permission_code) VALUES ('order:cte:view');",
                """
                DO $$ BEGIN
                    IF false THEN
                        PERFORM 1;
                        INSERT INTO sys_permission (permission_code) VALUES ('order:never:view');
                    END IF;
                END $$;
                """,
                """
                CREATE OR REPLACE FUNCTION seed_permission() RETURNS void AS $seed$
                BEGIN
                    PERFORM 1;
                    INSERT INTO sys_permission (permission_code) VALUES ('order:fn:view');
                END $seed$ LANGUAGE plpgsql;
                """,
                """
                CREATE FUNCTION seed_permission() RETURNS void LANGUAGE SQL
                BEGIN ATOMIC
                    SELECT 1;
                    INSERT INTO sys_permission (permission_code) VALUES ('order:atomic:view');
                END;
                """)) {
            assertThatThrownBy(() -> seedCodesIn(unsupported, SqlDialect.POSTGRESQL))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Unsupported sys_permission seed syntax");
        }
    }

    @Test
    @DisplayName("Comments, non-seed statements and unrelated literals never supply codes")
    void nonSeedSqlSelfTest() {
        assertThat(seedCodesIn("""
                # It's a deployment note; INSERT sys_permission (permission_code) VALUES ('order:comment:view');
                INSERT INTO sys_permission_log (permission_code) VALUES ('order:log:view');
                INSERT INTO audit.sys_log (a) VALUES ("REPLACE INTO sys_permission");
                SELECT `INSERT INTO sys_permission` FROM audit.sys_log;
                INSERT INTO sys_role_permission (role_id, permission_id)
                  SELECT r.id, p.id FROM sys_role r JOIN sys_permission p ON p.permission_code = 'order:select:view';
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                """, SqlDialect.MYSQL)).containsExactly("order:item:view");
        assertThat(seedCodesIn("""
                SELECT $note$; INSERT INTO sys_permission (permission_code) VALUES ('order:literal:view');$note$;
                SELECT "INSERT INTO sys_permission" FROM audit.sys_log;
                DO $$ BEGIN PERFORM 1; END $$;
                /* outer /* nested */ INSERT INTO sys_permission (permission_code) VALUES ('order:comment:view'); */
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                """, SqlDialect.POSTGRESQL)).containsExactly("order:item:view");
    }

    @Test
    @DisplayName("String boundaries and seed codes use the selected dialect")
    void seedSqlBackslashSelfTest() {
        String insert = "INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');\n";
        assertThat(seedCodesIn("INSERT INTO sys_menu (menu_name) VALUES ('C:\\'); -- closing quote: '\n" + insert,
                SqlDialect.POSTGRESQL)).containsExactly("order:item:view");
        assertThat(seedCodesIn("INSERT INTO sys_menu (menu_name) VALUES (E'it\\'s');\n" + insert,
                SqlDialect.POSTGRESQL)).containsExactly("order:item:view");
        assertThat(seedCodesIn("INSERT INTO sys_menu (menu_name) VALUES ('it\\'s');\n" + insert,
                SqlDialect.MYSQL)).containsExactly("order:item:view");
        String escaped = "INSERT INTO sys_permission (permission_code) VALUES ('order:item:slash\\\\path');";
        assertThat(seedCodesIn(escaped, SqlDialect.POSTGRESQL)).containsExactly("order:item:slash\\\\path");
        assertThat(seedCodesIn(escaped, SqlDialect.MYSQL)).containsExactly("order:item:slash\\path");
    }

    @Test
    @DisplayName("A BOM does not hide the first H2 seed")
    void byteOrderMarkSelfTest() {
        assertThat(seedCodesIn("\uFEFFINSERT INTO sys_permission (permission_code) VALUES ('order:item:view');",
                SqlDialect.H2)).containsExactly("order:item:view");
    }

    @Test
    @DisplayName("Parse errors identify the offending statement")
    void seedSqlErrorContextSelfTest() {
        assertThatThrownBy(() -> seedCodesIn("""
                CREATE TABLE a (x INT);

                -- permission seeds
                INSERT INTO sys_permission (permission_code, remark)
                  VALUES ('order:item:view');
                """, SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("seed SQL statement 2: sys_permission insert column and value counts differ")
                .hasMessageContaining("INSERT INTO sys_permission (permission_code, remark)");
        assertThatThrownBy(() -> seedCodesIn("""
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                /* unterminated
                """, SqlDialect.POSTGRESQL))
                .hasMessageContaining("seed SQL statement 2: Unclosed SQL block comment");
        assertThatThrownBy(() -> seedCodesIn("DO $$ BEGIN PERFORM 1; END $$;", SqlDialect.MYSQL))
                .hasMessageContaining("Dollar-quoted SQL requires the PostgreSQL or H2 seed dialect");
    }

    @Test
    @DisplayName("Unsupported values fail explicitly")
    void unsupportedSeedSqlSelfTest() {
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT INTO sys_permission VALUES ('order:item:view');", SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("explicit column list");
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT INTO sys_permission (permission_code) SELECT code FROM staging;", SqlDialect.POSTGRESQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("literal VALUES");
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT INTO sys_permission (permission_code, remark) VALUES (concat('order:', 'item:view'), 'note');",
                SqlDialect.H2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("string literal");
    }

    @Test
    @DisplayName("The INSERT ... SELECT * FROM (VALUES ...) seeds of Tooling 1.0.9 are read on PostgreSQL and H2")
    void selectFromValuesSelfTest() {
        String guard = "WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE permission_code = 'system:user:view')";
        String seed = """
                INSERT INTO sys_permission (permission_code, permission_name, sort_order)
                SELECT * FROM (VALUES
                ('system:user:view', 'View users', 1),
                ('system:role:view', 'View roles', 2)
                ) AS seed
                """ + guard + ";";
        for (SqlDialect dialect : List.of(SqlDialect.POSTGRESQL, SqlDialect.H2)) {
            assertThat(seedCodesIn(seed, dialect)).containsExactlyInAnyOrder("system:role:view", "system:user:view");
            // a literal that appears only inside the guard is not a seed
            assertThat(seedCodesIn(seed.replace(guard, guard.replace("'system:user:view'", "'system:probe:guard'")), dialect))
                    .containsExactlyInAnyOrder("system:role:view", "system:user:view");
            assertThat(seedCodesIn(seed.replace(") AS seed", ")"), dialect))
                    .containsExactlyInAnyOrder("system:role:view", "system:user:view");
        }
        assertThat(seedCodesIn(seed.replace(" " + guard, ""), SqlDialect.H2))
                .containsExactlyInAnyOrder("system:role:view", "system:user:view");
        // OVERRIDING SYSTEM VALUE may stand between the column list and SELECT (PostgreSQL)
        assertThat(seedCodesIn(seed.replace("SELECT * FROM (VALUES", "OVERRIDING SYSTEM VALUE SELECT * FROM (VALUES"), SqlDialect.POSTGRESQL))
                .containsExactlyInAnyOrder("system:role:view", "system:user:view");
        assertThatThrownBy(() -> seedCodesIn(seed, SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("literal VALUES");
        for (String unsupported : List.of(
                "INSERT INTO sys_permission (permission_code) SELECT code FROM staging;",
                seed.replace("SELECT * FROM (VALUES", "SELECT * FROM staging"),
                seed.replace(") AS seed", ""),
                seed.replace("WHERE NOT EXISTS", "UNION SELECT * FROM staging WHERE NOT EXISTS"),
                seed.replace(guard + ";", guard.substring(0, guard.length() - 1) + ";"),
                seed.replace("'View roles', 2)", "'View roles')"))) {
            for (SqlDialect dialect : List.of(SqlDialect.POSTGRESQL, SqlDialect.H2)) {
                assertThatThrownBy(() -> seedCodesIn(unsupported, dialect))
                        .isInstanceOf(IllegalArgumentException.class);
            }
        }
    }

    @Test
    @DisplayName("MERGE and LOAD DATA into sys_permission fail instead of being skipped")
    void otherSeedWriteSelfTest() {
        assertThatThrownBy(() -> seedCodesIn("""
                MERGE INTO sys_permission p USING (VALUES ('order:merge:view')) AS v(code) ON p.permission_code = v.code
                WHEN NOT MATCHED THEN INSERT (permission_code) VALUES (v.code);
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                """, SqlDialect.POSTGRESQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("seed SQL statement 1")
                .hasMessageContaining("Unsupported sys_permission seed syntax");
        assertThatThrownBy(() -> seedCodesIn(
                "MERGE INTO sys_permission (permission_code) KEY(permission_code) VALUES ('order:merge:view');",
                SqlDialect.H2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported sys_permission seed syntax");
        assertThatThrownBy(() -> seedCodesIn(
                "LOAD DATA LOCAL INFILE 'seed.tsv' INTO TABLE shop.sys_permission (permission_code);",
                SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported sys_permission seed syntax");
        // The same statements aimed at other tables stay ignored
        assertThat(seedCodesIn("""
                MERGE INTO sys_menu m USING (VALUES ('M2')) AS v(code) ON m.menu_code = v.code
                WHEN NOT MATCHED THEN INSERT (menu_code) VALUES (v.code);
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                """, SqlDialect.POSTGRESQL)).containsExactly("order:item:view");
        assertThat(seedCodesIn("MERGE INTO sys_menu (menu_code) KEY(menu_code) VALUES ('M1');", SqlDialect.H2))
                .isEmpty();
        assertThat(seedCodesIn("""
                LOAD DATA LOCAL INFILE 'into table sys_permission' INTO TABLE sys_menu (menu_code);
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                """, SqlDialect.MYSQL)).containsExactly("order:item:view");
    }

    @Test
    @DisplayName("PostgreSQL COPY rows cannot be mistaken for permission seed statements")
    void postgresqlCopySelfTest() {
        String seed = "INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');\n";
        assertThatThrownBy(() -> seedCodesIn(seed + """
                COPY public.import_notes (note) FROM STDIN;
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:copied-note');
                \\.
                """, SqlDialect.POSTGRESQL))
                .hasMessageContaining("seed SQL statement 2")
                .hasMessageContaining("COPY FROM STDIN");
        for (String copy : List.of(
                "COPY public.sys_permission (permission_code) FROM STDIN;\norder:item:copy\n\\.\n",
                "COPY public.sys_permission FROM 'permissions.tsv';")) {
            assertThatThrownBy(() -> seedCodesIn(seed + copy, SqlDialect.POSTGRESQL))
                    .hasMessageContaining("seed SQL statement 2")
                    .hasMessageContaining("COPY FROM into sys_permission");
        }
        assertThatThrownBy(() -> seedCodesIn(seed + "\\copy import_notes (note) FROM STDIN\n", SqlDialect.POSTGRESQL))
                .hasMessageContaining("psql \\copy");
        assertThat(seedCodesIn(seed + """
                COPY sys_permission TO STDOUT;
                COPY (SELECT permission_code FROM sys_permission) TO STDOUT;
                COPY public.import_notes FROM 'notes.tsv';
                """, SqlDialect.POSTGRESQL)).containsExactly("order:item:view");
    }

    @Test
    @DisplayName("A quoted table name in a source read as MySQL fails with a dialect hint")
    void quotedSeedUnderMysqlDialectSelfTest() {
        String postgresql = """
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                INSERT INTO "sys_permission" ("permission_code") VALUES ('order:quoted:view');
                """;
        assertThat(seedCodesIn(postgresql, SqlDialect.POSTGRESQL))
                .containsExactlyInAnyOrder("order:item:view", "order:quoted:view");
        assertThatThrownBy(() -> seedCodesIn(postgresql, SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("seed SQL statement 2")
                .hasMessageContaining("dialect");
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT IGNORE INTO public.\"sys_permission\" (permission_code) VALUES ('order:q:view');",
                SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dialect");
        // MySQL double-quoted strings are still read as values
        assertThat(seedCodesIn(
                "INSERT INTO sys_permission (permission_code) VALUES (\"order:double:view\");", SqlDialect.MYSQL))
                .containsExactly("order:double:view");
    }

    @Test
    @DisplayName("MySQL accepts a row alias without an upsert clause and adjacent string literals")
    void mysqlAliasAndAdjacentLiteralsSelfTest() {
        assertThat(seedCodesIn("""
                INSERT INTO sys_permission (permission_code, remark) VALUES ('order:bare:view', 'n') AS new;
                INSERT INTO sys_permission (permission_code, remark) VALUE ('order:bare2:view', 'n') AS new(code, note);
                INSERT INTO sys_permission (permission_code) VALUES ('order' ':adjacent' ':view');
                """, SqlDialect.MYSQL)).containsExactlyInAnyOrder(
                "order:bare:view", "order:bare2:view", "order:adjacent:view");
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT INTO sys_permission (permission_code) VALUES ('order:item:view') AS new remark = 1;",
                SqlDialect.MYSQL))
                .hasMessageContaining("Unsupported clause after sys_permission VALUES");
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT INTO sys_permission (permission_code) VALUES ('order:item:view') next_row;",
                SqlDialect.MYSQL))
                .hasMessageContaining("Unsupported clause after sys_permission VALUES");
        // Same-line adjacent literals are accepted by MySQL but are not valid PostgreSQL syntax.
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT INTO sys_permission (permission_code) VALUES ('order' ':item:view');", SqlDialect.POSTGRESQL))
                .hasMessageContaining("string literal");
    }

    @Test
    @DisplayName("MySQL DELIMITER lines are named in the error")
    void mysqlDelimiterSelfTest() {
        assertThatThrownBy(() -> seedCodesIn("""
                DELIMITER $$
                CREATE PROCEDURE seed_permission()
                BEGIN INSERT INTO sys_permission (permission_code) VALUES ('order:p:view'); END$$
                DELIMITER ;
                """, SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DELIMITER")
                .hasMessageNotContaining("Dollar-quoted SQL requires");
        assertThatThrownBy(() -> seedCodesIn("DELIMITER ;;\n", SqlDialect.MYSQL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DELIMITER")
                .hasMessageNotContaining("Unsupported sys_permission seed syntax");
    }

    // ======== Internal helpers ========

    /** Every permission code referenced by an annotation ("*" excluded). */
    private static Set<String> usedCodes(List<PermOccurrence> occurrences) {
        Set<String> usedCodes = new TreeSet<>();
        for (PermOccurrence o : occurrences) {
            for (String c : o.codes) {
                if (!"*".equals(c)) usedCodes.add(c);
            }
        }
        return usedCodes;
    }

    /**
     * Reflectively scans the permission annotation on all Controllers under SCAN_BASE_PACKAGE. An empty result
     * fails unless ALLOW_EMPTY_SCAN is true: it is what a wrong SCAN_BASE_PACKAGE or ANNOTATION_CLASS produces,
     * and every check would pass without checking anything.
     */
    private List<PermOccurrence> scanAnnotations() throws Exception {
        requireBasePackage();
        Class<? extends Annotation> annotation = loadAnnotationClass();
        Method logicalAttribute = logicalAttribute();

        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        List<PermOccurrence> result = new ArrayList<>();
        int controllers = 0;
        for (var bd : scanner.findCandidateComponents(SCAN_BASE_PACKAGE)) {
            controllers++;
            Class<?> clazz = Class.forName(bd.getBeanClassName());
            // class level
            Object classAnno = clazz.getAnnotation(annotation);
            if (classAnno != null) {
                result.add(occurrence(clazz.getName(), classAnno, logicalAttribute));
            }
            // method level, including endpoints inherited from project base classes
            for (Method m : endpointMethods(clazz)) {
                Object methodAnno = m.getAnnotation(annotation);
                if (methodAnno != null) {
                    result.add(occurrence(m.getDeclaringClass().getName() + "#" + m.getName(), methodAnno,
                            logicalAttribute));
                }
            }
        }
        if (result.isEmpty()) {
            String found = controllers == 0
                    ? "no Controller class was found under " + SCAN_BASE_PACKAGE
                    : controllers + " Controller class(es) were found under " + SCAN_BASE_PACKAGE
                    + ", none carrying " + ANNOTATION_CLASS;
            if (ALLOW_EMPTY_SCAN) {
                System.out.println("[WARN] Nothing checked: " + found + ". ALLOW_EMPTY_SCAN is true.");
            } else {
                assertThat(result)
                        .as("Nothing to check: %s. Set SCAN_BASE_PACKAGE to the project's base package and "
                                + "ANNOTATION_CLASS to the project's permission annotation. Only a project with no "
                                + "annotated endpoint yet sets ALLOW_EMPTY_SCAN to true.", found)
                        .isNotEmpty();
            }
        }
        return result;
    }

    /** The template lives in the security subpackage directly below the scan root. */
    private void requireBasePackage() throws Exception {
        String path = SCAN_BASE_PACKAGE.replace('.', '/');
        boolean exists = Thread.currentThread().getContextClassLoader().getResources(path).hasMoreElements()
                || ClassLoader.getSystemResources(path).hasMoreElements();
        assertThat(exists)
                .as("SCAN_BASE_PACKAGE '%s' does not exist on the classpath — set it to the project's base package. "
                        + "With a wrong package this test finds no endpoint and would pass without checking anything.",
                        SCAN_BASE_PACKAGE)
                .isTrue();
        String testPackage = getClass().getPackageName();
        assertThat(testPackage)
                .as("SCAN_BASE_PACKAGE '%s' must be the project base package, with this test declared directly "
                        + "in its security subpackage. A different scope can miss Controllers.", SCAN_BASE_PACKAGE)
                .isEqualTo(SCAN_BASE_PACKAGE + ".security");
    }

    private static Class<? extends Annotation> loadAnnotationClass() {
        try {
            return loadAnnotationClass(ANNOTATION_CLASS);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("ANNOTATION_CLASS '" + ANNOTATION_CLASS + "' is not on the classpath — "
                    + "point it at the project's permission annotation (default: <base package>.security.RequiresPermission, "
                    + "see the security reference of the fastddd-development skill)", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Annotation> loadAnnotationClass(String name) throws ClassNotFoundException {
        return (Class<? extends Annotation>) Class.forName(name);
    }

    /** The logical() attribute of the permission annotation, or null when the annotation has none. */
    private static Method logicalAttribute() {
        try {
            return loadAnnotationClass().getDeclaredMethod("logical");
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static PermOccurrence occurrence(String location, Object annotation, Method logicalAttribute) {
        String[] values;
        Object logical;
        try {
            values = (String[]) annotation.getClass().getMethod("value").invoke(annotation);
            logical = logicalAttribute == null ? null : logicalAttribute.invoke(annotation);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("The permission annotation " + ANNOTATION_CLASS
                    + " must expose a String[] value() attribute", e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read " + ANNOTATION_CLASS + " at " + location, e);
        }
        return new PermOccurrence(location, values, logical);
    }

    /**
     * Declared methods of the class and of every superclass up to Object. An override shadows the
     * inherited method (first occurrence wins), so each endpoint is looked at exactly once.
     */
    private static List<Method> endpointMethods(Class<?> clazz) {
        Set<String> seen = new LinkedHashSet<>();
        List<Method> methods = new ArrayList<>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (seen.add(m.getName() + Arrays.toString(m.getParameterTypes()))) {
                    methods.add(m);
                }
            }
        }
        return methods;
    }

    /** Extracts declared permission codes from each configured SQL source. */
    private Set<String> scanSeedCodes() throws Exception {
        Set<String> result = new TreeSet<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        for (SeedSource source : SEED_SOURCES) {
            for (Resource resource : resolver.getResources(source.resourcePattern())) {
                try (var input = resource.getInputStream()) {
                    result.addAll(seedCodesIn(new String(input.readAllBytes(), StandardCharsets.UTF_8), source.dialect()));
                } catch (IllegalArgumentException e) {
                    throw new IllegalStateException("Cannot read permission seeds from " + resource.getDescription()
                            + " (" + source.dialect() + "): " + e.getMessage(), e);
                }
            }
        }
        if (result.isEmpty()) {
            throw new IllegalStateException("No seeded permission codes found under " + SEED_SOURCES
                    + " — check the source patterns, SQL dialects and seed format");
        }
        return result;
    }

    private static Set<String> seedCodesIn(String sql, SqlDialect dialect) {
        Set<String> codes = new TreeSet<>();
        SqlLexer lexer = new SqlLexer(sql, dialect);
        for (int number = 1; lexer.hasMore(); number++) {
            int start = lexer.offset;
            try {
                readSeedInsert(lexer.nextStatement(), dialect, codes);
            } catch (IllegalArgumentException e) {
                String near = sql.substring(start, Math.min(sql.length(), start + 400)).strip().replaceAll("\\s+", " ");
                if (near.length() > 80) {
                    near = near.substring(0, 77) + "...";
                }
                throw new IllegalArgumentException("seed SQL statement " + number + ": " + e.getMessage()
                        + "; near: " + near, e);
            }
        }
        return codes;
    }

    private static void readSeedInsert(List<SqlToken> statement, SqlDialect dialect, Set<String> codes) {
        if (dialect == SqlDialect.POSTGRESQL) {
            rejectUnsupportedPostgresCopy(statement);
        }
        int columnsStart = permissionTargetEnd(statement, 0, dialect);
        if (!keywordAt(statement, 0, "insert") || columnsStart < 0) {
            int target = insertTargetIndex(statement, 0, dialect);
            if (dialect == SqlDialect.MYSQL && target >= 0 && target < statement.size()
                    && statement.get(target).type() == TokenType.STRING) {
                // No string can follow INSERT [INTO] in MySQL: these are the quoted names of another dialect.
                throw new IllegalArgumentException("A quoted table name follows INSERT INTO: MySQL reads double quotes "
                        + "as string delimiters. Select the SQL dialect of this seed source (SqlDialect.POSTGRESQL "
                        + "or SqlDialect.H2)");
            }
            boolean delimiter = keywordAt(statement, 0, "delimiter");
            if (delimiter || containsSeedWrite(statement, dialect)) {
                throw new IllegalArgumentException(delimiter && dialect == SqlDialect.MYSQL ? DELIMITER_MESSAGE
                        : "Unsupported sys_permission seed syntax: use separate explicit-column INSERT ... VALUES "
                        + "statements");
            }
            return;
        }

        if (dialect == SqlDialect.POSTGRESQL && keywordAt(statement, columnsStart, "as")
                && columnsStart + 1 < statement.size() && statement.get(columnsStart + 1).identifier()) {
            columnsStart += 2;
        }
        if (!symbolAt(statement, columnsStart, "(")) {
            throw new IllegalArgumentException("sys_permission seeds require an explicit column list");
        }
        SqlTuple columns = readTuple(statement, columnsStart);
        int codeColumn = -1;
        for (int i = 0; i < columns.fields().size(); i++) {
            List<SqlToken> field = columns.fields().get(i);
            if (field.size() == 1 && field.getFirst().identifierNamed("permission_code", dialect)) {
                codeColumn = i;
                break;
            }
        }
        if (codeColumn < 0) {
            throw new IllegalArgumentException("sys_permission insert is missing the permission_code column");
        }

        int valuesStart = columns.end();
        if (dialect == SqlDialect.POSTGRESQL && keywordAt(statement, valuesStart, "overriding")
                && (keywordAt(statement, valuesStart + 1, "system") || keywordAt(statement, valuesStart + 1, "user"))
                && keywordAt(statement, valuesStart + 2, "value")) {
            valuesStart += 3;
        }
        // Tooling 1.0.9 writes the PostgreSQL and H2 seeds as INSERT ... SELECT * FROM (VALUES ...) AS seed
        // WHERE NOT EXISTS (...), so that the script can be run again. Of all INSERT ... SELECT forms only that
        // one is read: every value stays a literal in a VALUES row.
        boolean fromValues = false;
        if (dialect != SqlDialect.MYSQL && keywordAt(statement, valuesStart, "select")) {
            if (!starAt(statement, valuesStart + 1) || !keywordAt(statement, valuesStart + 2, "from")
                    || !symbolAt(statement, valuesStart + 3, "(")) {
                throw new IllegalArgumentException("sys_permission seeds require literal VALUES: an INSERT ... SELECT "
                        + "is read only in the form SELECT * FROM (VALUES ...)");
            }
            valuesStart += 4;
            fromValues = true;
        }
        if (!keywordAt(statement, valuesStart, "values")
                && !(dialect == SqlDialect.MYSQL && keywordAt(statement, valuesStart, "value"))) {
            throw new IllegalArgumentException("sys_permission seeds require literal VALUES");
        }

        int rowStart = valuesStart + 1;
        int end;
        do {
            SqlTuple row = readTuple(statement, rowStart);
            if (row.fields().size() != columns.fields().size()) {
                throw new IllegalArgumentException("sys_permission insert column and value counts differ");
            }
            SqlToken code = codeLiteral(row.fields().get(codeColumn), dialect);
            if (code == null) {
                throw new IllegalArgumentException("The permission_code value must be a supported SQL string literal");
            }
            codes.add(code.text());
            end = row.end();
            rowStart = end + 1;
        } while (symbolAt(statement, end, ","));

        if (fromValues) {
            if (!symbolAt(statement, end, ")")) {
                throw new IllegalArgumentException("Unclosed VALUES list of the sys_permission INSERT ... SELECT");
            }
            if (!supportedSelectTail(statement, end + 1)) {
                throw new IllegalArgumentException("Unsupported clause after sys_permission VALUES");
            }
        } else if (!supportedSuffix(statement, end, dialect)) {
            throw new IllegalArgumentException("Unsupported clause after sys_permission VALUES");
        }
    }

    /** The permission_code value as one string token, or null. MySQL joins adjacent string literals.
     * PostgreSQL newline-separated literal continuations are outside this reader's supported subset. */
    private static SqlToken codeLiteral(List<SqlToken> field, SqlDialect dialect) {
        if (field.size() == 1) {
            SqlToken token = field.getFirst();
            return token.type() == TokenType.STRING || token.type() == TokenType.DOLLAR_STRING ? token : null;
        }
        StringBuilder joined = new StringBuilder();
        for (SqlToken token : field) {
            if (dialect != SqlDialect.MYSQL || token.type() != TokenType.STRING) {
                return null;
            }
            joined.append(token.text());
        }
        return new SqlToken(TokenType.STRING, joined.toString());
    }

    /** Token after [qualifier.]sys_permission for an INSERT or (MySQL) REPLACE that starts at the given
     * token, or -1 when the statement is no such insert or targets another table. */
    private static int permissionTargetEnd(List<SqlToken> tokens, int start, SqlDialect dialect) {
        return sysPermissionEnd(tokens, insertTargetIndex(tokens, start, dialect), dialect);
    }

    /** Table-name token of an INSERT or (MySQL) REPLACE that starts at the given token, or -1. */
    private static int insertTargetIndex(List<SqlToken> tokens, int start, SqlDialect dialect) {
        boolean mysql = dialect == SqlDialect.MYSQL;
        if (!keywordAt(tokens, start, "insert") && !(mysql && keywordAt(tokens, start, "replace"))) {
            return -1;
        }
        int i = start + 1;
        if (mysql) {
            while (i < tokens.size() && tokens.get(i).type() == TokenType.WORD
                    && MYSQL_INSERT_MODIFIERS.contains(tokens.get(i).text().toLowerCase(Locale.ROOT))) {
                i++;
            }
        }
        if (keywordAt(tokens, i, "into")) {
            i++;
        } else if (!mysql) {
            return -1;
        }
        return tableNameIndex(tokens, i);
    }

    /** Token after [qualifier.]sys_permission at the given index, or -1 when the name is another table. */
    private static int sysPermissionEnd(List<SqlToken> tokens, int index, SqlDialect dialect) {
        index = tableNameIndex(tokens, index);
        return index >= 0 && index < tokens.size() && tokens.get(index).identifierNamed("sys_permission", dialect)
                ? index + 1 : -1;
    }

    /** Table-name token after skipping the [qualifier.] parts in front of it. */
    private static int tableNameIndex(List<SqlToken> tokens, int index) {
        if (index < 0) {
            return -1;
        }
        while (index < tokens.size() && tokens.get(index).identifier() && symbolAt(tokens, index + 1, ".")) {
            index += 2;
        }
        return index;
    }

    private static void rejectUnsupportedPostgresCopy(List<SqlToken> tokens) {
        if (symbolAt(tokens, 0, "\\") && keywordAt(tokens, 1, "copy")) {
            throw new IllegalArgumentException("psql \\copy is not supported in seed sources");
        }
        if (!keywordAt(tokens, 0, "copy")) {
            return;
        }
        int table = tableNameIndex(tokens, 1);
        if (table >= tokens.size() || !tokens.get(table).identifier()) {
            return;    // Query form: COPY (SELECT ...) TO ...
        }
        int direction = table + 1;
        if (symbolAt(tokens, direction, "(")) {
            direction = readTuple(tokens, direction).end();
        }
        if (keywordAt(tokens, direction, "from")) {
            if (tokens.get(table).identifierNamed("sys_permission", SqlDialect.POSTGRESQL)) {
                throw new IllegalArgumentException("COPY FROM into sys_permission is not supported: "
                        + "use explicit-column INSERT ... VALUES or a database-backed check");
            }
            if (keywordAt(tokens, direction + 1, "stdin")) {
                throw new IllegalArgumentException("COPY FROM STDIN is not supported in seed sources: "
                        + "keep inline COPY data in a separate file");
            }
        }
    }

    /** Token after the target of another statement that writes rows — MERGE INTO (PostgreSQL 15+, H2) and
     * MySQL LOAD DATA ... INTO TABLE — or -1. Such statements are never read, so they fail as unsupported. */
    private static int otherWriteTargetEnd(List<SqlToken> tokens, int index, SqlDialect dialect) {
        if (keywordAt(tokens, index, "merge") && keywordAt(tokens, index + 1, "into")) {
            return sysPermissionEnd(tokens, keywordAt(tokens, index + 2, "only") ? index + 3 : index + 2, dialect);
        }
        if (dialect == SqlDialect.MYSQL && keywordAt(tokens, index, "load") && keywordAt(tokens, index + 1, "data")) {
            for (int i = index + 2; i < tokens.size(); i++) {
                if (keywordAt(tokens, i, "into") && keywordAt(tokens, i + 1, "table")) {
                    return sysPermissionEnd(tokens, i + 2, dialect);
                }
            }
        }
        return -1;
    }

    private static boolean containsSeedWrite(List<SqlToken> tokens, SqlDialect dialect) {
        boolean routine = dialect == SqlDialect.POSTGRESQL && (keywordAt(tokens, 0, "do")
                || (keywordAt(tokens, 0, "create") && (routineKeyword(tokens, 1)
                || (keywordAt(tokens, 1, "or") && keywordAt(tokens, 2, "replace") && routineKeyword(tokens, 3)))));
        for (int i = 0; i < tokens.size(); i++) {
            // The first inner semicolon can terminate the lexer's current statement in a BEGIN ATOMIC body.
            if (routine && keywordAt(tokens, i, "begin") && keywordAt(tokens, i + 1, "atomic")) {
                return true;
            }
            if (permissionTargetEnd(tokens, i, dialect) >= 0 || otherWriteTargetEnd(tokens, i, dialect) >= 0) {
                return true;
            }
            SqlToken token = tokens.get(i);
            if (token.type() == TokenType.EXECUTABLE_COMMENT
                    || (routine && (token.type() == TokenType.DOLLAR_STRING || token.type() == TokenType.STRING
                    || token.type() == TokenType.ESCAPE_STRING))) {
                SqlLexer embedded = new SqlLexer(token.text(), dialect);
                while (embedded.hasMore()) {
                    if (containsSeedWrite(embedded.nextStatement(), dialect)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean routineKeyword(List<SqlToken> tokens, int index) {
        return keywordAt(tokens, index, "function") || keywordAt(tokens, index, "procedure");
    }

    private static boolean starAt(List<SqlToken> tokens, int index) {
        return index < tokens.size() && tokens.get(index).text().equals("*");
    }

    /** What may follow the VALUES rows of INSERT ... SELECT * FROM (VALUES ...): an optional AS <alias>, then at most
     * one WHERE [NOT] EXISTS (...) guard — the form init-project writes — and nothing else up to the end. */
    private static boolean supportedSelectTail(List<SqlToken> tokens, int i) {
        if (keywordAt(tokens, i, "as")) {
            if (i + 1 >= tokens.size() || !tokens.get(i + 1).identifier()) {
                return false;
            }
            i += 2;
        }
        if (i == tokens.size()) {
            return true;
        }
        if (!keywordAt(tokens, i, "where")) {
            return false;
        }
        i++;
        if (keywordAt(tokens, i, "not")) {
            i++;
        }
        if (!keywordAt(tokens, i, "exists") || !symbolAt(tokens, i + 1, "(")) {
            return false;
        }
        int depth = 0;
        for (; i < tokens.size(); i++) {
            if (symbolAt(tokens, i, "(")) {
                depth++;
            } else if (symbolAt(tokens, i, ")") && --depth == 0) {
                return i + 1 == tokens.size();
            }
        }
        return false;
    }

    private static boolean supportedSuffix(List<SqlToken> tokens, int i, SqlDialect dialect) {
        if (i == tokens.size()) {
            return true;
        }
        if (dialect == SqlDialect.POSTGRESQL) {
            return keywordAt(tokens, i, "returning")
                    || (keywordAt(tokens, i, "on") && keywordAt(tokens, i + 1, "conflict"));
        }
        if (dialect != SqlDialect.MYSQL) {
            return false;
        }
        if (!keywordAt(tokens, i, "on")) {
            if (!keywordAt(tokens, i, "as")) {
                return false;
            }
            i++;
            if (i >= tokens.size() || !tokens.get(i).identifier()) {
                return false;
            }
            i++;
            if (symbolAt(tokens, i, "(")) {
                i = readTuple(tokens, i).end();
            }
            if (i == tokens.size()) {
                return true;    // a row alias without ON DUPLICATE KEY UPDATE
            }
        }
        return keywordAt(tokens, i, "on") && keywordAt(tokens, i + 1, "duplicate")
                && keywordAt(tokens, i + 2, "key") && keywordAt(tokens, i + 3, "update");
    }

    private static SqlTuple readTuple(List<SqlToken> tokens, int offset) {
        if (!symbolAt(tokens, offset, "(")) {
            throw new IllegalArgumentException("Expected a parenthesized sys_permission column list or VALUES row");
        }
        List<List<SqlToken>> fields = new ArrayList<>();
        int start = offset + 1;
        int depth = 0;
        for (int i = start; i < tokens.size(); i++) {
            SqlToken token = tokens.get(i);
            if (depth == 0 && (token.symbol(",") || token.symbol(")"))) {
                if (start == i) {
                    throw new IllegalArgumentException("Empty sys_permission column or value");
                }
                fields.add(tokens.subList(start, i));
                if (token.symbol(")")) {
                    return new SqlTuple(fields, i + 1);
                }
                start = i + 1;
            } else if (token.symbol("(") || token.symbol("[")) {
                depth++;
            } else if (token.symbol(")") || token.symbol("]")) {
                depth--;
            }
        }
        throw new IllegalArgumentException("Unclosed sys_permission column list or VALUES row");
    }

    private static boolean keywordAt(List<SqlToken> tokens, int index, String keyword) {
        return index < tokens.size() && tokens.get(index).keyword(keyword);
    }

    private static boolean symbolAt(List<SqlToken> tokens, int index, String symbol) {
        return index < tokens.size() && tokens.get(index).symbol(symbol);
    }

    /** Lexes statement boundaries, comments, identifiers and literals for the selected seed dialect. */
    private static final class SqlLexer {
        private final String sql;
        private final SqlDialect dialect;
        private int offset;
        private boolean delimiterDirective;

        SqlLexer(String sql, SqlDialect dialect) {
            this.sql = sql;
            this.dialect = dialect;
            this.offset = sql.startsWith("\uFEFF") ? 1 : 0;
        }

        boolean hasMore() {
            return offset < sql.length();
        }

        List<SqlToken> nextStatement() {
            List<SqlToken> tokens = new ArrayList<>();
            delimiterDirective = false;
            while (hasMore()) {
                char c = sql.charAt(offset);
                if (c == ';') {
                    offset++;
                    break;
                }
                if (Character.isWhitespace(c)) {
                    offset++;
                } else if (lineComment()) {
                    while (hasMore() && sql.charAt(offset) != '\n' && sql.charAt(offset) != '\r') {
                        offset++;
                    }
                } else if (startsWith("/*")) {
                    SqlToken comment = blockComment();
                    if (comment != null) {
                        tokens.add(comment);
                    }
                } else {
                    SqlToken token = nextToken();
                    delimiterDirective = tokens.isEmpty() && token.keyword("delimiter");
                    tokens.add(token);
                }
            }
            return tokens;
        }

        private SqlToken nextToken() {
            char c = sql.charAt(offset);
            if (dialect == SqlDialect.POSTGRESQL && (c == 'E' || c == 'e') && sql.startsWith("'", offset + 1)) {
                offset++;
                return quoted('\'', TokenType.ESCAPE_STRING, true);
            }
            if (c == '\'' || c == '"' || c == '`') {
                boolean string = c == '\'' || (c == '"' && dialect == SqlDialect.MYSQL);
                return quoted(c, string ? TokenType.STRING : TokenType.IDENTIFIER,
                        string && dialect == SqlDialect.MYSQL);
            }
            if (c == '$') {
                Matcher tag = DOLLAR_DELIMITER.matcher(sql).region(offset, sql.length());
                if (tag.lookingAt()) {
                    if (dialect == SqlDialect.MYSQL) {
                        throw new IllegalArgumentException(delimiterDirective
                                ? DELIMITER_MESSAGE
                                : "Dollar-quoted SQL requires the PostgreSQL or H2 seed dialect");
                    }
                    int end = sql.indexOf(tag.group(), tag.end());
                    if (end < 0) {
                        throw new IllegalArgumentException("Unclosed dollar-quoted SQL value");
                    }
                    offset = end + tag.group().length();
                    return new SqlToken(TokenType.DOLLAR_STRING, sql.substring(tag.end(), end));
                }
            }
            if (isWord(c)) {
                int start = offset++;
                while (hasMore() && isWord(sql.charAt(offset))) {
                    offset++;
                }
                return new SqlToken(TokenType.WORD, sql.substring(start, offset));
            }
            offset++;
            return new SqlToken(TokenType.SYMBOL, String.valueOf(c));
        }

        private SqlToken quoted(char quote, TokenType type, boolean backslashEscapes) {
            offset++;
            StringBuilder text = new StringBuilder();
            while (hasMore()) {
                char c = sql.charAt(offset++);
                if (c == quote) {
                    if (!hasMore() || sql.charAt(offset) != quote) {
                        return new SqlToken(type, text.toString());
                    }
                    offset++;
                } else if (c == '\\' && backslashEscapes && hasMore()) {
                    c = sql.charAt(offset++);
                    switch (c) {
                        case '0' -> c = '\0';
                        case 'b' -> c = '\b';
                        case 'f' -> c = '\f';
                        case 'n' -> c = '\n';
                        case 'r' -> c = '\r';
                        case 't' -> c = '\t';
                        case 'Z' -> c = 26;
                        case '%', '_' -> {
                            if (dialect == SqlDialect.MYSQL) {
                                text.append('\\');
                            }
                        }
                    }
                }
                text.append(c);
            }
            throw new IllegalArgumentException("Unclosed quoted SQL value or identifier");
        }

        private boolean lineComment() {
            if (dialect == SqlDialect.MYSQL && sql.charAt(offset) == '#') {
                return true;
            }
            return startsWith("--") && (dialect != SqlDialect.MYSQL || offset + 2 == sql.length()
                    || Character.isWhitespace(sql.charAt(offset + 2)) || Character.isISOControl(sql.charAt(offset + 2)));
        }

        private SqlToken blockComment() {
            boolean executable = dialect == SqlDialect.MYSQL && startsWith("/*!");
            int start = offset + (executable ? 3 : 2);
            int depth = 1;
            offset = start;
            while (hasMore()) {
                if (startsWith("*/")) {
                    int end = offset;
                    offset += 2;
                    if (--depth == 0) {
                        return executable ? new SqlToken(TokenType.EXECUTABLE_COMMENT, sql.substring(start, end)) : null;
                    }
                } else if (dialect != SqlDialect.MYSQL && startsWith("/*")) {
                    depth++;
                    offset += 2;
                } else {
                    offset++;
                }
            }
            throw new IllegalArgumentException("Unclosed SQL block comment");
        }

        private boolean startsWith(String token) {
            return sql.startsWith(token, offset);
        }

        private static boolean isWord(char c) {
            return Character.isLetterOrDigit(c) || c == '_' || c == '$';
        }
    }

    /**
     * Whether the logical value is not OR.
     * Reflection yields an enum object from the project's own annotation, so compare the constant
     * name — independent of the enum's package and of how its toString() renders.
     */
    private boolean isNotOr(Object logical) {
        if (logical == null) return true;
        String name = logical instanceof Enum<?> e ? e.name() : logical.toString();
        return !name.substring(name.lastIndexOf('.') + 1).equals("OR");
    }
}
