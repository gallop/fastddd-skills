# Changelog

**English** | [简体中文](CHANGELOG.zh-CN.md)

This file records all notable changes to the `fastddd` plugin, following the [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) format; versioning follows [Semantic Versioning](https://semver.org/).

---

## [Unreleased]

### Changed
- **`post-generation.md` of `fastddd-init`.** Two passages that applied only to projects generated with Tooling 1.0.8 or earlier are removed: the paragraph on adding the two version properties by hand, and the FAQ entry on `init-data.sql` failing on PostgreSQL or on a second run. The sentence that `log4j-bom.version` has no effect under the Boot parent stays, in the paragraph on another version.

## [0.3.1] - 2026-12-16

The baseline moves to Tooling 1.0.9; Framework stays at 1.1.4. Tooling 1.0.9 changes what `init-project` generates and how `generate-code` and `generate-doc` read tables, so the three skills' statements were checked on it again. What was run, and what was not, is in the README's [version baseline](README.md#version-baseline) section.

### Changed
- **Version baseline.** Every version, plugin coordinate, eval case and README table entry names Tooling 1.0.9.
- **`init-data.sql` runs as generated.** The dialect corrections of the database guide are gone: the script is written per database and can be run again on MySQL, PostgreSQL and H2. It creates one sample business table per context, and an H2 project applies it at startup under the `dev` profile — a RICH one together with the new `schema.sql` — so business endpoints work once the tables exist. The login reference's `application-dev.yml` snippet adds only the account file.
- **One change stays on PostgreSQL.** The generated script still declares `sys_audit_log.success` as `SMALLINT` while the framework writes a boolean; audit rows are stored after it is made `BOOLEAN DEFAULT TRUE`.
- **Versions in a generated POM.** The POM generated with Tooling 1.0.9 pins Jackson 2.21.5 and Log4j2 2.25.5 itself, so the note of 0.3.0 is replaced and a design no longer adds the two properties.
- **Three inputs fail the build.** `init.idStrategy` outside `AUTO`, `ASSIGN_ID`, `INPUT`, `NONE`, a startup class named like a class a context generates, and two context names that differ only in case stop `init-project` before anything is generated. The skills state the messages instead of the behaviour they used to cause.
- **Controller path of a name ending in `s`.** `after_sales` maps to `/api/afterSales`; the scaffold reference states the rule.
- **`generate-code` and `generate-doc` read one database.** On MySQL the database named in the JDBC URL is read and `nullCatalogMeansCurrent=true` is no longer needed; a URL without a database name is not restricted. System tables are recognised by location, so `sys_user` and the like are documented, and `fastdoc.tablePattern` works. PostgreSQL still reads every schema.
- **Permission-consistency test template.** The template of the `fastddd-development` skill reads the seeds that Tooling 1.0.9 writes for PostgreSQL and H2, `INSERT … SELECT * FROM (VALUES …) AS seed WHERE NOT EXISTS (…)`; on such projects it used to fail with `Cannot read permission seeds`. Any other `INSERT … SELECT` into `sys_permission` is still refused.
- **Eval cases.** On the 0.3.1 skills the five portable cases pass with the with-plugin arm (Windows 11, Claude Code 2.1.347): `architecture-design` with 24 of 24 checks, and the four read-only cases. `existing-postgresql` ran out of its 900 s in the first run and passed when run alone right after, so its limit is 1800 s now. In a Linux container, `create-project-login` and `create-project-login-split-coordinates` passed with 5 of 5 checks each (83 turns each) and the acceptance workflow with all 21 independent checks; `create-project` passed 13 of 14 and, after its `compile-command` check was corrected, 14 of 14.
- **`create-project` eval.** The `compile-command` check also matches the compile command when the agent writes it on the line after a `cd`. The pattern is applied to the JSON form of the call, where a line break is the two characters `\n`, so `\b` before `mvn` did not hold there; the compile outcome was graded from the files all the same.
- **README and user guide.** The user guide names Tooling 1.0.9; every item of the README's verification list was run again on Tooling 1.0.9, the last one in a Linux container.

### Known issues
- On PostgreSQL `generate-doc` gives one document for a table that exists in several schemas, with the columns of one of them, and `generate-code` merges them into one class. The fix belongs to the Tooling repository.
- The generated `sys_audit_log.success` is `SMALLINT` on PostgreSQL and refuses the framework's audit rows. The fix belongs to the Tooling repository.

---

## [0.3.0] - 2026-12-13

A third skill joins the plugin: `fastddd-architecture-design` designs a system before a project exists and hands its `init-project` command to `fastddd-init`. The baseline is unchanged, Framework 1.1.4 / Tooling 1.0.8. What was run, and what was not verified, is in the README's [version baseline](README.md#version-baseline) section.

### Added
- **The `fastddd-architecture-design` skill.** From a PRD or an interview it divides a system into bounded contexts and decides the model strategy, the modules, data and ID strategy, the security topology, the optional capabilities and the configuration baseline. It delivers a design document in thirteen sections, the `init-project` command that matches it, and a verification checklist in two groups — what passes right after scaffolding and what passes after implementation. It stops for confirmation three times, and decides on its own when asked not to be interrupted. Where it overlaps the two existing skills it follows them and links to them. Of its own it adds what a design has to know before scaffolding: what a context name and the `artifactId` produce, which modules have a switch and what the others cost, and what the generated POM and configuration contain.
- **An eval case for the skill.** `architecture-design` grades the command's parameters, the five module switches, the naming rules and the shape of the document from the file a run writes. It executes nothing and needs `--allow-tools Write`. It has two completed runs, each with 24 of 24 checks passing (Windows 11, Claude Code 2.1.346: 19 turns and 673 s on the skills and cases of this release, 12 turns and 279 s before the last edits); a run before those stopped on the provider's usage limit.
- **Versions of Jackson and Log4j2 in a generated project.** `post-generation.md` states what the POM generated with Tooling 1.0.8 pins — Tomcat and Commons Lang only — that its comment names a BOM the file does not import, which two properties raise Jackson to 2.21.5 and Log4j2 to 2.25.5, the versions the Framework's BOM manages, and that importing the BOM instead resolves the same two versions. `fastddd-init` names the point in one line next to a command and after generating a project, and the design skill's baseline has a design list the two properties as a POM addition.

### Changed
- **README, user guide and CONTRIBUTING.** A section on designing a system and one on how the three skills fit together; the plugin's descriptions name three skills; CONTRIBUTING lists the checks a design skill's statements come with and the line its acceptance runs on.
- **Version baseline in the README.** A paragraph on what was run for the design skill and what was not.

### Known issues
- The eval case does not keep the document it grades, and it has two completed runs. The design skill's statements were otherwise checked on two designs whose commands were executed, compiled and started.
- Tooling 1.0.8 leaves Jackson 2.21.4 and Log4j2 2.24.3 in every project it generates until the two properties are added by hand or the Framework's BOM is imported. The fix belongs to the Tooling repository.
- Not verified for the design skill: the identity module switched on; the AI starter with a model dependency; PostgreSQL 16; the Redis and Meilisearch back ends; the `rocketmq` transport; whether a comma-separated CORS list binds, and the effect of `fastddd.security.cors.dev-disable-cors`; and every gate that needs business code and a login.

## [0.2.0] - 2026-12-12

The baseline moves to FastDDD Framework 1.1.4 and Tooling 1.0.8 (Spring Boot 3.5.16), from 1.1.3 and 1.0.7. The plugin states one baseline and keeps no content for the older versions. What was run, and what was not verified, is in the README's [version baseline](README.md#version-baseline) section and in [PR #1](https://github.com/gallop/fastddd-skills/pull/1).

### Changed
- **Version baseline.** Every version statement, plugin coordinate, eval case and README table entry names 1.1.4 / 1.0.8.
- **Local login.** 1.1.4 generates an identity skeleton and a permission skeleton, so the local login reference (`local-rbac-login.md`) now covers two templates, `AppIdentityService` and the new `AppPermissionService`, and says that both replace both skeletons. It names the two corrections the H2 scaffold's `init-data.sql` needs, and what login, userinfo, refresh and logout answer.
- **Tokens.** Written from runs over HTTP: refresh reads only the `refreshToken` in the body and accepts each one once; logout revokes the access token sent and the `refreshToken` in the body; revocations live in the JVM's memory by default and end with the process, and an application can supply its own `JwtTokenRevocationStore` bean.
- **API documentation.** Rewritten from runs on 1.1.4 / 1.0.8: both pages work as generated, with security on or off; the switches and their alias names; the startup check on contradicting values.
- **Checked on the new versions.** Response contract and exception mapping, the 14 default public addresses, events and audit, permission check messages, the certification matrix warning, `generate-doc` scope, PostgreSQL schema and reserved words.
- **README, user guide and CONTRIBUTING.** The verification scope is a list of what was run and what was not; two FAQ rows were added, and the checks to make when a new Framework or Tooling version is released.
- **Eval limits.** `create-project-login`, `create-project-login-split-coordinates` and `cancel-order-item` give an agent 96 turns and 3600 s instead of 48 and 1800 s; the four portable cases state `timeout_seconds: 900`.

### Fixed
- **Acceptance toolchain.** `prepare_maven` copied `bin`, `boot` and `lib` only, while Maven 3.9's `bin/m2.conf` loads `${maven.conf}/logging`, so `./eval-mvn` failed with exit 100 before Maven started. The `conf` directory is copied too.
- **Read-back of the cancellation checks.** `OrderItemCancellationTest` read the cancelled item back as a user who holds only `order:item:cancel`, and got 403 when the login stage had put the resource's `…:view` permission on the detail endpoint. The read-back is now made by a user whose role holds every active permission of the application seed, and the check is renamed accordingly.

### Added
- This changelog, in English and Chinese.

### Known issues
- `create-project-login-split-coordinates` has not run at the new limits. It ran twice at the 48-turn limit; both runs had the work done without a final report.
- The changed read-back check met a guarded detail endpoint on a stand-in project only. In the rerun of the acceptance workflow the login stage left the detail endpoint unguarded, so the conflict did not arise there.
- Not verified: Oracle and SQL Server as databases; the cache, search and monitor modules against their external services; the effect of knife4j Basic authentication and interface settings; the Docker image build.

## [0.1.0]

First release: the `fastddd-init` and `fastddd-development` skills, on Framework 1.1.3 / Tooling 1.0.7. No tag was made for this version.
