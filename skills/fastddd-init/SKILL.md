---
name: fastddd-init
description: 初始化或生成新的 FastDDD 项目，给出 Maven 命令，处理从已有数据库表启动及脚手架的首次启动问题（数据源、JWT、Swagger）。Use to scaffold a new FastDDD project, plan the init-project command, start from existing tables, or troubleshoot first startup and API docs in a generated scaffold.
license: Apache-2.0
---

# FastDDD Project Initialization

Answer in the user's language. This skill handles scaffold creation and first startup. Use `fastddd-development` for business implementation and review in an existing FastDDD project.

## Choose the operation

- **Command or plan** — when asked how to initialize, what to configure, or for a command, provide the exact shell-specific command and only the follow-up steps the request needs: the operations it names and what its features need to start and log in. Name anything else, such as the API documentation changes, in one line and give it in full when the user asks for it.
- **Generate** — when asked to create the project, use the selected workspace directory, run the scaffold command if tools are available, inspect the generated POM and layout, and compile it. Report the generated location and what was verified. If the target already exists, inspect it and use a separate target or continue with the existing project as appropriate. Preserve existing files.
- **Existing tables** — scaffold in a new target directory and inspect the schema using read-only access if available. Choose manual per-context adaptation or schema-based generation per aggregate. Use the [database workflow](references/database-setup.md) before proposing or executing any database write.
- **First startup or API docs** — start by inspecting the existing project, version, active profile and settings. Route to the relevant reference. Regeneration is only for requests to create a new scaffold.

## Version baseline

| Axis | Verified version |
|---|---|
| Framework | `io.github.gallop.fastddd:*:1.1.3` |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7` |
| Platform | JDK 21, Spring Boot 3.5.16, Maven 3.9+ |

Resolve artifacts via Maven Central, an approved mirror, or a prewarmed local repository. Use the Tooling version in the Maven plugin coordinates and `init.fastdddToolingVersion`. Use the Framework version in `init.fastdddVersion` and the generated `fastddd.version`. Java packages remain `com.gallop.fastddd.*`. For an existing project, read its POM and use its versions when diagnosing behavior.

Version 1.0.7 can warn that 1.1.3 is absent from the bundled compatibility matrix even when the generated POM uses it correctly. Inspect the POM before deciding whether a version change is needed.

## Generate and hand off

1. For execution, check `java -version` and `mvn -v`. Maven must actually use JDK 21. Use the repository available in the environment. If artifact resolution fails, choose the matching [network or offline path](references/post-generation.md#faq).
2. Confirm or infer project coordinates, base package and output directory. ANEMIC fits straightforward CRUD and is the plugin default. Use RICH for invariant-heavy domains and name any requested starter contexts in lowercase snake_case. Select the database and requested optional modules. The scaffold defaults to Chinese. Add `-Dinit.language=en` when the user writes in a language other than Chinese or asks for an English scaffold.
3. Build the command with the [parameter list and shell examples](references/scaffold.md#commands). This is the default pinned command, with PowerShell-safe quoting:

   ```text
   mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:init-project "-Dinit.fastdddVersion=1.1.3" "-Dinit.fastdddToolingVersion=1.0.7"
   ```

4. For actual generation, check the generated layout and run `mvn compile` from the project directory. Compilation confirms the scaffold builds. Startup, login, API docs and event delivery are separate checks; the API documentation changes are given in full only when the request asks for the documentation. Apply only the database and capability steps needed for the user's outcome and authorized target.
   - When the request includes working local username/password login, enable Security and apply the [tested local RBAC template and smoke test](../fastddd-development/references/local-rbac-login.md) after generation. When the request only enables the module, use the generated SPI skeleton and report the remaining login prerequisites.
5. Record the actual Framework/Tooling versions, ANEMIC or RICH layout, base package, contexts/tables, active profile, enabled modules and any pending smoke checks for `fastddd-development`. Existing-table generation can produce flat CQRS packages, while `init-project` RICH uses four layers per context. Keep one shape per aggregate.

## References

- [Scaffold commands, flags and generated files](references/scaffold.md) — shell syntax, model and module choices, naming and output layout.
- [Database setup and schema-based generation](references/database-setup.md) — new, existing and partially initialized databases, dialect corrections, read-only `generate-code` and `generate-doc`.
- [Optional capabilities, startup and troubleshooting](references/post-generation.md) — JWT login, events, response wrapping, version and dependency failures.
- [API documentation corrections](references/api-documentation.md) — Swagger UI and knife4j in generated projects on the verified baseline.
