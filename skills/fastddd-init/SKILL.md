---
name: fastddd-init
description: 初始化或生成新的 FastDDD 项目，给出 Maven 命令，处理从已有数据库表启动及脚手架的首次启动问题（数据源、JWT、Swagger）。Use to scaffold a new FastDDD project, plan the init-project command, start from existing tables, or troubleshoot first startup and API docs in a generated scaffold.
license: Apache-2.0
---

# FastDDD Project Initialization

Answer in the user's language. This skill handles scaffold creation and first startup. Use `fastddd-development` for business implementation and review in an existing FastDDD project.

## Choose the operation

- **Command or plan** — when asked how to initialize, what to configure, or for a command, provide the exact shell-specific command and only the follow-up steps the request needs: the operations it names and what its features need to start and log in. Name anything else, such as a response-wrapping or event-delivery check, in one line and give it in full when the user asks for it. For Tooling 1.0.8 also name in one line that the generated POM leaves Jackson and Log4j2 at Boot's versions ([versions the generated POM pins](references/post-generation.md#versions-the-generated-pom-pins)).
- **Generate** — when asked to create the project, use the selected workspace directory, run the scaffold command if tools are available, inspect the generated POM and layout, and compile it. Report the generated location and what was verified. If the target already exists, inspect it and use a separate target or continue with the existing project as appropriate. Preserve existing files.
- **Existing tables** — scaffold in a new target directory and inspect the schema using read-only access if available. Choose manual per-context adaptation or schema-based generation per aggregate. Use the [database workflow](references/database-setup.md) before proposing or executing any database write.
- **First startup or API docs** — start by inspecting the existing project, version, active profile and settings. Route to the relevant reference. Regeneration is only for requests to create a new scaffold.

## Version baseline

| Axis | Verified version |
|---|---|
| Framework | `io.github.gallop.fastddd:*:1.1.4` |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8` |
| Platform | JDK 21, Spring Boot 3.5.16, Maven 3.9+ |

Resolve artifacts via Maven Central, an approved mirror, or a prewarmed local repository. Use the Tooling version in the Maven plugin coordinates and `init.fastdddToolingVersion`. Use the Framework version in `init.fastdddVersion` and the generated `fastddd.version`. Java packages remain `com.gallop.fastddd.*`. For an existing project, read its POM and use its versions when diagnosing behavior.

Plugin 1.0.8 prints `目标 Framework 版本 <version> 未在兼容矩阵登记，生成项目可能引用未经验证的依赖组合` only for a Framework version registered nowhere; the pinned command in step 3 prints no version warning. When a run asks for another version, read the generated `pom.xml` before deciding whether a version change is needed.

## Generate and hand off

1. For execution, check `java -version` and `mvn -v`. Maven must actually use JDK 21. Use the repository available in the environment. If artifact resolution fails, choose the matching [network or offline path](references/post-generation.md#faq).
2. Record the requested `groupId`, `artifactId`, Java base package, output directory, model, contexts, database and modules before constructing the command. Use defaults or inference for unspecified values. ANEMIC is the default for straightforward CRUD. Use RICH for invariant-heavy domains and lowercase snake_case for starter contexts. The scaffold defaults to Chinese. Add `-Dinit.language=en` when the user writes in a language other than Chinese or asks for an English scaffold.
3. Carry explicit values into the matching Maven flags, including separate `init.groupId`, `init.artifactId` and `init.package` flags for supplied coordinates and package. Compare the command against the request before executing it or handing it off. Apply the [parameter list and shell examples](references/scaffold.md#commands) to the current request. Start from this pinned command with PowerShell-safe quoting.

   ```text
   mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8:init-project "-Dinit.fastdddVersion=1.1.4" "-Dinit.fastdddToolingVersion=1.0.8"
   ```

4. After generation, [verify the scaffold against the request](references/scaffold.md#verify-the-generated-project) before adding capabilities. Correct mismatches in files created for this request or regenerate in a fresh directory, then recheck. Report any unresolved mismatch and preserve existing project files.
5. Apply the database and capability steps required by the request. For local username/password login, pass `init.enableSecurity=true` when generating, then apply the [local RBAC workflow](../fastddd-development/references/local-rbac-login.md) and run its focused test, which also compiles the application. For a scaffold without requested login, run `mvn compile` and report any remaining Security prerequisites when the module is enabled. Run separate startup, API documentation or event checks when the requested outcome requires them.
6. Report the generated directory, verified `groupId`, `artifactId`, Java base package, Framework/Tooling versions, layout, contexts/tables, active profile, modules and actual build or test results. For existing-table generation, record the observed layout since codegen can produce flat CQRS packages. Keep one shape per aggregate. With Tooling 1.0.8, say in one line that Jackson and Log4j2 are at Boot's versions and name the two properties that raise them ([versions the generated POM pins](references/post-generation.md#versions-the-generated-pom-pins)); add them when the user asks.

## References

- [Scaffold commands, flags and generated files](references/scaffold.md) — shell syntax, model and module choices, naming and output layout.
- [Database setup and schema-based generation](references/database-setup.md) — new, existing and partially initialized databases, dialect corrections, read-only `generate-code` and `generate-doc`.
- [Optional capabilities, startup and troubleshooting](references/post-generation.md) — JWT login, events, response wrapping, the versions the generated POM pins, version and dependency failures.
- [API documentation](references/api-documentation.md) — the Swagger UI and knife4j addresses, turning them off, and the startup failure when one switch is written with two disagreeing values.
