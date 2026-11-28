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
 *   1. Change SCAN_BASE_PACKAGE to the project's root package. The test fails fast while the
 *      placeholder is still in place or the package does not exist — a wrong package would find no
 *      endpoint and pass without checking anything.
 *   2. ANNOTATION_CLASS defaults to <base package>.security.RequiresPermission, where the minimal
 *      annotation from the security reference of the fastddd-development skill lives. Point it at the
 *      project's own annotation when it lives elsewhere. The annotation must expose String[] value();
 *      a logical() attribute is optional and is checked only when present. Spring's @PreAuthorize
 *      carries a SpEL string instead and is not read by this template as-is.
 *   3. SEED_FILE_PATTERNS already covers the scaffold's init-data.sql; add patterns when codes are
 *      also seeded by other files (migration scripts, extra seed files)
 *   4. Fill in ALLOWED_AND (a whitelist of deliberate AND usages; empty for most projects)
 *   5. Adjust PERMISSION_CODE_FORMAT when the project's code naming convention differs.
 *      Seeds are read from plain INSERT ... VALUES statements in the common MySQL and PostgreSQL
 *      forms; any other statement that inserts into sys_permission fails the test instead of being
 *      skipped. Adapt the reader if the project seeds permissions another way.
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
     * Locations of seed SQL files (classpath resource patterns). The scaffold seeds sys_permission in
     * init-data.sql; add the project's migration or extra seed files here when they insert permission rows.
     * Only literal permission_code values in explicit-column INSERT ... VALUES statements into
     * sys_permission are read. SQL comments and strings in other columns do not count as seeds.
     */
    private static final String[] SEED_FILE_PATTERNS = {
            "classpath*:init-data.sql",
    };

    /**
     * Whitelist of deliberate multi-value AND usages (an empty set for most projects).
     * Format: "fully.qualified.ClassName" or "fully.qualified.ClassName#methodName".
     */
    private static final Set<String> ALLOWED_AND = Set.of();

    private static final Pattern PERMISSION_CODE_FORMAT =
            Pattern.compile("[a-z][a-z0-9_]*(?::[a-z][a-z0-9_]*){2}");
    private static final String READ_OPERATION = "view";

    // ======== Generic logic below — usually no changes needed ========

    private static final String SQL_IDENTIFIER = "[a-z_][a-z0-9_$]*";
    private static final String QUALIFIER = "(?:" + SQL_IDENTIFIER + "|\"" + SQL_IDENTIFIER
            + "\"|`" + SQL_IDENTIFIER + "`)";
    private static final String INSERT_MODIFIERS = "(?:(?:low_priority|high_priority|delayed|ignore)(?![a-z0-9_$])\\s+)*";
    private static final String SYS_PERMISSION_TARGET = "into\\s+(?:" + QUALIFIER + "\\s*\\.\\s*)?"
            + "(?:sys_permission(?![a-z0-9_$])|\"sys_permission\"|`sys_permission`)(?!\\s*\\.)";
    /** A plain seed insert: the statement starts with INSERT [modifiers] INTO sys_permission. */
    private static final Pattern INSERT_SYS_PERMISSION_HEAD = Pattern.compile(
            "^\\s*insert\\s+" + INSERT_MODIFIERS + SYS_PERMISSION_TARGET, Pattern.CASE_INSENSITIVE);
    /** Any other insert into sys_permission — REPLACE, a WITH prefix, a routine body — must fail, not be skipped. */
    private static final Pattern INSERT_INTO_SYS_PERMISSION = Pattern.compile(
            "(?:insert\\s+" + INSERT_MODIFIERS + "|replace\\s+" + INSERT_MODIFIERS + ")" + SYS_PERMISSION_TARGET,
            Pattern.CASE_INSENSITIVE);
    /** Column list, then VALUES (or MySQL's VALUE) — PostgreSQL's OVERRIDING … VALUE may sit between. */
    private static final Pattern COLUMNS_AND_VALUES = Pattern.compile(
            "\\s*\\(([^()]*)\\)\\s*(?:overriding\\s+(?:system|user)\\s+value\\s+)?values?\\b",
            Pattern.CASE_INSENSITIVE);
    /** What may follow the last row: MySQL's optional row alias (AS new / AS new(col)), then the upsert clause. */
    private static final Pattern INSERT_SUFFIX = Pattern.compile(
            "(?:\\s*(?:as\\s+)?" + QUALIFIER + "(?:\\s*\\([^()]*\\))?\\s+)?"
                    + "on\\s+(?:conflict\\b|duplicate\\s+key\\s+update\\b)|\\s+returning\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern QUOTED_LITERAL_ESCAPE = Pattern.compile("''|\\\\([\\\\'])");

    private record PermOccurrence(String location, String[] codes, Object logical) {}
    private record SqlTuple(List<String> fields, int end) {}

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
        if (occurrences.isEmpty()) {
            System.out.println("[WARN] No " + ANNOTATION_CLASS + " found under " + SCAN_BASE_PACKAGE
                    + " — nothing to check. Expected for a fresh scaffold; if endpoints are annotated,"
                    + " SCAN_BASE_PACKAGE or ANNOTATION_CLASS points at the wrong place.");
        }

        Set<String> usedCodes = usedCodes(occurrences);
        Set<String> seededCodes = scanSeedCodes();

        // Check 1 (hard): used ⊆ seeded
        List<String> unseeded = new ArrayList<>(usedCodes);
        unseeded.removeAll(seededCodes);
        assertThat(unseeded)
                .as("Check 1 failed: the following %d permission code(s) are referenced by annotations but have no "
                        + "sys_permission row. Add them to the seed file(s) %s.", unseeded.size(), List.of(SEED_FILE_PATTERNS))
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
    @DisplayName("Template self-test: extract only permission_code from scaffold-style inserts")
    void seedSqlParsingSelfTest() {
        String sql = """
                -- INSERT INTO sys_permission (permission_code) VALUES ('order:commented:view');
                /* INSERT INTO sys_permission (permission_code) VALUES ('order:blocked:view'); */
                INSERT IGNORE /* inline comment */ INTO `app`.`sys_permission`
                  (remark, `permission_code`, create_time) VALUES
                    ('order:item:cancel', 'order:item:view', COALESCE(NULL, CURRENT_TIMESTAMP)),
                    ('semi; colon -- it''s quoted', 'order:item:create', CURRENT_TIMESTAMP)
                  ON DUPLICATE KEY UPDATE remark = 'order:item:delete';
                INSERT INTO sys_role_permission (role_id, permission_id) VALUES (1, 2);
                INSERT INTO public."sys_permission" ("permission_code")
                VALUES ('Order:Report:Export') ON CONFLICT DO NOTHING;
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:read')
                """;
        assertThat(seedCodesIn(sql)).containsExactlyInAnyOrder(
                "order:item:view", "order:item:create", "Order:Report:Export", "order:item:read");
    }

    @Test
    @DisplayName("Template self-test: dialect variants of plain seed inserts are read")
    void seedSqlDialectFormsSelfTest() {
        assertThat(seedCodesIn("""
                INSERT LOW_PRIORITY INTO sys_permission (permission_code) VALUE ('order:low:view');
                INSERT HIGH_PRIORITY IGNORE INTO sys_permission (permission_code) VALUES ('order:high:view');
                INSERT DELAYED INTO sys_permission (`permission_code`) VALUES ('order:delayed:view');
                INSERT INTO sys_permission (permission_code) OVERRIDING SYSTEM VALUE VALUES ('order:system:view');
                INSERT INTO sys_permission (permission_code) OVERRIDING USER VALUE VALUES ('order:user:view');
                INSERT INTO sys_permission (permission_code, remark) VALUES ('order:alias:view', 'n') AS new ON DUPLICATE KEY UPDATE remark = new.remark;
                INSERT INTO sys_permission (permission_code, remark) VALUES ('order:alias2:view', 'n') AS new(remark) ON DUPLICATE KEY UPDATE remark = new.remark;
                INSERT INTO sys_permission (permission_code, remark) VALUES ('order:alias3:view', 'n') new ON DUPLICATE KEY UPDATE remark = 'x';
                """)).containsExactlyInAnyOrder("order:low:view", "order:high:view", "order:delayed:view",
                "order:system:view", "order:user:view", "order:alias:view", "order:alias2:view",
                "order:alias3:view");
    }

    @Test
    @DisplayName("Template self-test: an unreadable form of a sys_permission insert fails instead of being skipped")
    void unsupportedSeedInsertFormSelfTest() {
        for (String unsupported : List.of(
                "REPLACE INTO sys_permission (permission_code) VALUES ('order:replace:view');",
                "REPLACE INTO `shop`.`sys_permission` (`permission_code`) VALUES ('order:replace:view');",
                "WITH s AS (SELECT 1) INSERT INTO sys_permission (permission_code) VALUES ('order:cte:view');",
                "DO $$ BEGIN INSERT INTO sys_permission (permission_code) VALUES ('order:fn:view'); END $$;",
                "CREATE FUNCTION seed_permission() RETURNS void AS $$\n"
                        + "BEGIN INSERT INTO sys_permission (permission_code) VALUES ('order:fn:view'); END $$ LANGUAGE plpgsql;")) {
            assertThatThrownBy(() -> seedCodesIn(unsupported))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Unsupported form of a sys_permission seed insert");
        }
        // Other tables, string values and reads of sys_permission are not seed inserts
        assertThat(seedCodesIn("""
                INSERT INTO sys_permission_log (permission_code) VALUES ('order:log:view');
                INSERT INTO audit.sys_log (a) VALUES ('REPLACE INTO sys_permission (permission_code) VALUES (''order:ghost:view'')');
                INSERT INTO sys_role_permission (role_id, permission_id)
                  SELECT r.id, p.id FROM sys_role r JOIN sys_permission p ON p.permission_code = 'order:select:view';
                UPDATE sys_permission SET remark = 'x' WHERE permission_code = 'order:update:view';
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                """)).containsExactly("order:item:view");
    }

    @Test
    @DisplayName("Template self-test: block comments nest, so commented-out seeds never count")
    void nestedCommentSelfTest() {
        assertThat(seedCodesIn("""
                /* old /* note */ INSERT INTO sys_permission (permission_code) VALUES ('order:ghost:view'); */
                /* 1 /* 2 /* 3 */ x */ INSERT INTO sys_permission (permission_code) VALUES ('order:ghost3:view'); */
                /* a /* b */ still commented */ INSERT INTO sys_permission (permission_code) VALUES ('order:deep:view');
                INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');
                """)).containsExactlyInAnyOrder("order:deep:view", "order:item:view");
    }

    @Test
    @DisplayName("Template self-test: PostgreSQL standard strings and MySQL escapes both parse")
    void seedSqlBackslashSelfTest() {
        String insert = "INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');\n";
        assertThat(seedCodesIn("INSERT INTO sys_menu (menu_name) VALUES ('C:\\');\n" + insert))
                .containsExactly("order:item:view");
        assertThat(seedCodesIn("INSERT INTO sys_menu (menu_name) VALUES ('it\\'s');\n" + insert))
                .containsExactly("order:item:view");
    }

    @Test
    @DisplayName("Template self-test: a leading byte-order mark does not hide the first seed")
    void byteOrderMarkSelfTest() {
        String bom = String.valueOf((char) 0xFEFF);
        assertThat(seedCodesIn(bom + "INSERT INTO sys_permission (permission_code) VALUES ('order:item:view');"))
                .containsExactly("order:item:view");
    }

    @Test
    @DisplayName("Template self-test: parse errors name the statement and quote it")
    void seedSqlErrorContextSelfTest() {
        assertThatThrownBy(() -> seedCodesIn("""
                CREATE TABLE a (x INT);

                -- permission seeds
                INSERT INTO sys_permission (permission_code, remark)
                  VALUES ('order:item:view');
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("seed SQL statement 2: sys_permission insert column and value counts differ")
                .hasMessageContaining(
                        "near: INSERT INTO sys_permission (permission_code, remark) VALUES ('order:item:view')");
        assertThatThrownBy(() -> seedCodesIn("INSERT INTO sys_permission (permission_code) VALUES (CONCAT('order:item:view', '"
                + "x".repeat(120) + "'));"))
                .hasMessageContaining("...")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("x".repeat(60)));
        assertThatThrownBy(() -> seedCodesIn(
                "# it's disabled\nINSERT INTO sys_permission (permission_code) VALUES ('order:item:view');"))
                .hasMessageContaining("Unclosed quoted")
                .hasMessageContaining("near: # it's disabled INSERT INTO sys_permission");
    }

    @Test
    @DisplayName("Template self-test: unsupported SQL seed forms fail explicitly")
    void unsupportedSeedSqlSelfTest() {
        assertThatThrownBy(() -> seedCodesIn("INSERT INTO sys_permission VALUES ('order:item:view');"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("explicit column list");
        assertThatThrownBy(() -> seedCodesIn("INSERT INTO sys_permission (permission_code) SELECT code FROM staging;"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("literal VALUES");
        assertThatThrownBy(() -> seedCodesIn(
                "INSERT INTO sys_permission (permission_code, remark) VALUES (concat('order:', 'item:view'), 'note');"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("string literal");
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

    /** Reflectively scans the permission annotation on all Controllers under SCAN_BASE_PACKAGE. */
    private List<PermOccurrence> scanAnnotations() throws Exception {
        requireBasePackage();
        Class<? extends Annotation> annotation = loadAnnotationClass();
        Method logicalAttribute = logicalAttribute();

        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        List<PermOccurrence> result = new ArrayList<>();
        for (var bd : scanner.findCandidateComponents(SCAN_BASE_PACKAGE)) {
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
        return result;
    }

    /**
     * Fails while SCAN_BASE_PACKAGE is still the placeholder or names a package that does not exist:
     * the scan would then find no endpoint, and every check would pass without checking anything.
     */
    private static void requireBasePackage() throws Exception {
        String path = SCAN_BASE_PACKAGE.replace('.', '/');
        boolean exists = Thread.currentThread().getContextClassLoader().getResources(path).hasMoreElements()
                || ClassLoader.getSystemResources(path).hasMoreElements();
        assertThat(exists)
                .as("SCAN_BASE_PACKAGE '%s' does not exist on the classpath — set it to the project's base package. "
                        + "With a wrong package this test finds no endpoint and would pass without checking anything.",
                        SCAN_BASE_PACKAGE)
                .isTrue();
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

    /** Extracts all permission codes from the INSERT INTO sys_permission statements of the seed SQL files. */
    private Set<String> scanSeedCodes() throws Exception {
        Set<String> result = new TreeSet<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        for (String pattern : SEED_FILE_PATTERNS) {
            Resource[] resources = resolver.getResources(pattern);
            for (Resource r : resources) {
                try (var input = r.getInputStream()) {
                    result.addAll(seedCodesIn(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                } catch (IllegalArgumentException e) {
                    throw new IllegalStateException("Cannot read permission seeds from " + r.getDescription()
                            + ": " + e.getMessage(), e);
                }
            }
        }
        if (result.isEmpty()) {
            // Guard against a vacuous pass: with no seeds found, Check 1 would never fail
            throw new IllegalStateException("No seeded permission codes found under " + List.of(SEED_FILE_PATTERNS)
                    + " — check SEED_FILE_PATTERNS and the project's seed format");
        }
        return result;
    }

    /**
     * Seeded codes of one seed file. The text is first read with MySQL quoting rules (a backslash
     * escapes a quote); when that leaves a string unterminated it is read again with PostgreSQL's
     * standard rules (backslashes are literal).
     */
    static Set<String> seedCodesIn(String sql) {
        if (!sql.isEmpty() && sql.charAt(0) == (char) 0xFEFF) {
            sql = sql.substring(1);   // UTF-8 byte-order mark
        }
        List<String> statements;
        try {
            statements = sqlStatements(sql, true);
        } catch (IllegalArgumentException unterminated) {
            try {
                return readSeedCodes(sqlStatements(sql, false), false);
            } catch (IllegalArgumentException stillUnterminated) {
                throw unterminated;
            }
        }
        return readSeedCodes(statements, true);
    }

    private static Set<String> readSeedCodes(List<String> statements, boolean backslashEscapes) {
        Set<String> codes = new TreeSet<>();
        for (int i = 0; i < statements.size(); i++) {
            String statement = statements.get(i);
            try {
                readSeedInsert(statement, codes, backslashEscapes);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("seed SQL statement " + (i + 1) + ": " + e.getMessage()
                        + "; near: " + snippet(statement), e);
            }
        }
        return codes;
    }

    /** One line of at most 80 characters: whitespace collapsed, longer text cut with an ellipsis. */
    private static String snippet(String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        return line.length() <= 80 ? line : line.substring(0, 79) + "...";
    }

    /** Reads the sys_permission seed insert that {@code insert} is; any other statement is left alone. */
    private static void readSeedInsert(String insert, Set<String> codes, boolean backslashEscapes) {
        Matcher head = INSERT_SYS_PERMISSION_HEAD.matcher(insert);
        if (!head.lookingAt()) {
            if (INSERT_INTO_SYS_PERMISSION.matcher(unquoted(insert, backslashEscapes)).find()) {
                throw new IllegalArgumentException("Unsupported form of a sys_permission seed insert: only plain "
                        + "INSERT ... VALUES statements are read; keep each seed insert a statement of its own");
            }
            return;
        }
        Matcher values = COLUMNS_AND_VALUES.matcher(insert).region(head.end(), insert.length());
        if (!values.lookingAt()) {
            throw new IllegalArgumentException("sys_permission seeds require an explicit column list and literal VALUES");
        }
        String[] columns = values.group(1).split(",", -1);
        int codeIndex = -1;
        for (int i = 0; i < columns.length; i++) {
            String column = columns[i].strip();
            if (column.equalsIgnoreCase("permission_code") || column.equalsIgnoreCase("\"permission_code\"")
                    || column.equalsIgnoreCase("`permission_code`")) {
                codeIndex = i;
                break;
            }
        }
        if (codeIndex < 0) {
            throw new IllegalArgumentException("sys_permission insert is missing the permission_code column");
        }
        int offset = skipWhitespace(insert, values.end());
        while (true) {
            SqlTuple tuple = readTuple(insert, offset, backslashEscapes);
            if (tuple.fields().size() != columns.length) {
                throw new IllegalArgumentException("sys_permission insert column and value counts differ");
            }
            codes.add(permissionCodeLiteral(tuple.fields().get(codeIndex), backslashEscapes));
            offset = skipWhitespace(insert, tuple.end());
            if (offset == insert.length()
                    || INSERT_SUFFIX.matcher(insert).region(offset, insert.length()).lookingAt()) {
                break;
            }
            if (insert.charAt(offset) != ',') {
                throw new IllegalArgumentException("Unsupported clause after sys_permission VALUES");
            }
            offset = skipWhitespace(insert, offset + 1);
        }
    }

    private static SqlTuple readTuple(String sql, int offset, boolean backslashEscapes) {
        if (offset >= sql.length() || sql.charAt(offset) != '(') {
            throw new IllegalArgumentException("Expected a parenthesized sys_permission VALUES row");
        }
        List<String> fields = new ArrayList<>();
        int fieldStart = offset + 1;
        int depth = 0;
        for (int i = fieldStart; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (isQuote(c)) {
                i = quotedEnd(sql, i, backslashEscapes) - 1;
            } else if (depth == 0 && (c == ',' || c == ')')) {
                fields.add(sql.substring(fieldStart, i).strip());
                if (c == ')') {
                    return new SqlTuple(fields, i + 1);
                }
                fieldStart = i + 1;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
        }
        throw new IllegalArgumentException("Unclosed sys_permission VALUES row");
    }

    private static String permissionCodeLiteral(String field, boolean backslashEscapes) {
        if (field.isEmpty() || field.charAt(0) != '\'' || quotedEnd(field, 0, backslashEscapes) != field.length()) {
            throw new IllegalArgumentException("The permission_code value must be a single SQL string literal");
        }
        String body = field.substring(1, field.length() - 1);
        return backslashEscapes
                ? QUOTED_LITERAL_ESCAPE.matcher(body)
                        .replaceAll(match -> Matcher.quoteReplacement(match.group(1) == null ? "'" : match.group(1)))
                : body.replace("''", "'");
    }

    /** The statement with every string literal replaced by a blank; quoted identifiers stay, so table names remain visible. */
    private static String unquoted(String sql, boolean backslashEscapes) {
        StringBuilder out = new StringBuilder(sql.length());
        for (int i = 0; i < sql.length(); ) {
            char c = sql.charAt(i);
            if (c == '\'') {
                int end = quotedEnd(sql, i, backslashEscapes);
                out.append(' ');
                i = end;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static int skipWhitespace(String sql, int index) {
        while (index < sql.length() && Character.isWhitespace(sql.charAt(index))) {
            index++;
        }
        return index;
    }

    private static boolean isQuote(char c) {
        return c == '\'' || c == '"' || c == '`';
    }

    private static int quotedEnd(String sql, int offset, boolean backslashEscapes) {
        char quote = sql.charAt(offset);
        for (int i = offset + 1; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (backslashEscapes && c == '\\' && quote == '\'') {
                i++;
            } else if (c == quote) {
                if (i + 1 == sql.length() || sql.charAt(i + 1) != quote) {
                    return i + 1;
                }
                i++;
            }
        }
        throw new IllegalArgumentException("Unclosed quoted SQL value or identifier");
    }

    /** Split scaffold-style seed SQL, preserving quoted values and identifiers and stripping comments. */
    private static List<String> sqlStatements(String sql, boolean backslashEscapes) {
        List<String> statements = new ArrayList<>();
        StringBuilder statement = new StringBuilder();
        boolean inLineComment = false;
        int blockCommentDepth = 0;   // block comments nest (PostgreSQL rules)
        int statementStart = 0;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (inLineComment) {
                if (c == '\n' || c == '\r') {
                    inLineComment = false;
                }
            } else if (blockCommentDepth > 0) {
                if (c == '*' && next == '/') {
                    blockCommentDepth--;
                    i++;
                } else if (c == '/' && next == '*') {
                    blockCommentDepth++;
                    i++;
                }
            } else if (isQuote(c)) {
                int end;
                try {
                    end = quotedEnd(sql, i, backslashEscapes);
                } catch (IllegalArgumentException e) {
                    int close = sql.indexOf(';', i);
                    throw new IllegalArgumentException("Unclosed quoted SQL value or identifier in seed SQL statement "
                            + (statements.size() + 1) + "; near: " + snippet(sql.substring(statementStart,
                            Math.min(close < 0 ? sql.length() : close, statementStart + 400))), e);
                }
                statement.append(sql, i, end);
                i = end - 1;
            } else if (c == '-' && next == '-') {
                inLineComment = true;
                statement.append(' ');
                i++;
            } else if (c == '/' && next == '*') {
                blockCommentDepth = 1;
                statement.append(' ');
                i++;
            } else if (c == ';') {
                statements.add(statement.toString());
                statement.setLength(0);
                statementStart = i + 1;
            } else {
                statement.append(c);
            }
        }
        statements.add(statement.toString());   // last statement without a trailing ';'
        return statements;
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
