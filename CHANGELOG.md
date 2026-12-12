# Changelog

**English** | [简体中文](CHANGELOG.zh-CN.md)

This file records all notable changes to the `fastddd` plugin, following the [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) format; versioning follows [Semantic Versioning](https://semver.org/).

---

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
