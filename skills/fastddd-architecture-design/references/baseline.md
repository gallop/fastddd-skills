# Technology baseline (for Phase 1)

> Baseline of this skill: FastDDD Framework 1.1.4 (tag v1.1.4) + Tooling 1.0.9 (tag v1.0.9) — two independent version axes. Their pairing is the entry with `status: current` in the tooling repository's `fastddd-compatibility-matrix.yaml`.
> How the statements below were checked: the table and the POM shape come from projects generated with `init-project` 1.0.9 and their resolved dependency list; what was only read says so. On upgrade, generate a project again and read the framework POMs and the matrix at the new tags before changing anything here.

## Baseline table (write into the design document's "Technology baseline" section)

| Item | Value | Notes |
|---|---|---|
| Java | **21** (build and runtime, hard prerequisite) | generated POM: `java.version` 21, `maven.compiler.release` 21 |
| Maven | **3.9+** | read from the framework README at tag v1.1.4; the generated POM declares no Maven minimum |
| Spring Boot | **3.5.16** | parent of the generated POM: `spring-boot-starter-parent` |
| FastDDD | Framework **1.1.4**, Tooling (`fastddd-maven-plugin`) **1.0.9** | properties `fastddd.version` and `fastddd-tooling.version` in the generated POM; coordinates `io.github.gallop.fastddd`, resolved from Maven Central |
| Database | `mysql`, `postgresql` or `h2` — the value of `init.databaseType` | H2 for development; the driver is a `runtime` dependency of the generated POM |
| Connection pool | HikariCP, as generated | Spring Boot's default pool; the generated POM adds no other |
| Redis | not required | the cache, search and monitor modules run without external middleware (the `fastddd-init` skill's `post-generation.md`); Redis or a search engine is a design decision that adds a client dependency and configuration |

## What the generated POM contains

Checked on a project generated with `init-project` 1.0.9 — RICH, `postgresql`, all five switches on. An ANEMIC project generated the same way differs in one point: no `fast-ddd-application` and no MapStruct; with the switches off, the POM has the core modules, the driver, `spring-boot-starter-jdbc`, Lombok, springdoc, knife4j and the test starter only. The design document lists **additions** to this file; it does not prescribe another POM.

- **Parent**: `spring-boot-starter-parent` 3.5.16. No `dependencyManagement`, no import of `fastddd-bom`.
- **Properties**: `java.version` 21 · `fastddd.version` 1.1.4 · `fastddd-tooling.version` 1.0.9 · `tomcat.version` 10.1.59, `commons-lang3.version` 3.18.0, `jackson-bom.version` 2.21.5 and `log4j2.version` 2.25.5 (four versions raised over Boot 3.5.16's for security reasons) · `springdoc.version` 2.8.17 · `knife4j.version` 4.5.0 · `mapstruct.version` 1.5.5.Final and `lombok-mapstruct-binding.version` 0.2.0 (both for RICH). These are all the version properties the file sets
- **Pinned since Tooling 1.0.9: Jackson and Log4j2.** The two properties resolve Jackson 2.21.5 and Log4j2 2.25.5, the versions the Framework's BOM manages (run: `mvn dependency:list`); a design adds nothing for them. Details in [versions the generated POM pins](../../fastddd-init/references/post-generation.md#versions-the-generated-pom-pins)
- **Dependencies**: `fast-ddd-model`, `fast-ddd-web` and `fast-ddd-crud` always; `fast-ddd-application` and MapStruct for RICH; one artifact per enabled module (`fast-ddd-security-starter`, `fast-ddd-cache`, `fast-ddd-event`, `fast-ddd-search`, `fast-ddd-monitor` — see [module selection](module-selection.md) for which switch adds which), each at `${fastddd.version}`; the database driver with scope `runtime`; `spring-boot-starter-jdbc`, Lombok, springdoc, knife4j, `spring-boot-starter-test`
- **Build**: `fastddd-maven-plugin` at `${fastddd-tooling.version}` and `spring-boot-maven-plugin`

Third-party versions as resolved in that project as generated: Spring Framework 6.2.19 · Tomcat 10.1.59 · MyBatis-Plus 3.5.12 · HikariCP 6.3.3 · PostgreSQL driver 42.7.11 · `mysql-connector-j` 9.7.0 · Jackson 2.21.5 · Log4j2 2.25.5 · Commons Lang 3.18.0 · Hutool 5.8.40 · Lombok 1.18.46 · springdoc 2.8.17 · knife4j 4.5.0 · MapStruct 1.5.5.Final · Micrometer 1.15.12 · Hibernate Validator 8.0.3.Final

## Version governance rules (write into the design document's "Version governance" subsection)

1. **Two version axes.** `fastddd.version` is the Framework runtime, `fastddd-tooling.version` the build-time plugin. The init-project command passes both (`init.fastdddVersion`, `init.fastdddToolingVersion`). Never derive one from the other or write one into the other's place.
2. **`fast-ddd-*` dependencies carry `${fastddd.version}` and nothing else.** No literal version and no second FastDDD version property. The scaffold lists the modules one by one; a design does not add `fast-ddd-starter` on top of them.
3. **Third-party versions come from the Boot parent**, apart from the properties the generated POM sets. A design that needs another version sets the Boot version property next to the existing pins and records the reason, and does not add an import of `fastddd-bom`. Under the Boot parent an import raises what Boot manages through BOM imports of its own — Netty, Jackson, Log4j2 — and not what Boot manages directly; the Framework's `docs/UPGRADE_GUIDE.md` says so, and a run on a project generated with Tooling 1.0.8 agreed: the import gave Jackson 2.21.5 and Log4j2 2.25.5 and changed no other artifact, and left Tomcat at Boot's 10.1.55 and Commons Lang at 3.17.0 once their two pins were removed. With the import in place the properties stop counting: `log4j2.version` set to 2.24.3 beside it, Log4j2 still resolved 2.25.5 (run on the same project: `mvn dependency:list`).
4. **A project without the Boot parent** — its own parent, or none — imports `fastddd-bom` to manage the `fast-ddd-*` versions and then declares those dependencies without versions. The BOM is a public artifact of the Framework at the baseline version.
