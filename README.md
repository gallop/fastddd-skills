# fastddd-skills

![License](https://img.shields.io/badge/license-Apache--2.0-blue) ![JDK](https://img.shields.io/badge/JDK-21-orange) ![FastDDD](https://img.shields.io/badge/FastDDD-Framework%201.1.4%20%C2%B7%20Tooling%201.0.8-brightgreen)

**English** | [简体中文](README.zh-CN.md)

Agent skills for building business systems on the [FastDDD](https://github.com/gallop/fastddd-framework) framework (JDK 21, Spring Boot 3.5). One skill creates the project; the other guides the code you write in it.

| Skill | Use it to |
|---|---|
| [`fastddd-init`](skills/fastddd-init/SKILL.md) | Create a new FastDDD project with the `init-project` Maven plugin: choose the model type, bounded contexts and optional modules, run one command, then finish the post-generation setup. It also covers starting from database tables that already exist. |
| [`fastddd-development`](skills/fastddd-development/SKILL.md) | Write business code in an existing FastDDD project: DDD layering, aggregate roots and repositories, implementation patterns, security and permission design, and 16 review checklists. |

A third skill for the architecture-design phase, `fastddd-architecture-design`, is planned for a later release.

## Requirements

- An agent that supports the [Agent Skills](https://agentskills.io) format (`SKILL.md`). Installation below is shown for Claude Code.
- JDK 21 and Maven 3.9+
- Access to Maven Central, or a mirror / internal repository that proxies it

## Install

### Claude Code (plugin marketplace)

```
/plugin marketplace add gallop/fastddd-skills
/plugin install fastddd@fastddd-skills
```

The plugin is named `fastddd`; its skills appear as `fastddd:fastddd-init` and `fastddd:fastddd-development`.

### Claude Code (manual) and other agents

Copy the two folders under `skills/` into the agent's skills directory. For Claude Code that is `~/.claude/skills/` (personal) or `<project>/.claude/skills/` (project only):

```bash
git clone https://github.com/gallop/fastddd-skills.git
cp -r fastddd-skills/skills/fastddd-init fastddd-skills/skills/fastddd-development ~/.claude/skills/
```

## Usage

The [Chinese user guide](docs/user-guide.zh-CN.md) walks through installation, a runnable project with local login, a business change, and read-only review.

### 1. Create the project — `fastddd-init`

Describe the project in one sentence, in your own language:

> Help me create a new e-commerce backend with FastDDD: groupId com.example, project name shop, two bounded contexts (order_item, product), PostgreSQL, events enabled.

> 帮我用 FastDDD 新建一个电商后端项目：groupId 用 com.example，项目名叫 shop，需要 order_item 和 product 两个限界上下文，数据库用 PostgreSQL，要开启领域事件。

For a command request, the skill gives the exact command and applicable follow-up steps. For a request to create the project, it runs the scaffold and compiles it when the toolchain is available:

```bash
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8:init-project \
  -Dinit.groupId=com.example \
  -Dinit.artifactId=shop \
  -Dinit.package=com.example.shop \
  -Dinit.modelType=RICH \
  -Dinit.databaseType=postgresql \
  -Dinit.enableEvent=true \
  -Dinit.contexts=order_item,product
```

Things worth knowing:

- **Tables already designed?** Say so. The skill switches to the table-alignment route: read-only inspection, PO column conventions, and schema-based `generate-code` for an explicit set of business tables. The [database guide](skills/fastddd-init/references/database-setup.md) covers fresh setups and migration of existing or partially initialized databases.
- **Non-Chinese team?** The scaffold's comments, README and messages are Chinese by default. Ask for an English scaffold, or pass `-Dinit.language=en`.
- **PowerShell**: quote every `-D` argument, or PowerShell splits it. The skill gives the PowerShell form.
- **API documentation**: as generated, the project serves Swagger UI at `/swagger-ui/index.html` and knife4j at `/doc.html`, and both list its endpoints — with security on or off; an ANEMIC project has no endpoints of its own and opens on an empty group. Ask about the documentation to switch it off in a profile, or when the startup stops on `FastDDD 的接口文档配置有矛盾` (one switch written with two disagreeing values); the skill gives the addresses and the switches.

### 2. Develop — `fastddd-development`

Open the project and give one task at a time:

> Implement the Order aggregate: replace the sample fields, add a `cancel()` operation with a state guard, and add the endpoint with a permission check.

> 给订单聚合加一个“取消”方法和对应的接口，要有权限控制。

> Review this Repository against the DDD layering rules.

> We enabled security in our FastDDD project — how do we log in, and what do we have to implement to protect endpoints with permission codes?

A PRD is not required. Each task needs its own inputs: the table columns or DDL, the business rules (state transitions, who may do what), and — for a review — the scope to review.

### How the two skills fit together

1. `fastddd-init` scaffolds and compiles the project, then identifies the applicable datasource, schema and capability checks. Full seed setup applies to a fresh target, while existing databases follow their migration workflow.
2. `fastddd-development` detects the project's layout. For implementation it applies the matching patterns and verifies the changed module. Review requests use the applicable checklist and report findings with evidence.

## Version baseline

| | |
|---|---|
| Framework | `io.github.gallop.fastddd:*:1.1.4` |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8` |
| Platform | JDK 21 · Spring Boot 3.5.16 · Maven 3.9+ |

The skills were verified against these versions. Projects generated from the Maven Central plugin — RICH and ANEMIC, for the H2, MySQL and PostgreSQL dialects, with security on and off, with events, and in English — were compiled, and the ones started in the runs below were also packaged. On them, with the schema applied by hand, these were run:

- `init-data.sql` on H2, MySQL 8.0 and PostgreSQL 17 (MySQL as shipped; PostgreSQL after the corrections the database guide gives; H2 after its index rename — the audit column was widened separately for the audit runs)
- the local password login with the two templates and its integration test: 7 of 7 on each of those three databases
- domain events and the Outbox, and audit logging, on each of the three
- the response contract (H2) and the permission-consistency test template
- `generate-code` and `generate-doc` against MySQL 8.0 and PostgreSQL 17
- the packaged MySQL and PostgreSQL projects, started from the jar with their dev profile against those servers, with security on and off, answering over HTTP
- the token endpoints of a packaged H2 project over HTTP, its tables created from the corrected `init-data.sql` at startup: login, userinfo, refresh and logout, also after a restart with the same signing secret, with the framework's token store and with one supplied by the application
- both API documentation pages in a headless Chrome: RICH and ANEMIC, security on and off, the English scaffold, and with the response wrapper and Jackson switched on
- in a Linux container, with Claude Code 2.1.341 and Maven working offline from a prepared repository: the `create-project` eval (14 of 14 checks) and the full acceptance workflow, run twice — 20 of its 21 independent checks passed in the first run and all 21 in a second run on the committed cases and checks, and the review left its inputs unchanged both times; what failed in the first run and the limits used are under [Skill regression cases](#skill-regression-cases)

The runs down to the API documentation pages were made on Windows 11, the last one in a Linux container. Not exercised end to end: Oracle and SQL Server as databases, the cache, search and monitor modules against their external services, the effect of knife4j Basic authentication and interface settings (their switches are listed from the framework's source), and the Docker image build. For those, the skills pass on what the plugin's parameters and the framework's source and documentation state.

## Skill regression cases

The [generate-and-verify login case](evals/create-project-login/README.md) asks Claude Code to create a RICH project with local password login, then independently runs the repository's login tests against the generated application.

The [full acceptance workflow](evals/cancel-order-item/README.md) uses the verified project to exercise the order item cancellation change and a fresh read-only review of its actual diff.

A 4-CPU container run with a model that used about a hundred turns per stage, as the eval counts them, showed the limits of three cases, now raised: `create-project-login`, `create-project-login-split-coordinates` and `cancel-order-item` give an agent 96 turns and 3600 s instead of 48 and 1800 s. At the old limits three runs had the work done and lost the final report: the login case once, at the time limit, and the split-coordinates case twice, at the turn limit. At the higher limits the workflow's login stage finished after 107 turns and 1685 s, and its cancellation stage has run only there (103 turns, 1312 s); the eval's turn count is not the number a turn limit is compared with. `create-project-login-split-coordinates` has not run at the new limits. The four portable cases now state the 900 s they were run with.

The cancellation checks read the item back as a user who holds every permission in the application seed, because the login stage puts the resource's view permission on the detail endpoint, as the [permission model](skills/fastddd-development/references/security-and-permissions.md) lays out; with a reader holding only `order:item:cancel`, that check failed in the first container run. The revised checks passed 14 of 14 on Windows 11 against that run's cancellation change, applied to a project built from the same scaffold and templates. A second container run on the committed cases and checks then passed the workflow with all 21 independent checks; its login stage had left the detail endpoint unguarded, so the conflict did not arise there; that stage took 37 turns and 247 s, the cancellation stage 60 turns and 587 s.

The eval suite checks skill selection and outcomes for project creation, PostgreSQL recovery, read-only CQRS review, and permission seeds. Compare the read-only outcomes with `claude plugin eval . --tag portable --no-publish`. For a release check that requires the Skill invocation to pass, add `--ablation none` to score the with-plugin arm, including its invocation checks. The `maven` case needs a shell sandbox (Linux with bubblewrap and socat, or WSL2; native Windows has none), JDK 21, Maven 3.9+, and two grants a case cannot give itself, the shell and the Maven repository's host (a mirror needs its own): `claude plugin eval . --case create-project --allow-tools Bash "WebFetch(domain:repo.maven.apache.org)" --no-publish`. It checks the generated POM, domain packages, datasource and English comment, reads both version pins through Maven, and verifies the compile exit code and log, so a cold Maven repository counts against the case timeout. The judge model defaults to `haiku`; pass `--judge-model` when your account cannot use it. `disallowed_tools` in `review-cqrs` needs Claude Code 2.1.299 or later. [Claude Code plugin evals](https://code.claude.com/docs/en/plugin-evals)

## Documentation

- [FastDDD Framework](https://github.com/gallop/fastddd-framework) — guides under `docs/`
- [FastDDD Tooling](https://github.com/gallop/fastddd-tooling) — `init-project`, `generate-code`, `generate-doc`
- [Changelog](CHANGELOG.md) — what changed in each version

## Contributing

Issues and pull requests are welcome, in English or Chinese. [CONTRIBUTING.md](CONTRIBUTING.md) lists the checks a change to the skills should come with; security problems go through [SECURITY.md](SECURITY.md).

## License

[Apache-2.0](LICENSE)
