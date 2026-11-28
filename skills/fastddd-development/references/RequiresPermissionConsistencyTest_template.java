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
 *   5. Adjust PERM_CODE_PATTERN when the project's code naming convention differs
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
 * A third test method exercises the template's own seed-SQL parsing; it is safe to delete.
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
 * Role grants (sys_role_permission) are not covered — smoke-test them on a dev database.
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
     * Only INSERT INTO sys_permission statements are read, with SQL comments stripped — a commented-out
     * INSERT does not count as seeded.
     */
    private static final String[] SEED_FILE_PATTERNS = {
            "classpath*:init-data.sql",
    };

    /**
     * Whitelist of deliberate multi-value AND usages (an empty set for most projects).
     * Format: "fully.qualified.ClassName" or "fully.qualified.ClassName#methodName".
     */
    private static final Set<String> ALLOWED_AND = Set.of();

    /**
     * Regex for a permission code as a quoted SQL string literal. By default matches identifiers with
     * one or more ':'-separated segments (e.g. 'system:user:view'), case-insensitively.
     * Adjust to the project's code naming convention.
     */
    private static final Pattern PERM_CODE_PATTERN =
            Pattern.compile("'([a-z][a-z0-9_-]*(?::[a-z0-9_-]+)+)'", Pattern.CASE_INSENSITIVE);

    /** Start of an INSERT INTO sys_permission statement (INSERT IGNORE INTO … on MySQL included). */
    private static final Pattern INSERT_SYS_PERMISSION_HEAD =
            Pattern.compile("^\\s*insert\\s+(?:ignore\\s+)?into\\s+sys_permission\\b", Pattern.CASE_INSENSITIVE);

    /** Convention: a code has module:resource:operation, and read codes end with the operation "view". */
    private static final int CODE_SEGMENTS = 3;
    private static final String READ_OPERATION = "view";

    // ======== Generic logic below — usually no changes needed ========

    private record PermOccurrence(String location, String[] codes, Object logical) {}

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
            String[] segments = code.split(":");
            boolean readCode = READ_OPERATION.equals(segments[segments.length - 1]);
            if (segments.length != CODE_SEGMENTS) {
                namingProblems.add(code + " -> expected " + CODE_SEGMENTS + " ':'-separated segments");
                continue;
            }
            String readSibling = segments[0] + ":" + segments[1] + ":" + READ_OPERATION;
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
    @DisplayName("Template self-test: seed SQL parsing")
    void seedSqlParsingSelfTest() {
        String sql = """
                -- INSERT INTO sys_permission (permission_code) VALUES ('order:commented:view');
                /* INSERT INTO sys_permission (permission_code) VALUES ('order:blocked:view'); */
                INSERT IGNORE INTO sys_permission (permission_code, remark)
                VALUES ('order:view:view', 'semi; colon -- not a comment'), ('order:order:create', 'it''s quoted');
                INSERT INTO sys_role_permission (role_id, permission_id) VALUES (1, 2);
                INSERT INTO sys_permission (permission_code) VALUES ('Order:Report:Export');
                """;
        Set<String> codes = new TreeSet<>();
        for (String insert : sysPermissionInserts(sql)) {
            Matcher codeMatcher = PERM_CODE_PATTERN.matcher(insert);
            while (codeMatcher.find()) {
                codes.add(codeMatcher.group(1));
            }
        }
        // commented-out inserts ignored, ';' and '--' inside literals kept, other tables ignored, case-insensitive
        assertThat(codes).containsExactlyInAnyOrder("order:view:view", "order:order:create", "Order:Report:Export");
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
                String text = new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                for (String insert : sysPermissionInserts(text)) {
                    Matcher codeMatcher = PERM_CODE_PATTERN.matcher(insert);
                    while (codeMatcher.find()) {
                        result.add(codeMatcher.group(1));
                    }
                }
            }
        }
        if (result.isEmpty()) {
            // Guard against a vacuous pass: with no seeds found, Check 1 would never fail
            throw new IllegalStateException("No seeded permission codes found under " + List.of(SEED_FILE_PATTERNS)
                    + " — fix SEED_FILE_PATTERNS / PERM_CODE_PATTERN");
        }
        return result;
    }

    /**
     * Splits seed SQL into statements and returns those that insert into sys_permission.
     * SQL comments (-- and slash-star) are removed first, and a ';' inside a string literal does not
     * end the statement; '' and a backslash escape stand for a quote inside a literal.
     */
    static List<String> sysPermissionInserts(String sql) {
        List<String> statements = new ArrayList<>();
        StringBuilder statement = new StringBuilder();
        boolean inString = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                }
            } else if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false;
                    i++;
                }
            } else if (inString) {
                statement.append(c);
                if (c == '\\' && next != '\0') {
                    statement.append(next);
                    i++;
                } else if (c == '\'') {
                    if (next == '\'') {
                        statement.append(next);
                        i++;
                    } else {
                        inString = false;
                    }
                }
            } else if (c == '-' && next == '-') {
                inLineComment = true;
                i++;
            } else if (c == '/' && next == '*') {
                inBlockComment = true;
                i++;
            } else if (c == ';') {
                addIfSysPermissionInsert(statements, statement);
                statement.setLength(0);
            } else {
                statement.append(c);
                if (c == '\'') {
                    inString = true;
                }
            }
        }
        addIfSysPermissionInsert(statements, statement);   // last statement without a trailing ';'
        return statements;
    }

    private static void addIfSysPermissionInsert(List<String> statements, StringBuilder statement) {
        if (INSERT_SYS_PERMISSION_HEAD.matcher(statement).find()) {
            statements.add(statement.toString());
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
