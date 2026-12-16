# fastddd-skills

![License](https://img.shields.io/badge/license-Apache--2.0-blue) ![JDK](https://img.shields.io/badge/JDK-21-orange) ![FastDDD](https://img.shields.io/badge/FastDDD-Framework%201.1.4%20%C2%B7%20Tooling%201.0.9-brightgreen)

**English** | [简体中文](README.zh-CN.md)

Agent skills for building business systems on the [FastDDD](https://github.com/gallop/fastddd-framework) framework (JDK 21, Spring Boot 3.5). One skill designs the system before any code exists, one creates the project, and one guides the code you write in it.

| Skill | Use it to |
|---|---|
| [`fastddd-architecture-design`](skills/fastddd-architecture-design/SKILL.md) | Design the architecture of a new system from a PRD or a conversation: bounded contexts, the model strategy, modules, data and ID strategy, security topology, optional capabilities. Delivers a design document, the `init-project` command that matches it, and a verification checklist. |
| [`fastddd-init`](skills/fastddd-init/SKILL.md) | Create a new FastDDD project with the `init-project` Maven plugin: choose the model type, bounded contexts and optional modules, run one command, then finish the post-generation setup. It also covers starting from database tables that already exist. |
| [`fastddd-development`](skills/fastddd-development/SKILL.md) | Write business code in an existing FastDDD project: DDD layering, aggregate roots and repositories, implementation patterns, security and permission design, and 16 review checklists. |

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

The plugin is named `fastddd`; its skills appear as `fastddd:fastddd-architecture-design`, `fastddd:fastddd-init` and `fastddd:fastddd-development`.

### Claude Code (manual) and other agents

Copy the three folders under `skills/` into the agent's skills directory. For Claude Code that is `~/.claude/skills/` (personal) or `<project>/.claude/skills/` (project only):

```bash
git clone https://github.com/gallop/fastddd-skills.git
cp -r fastddd-skills/skills/fastddd-architecture-design fastddd-skills/skills/fastddd-init fastddd-skills/skills/fastddd-development ~/.claude/skills/
```

## Usage

The [Chinese user guide](docs/user-guide.zh-CN.md) walks through installation, the architecture design of a new system, a runnable project with local login, a business change, and read-only review.

### 1. Design the system — `fastddd-architecture-design`

Attach a PRD, or describe the system and answer a few questions:

> Design the technical architecture for a return request service on FastDDD. The PRD is attached.

> 基于 FastDDD 为退货申请服务做技术架构设计，PRD 见附件。

The skill divides the system into bounded contexts, decides the model strategy, modules, data and ID strategy, security topology and optional capabilities, and delivers three things: a **design document** in thirteen sections, the **`init-project` command** that matches it, and a **verification checklist** in two groups — what passes right after scaffolding and what passes after implementation. The document is written in your language; the skill stops for your confirmation three times, after the contexts, after the model and data decisions, and after security and configuration.

Things worth knowing:

- **The command is the hand-over.** It goes to `fastddd-init` unchanged. The design treats what the scaffold generates — the POM, the configuration — as the base and lists only additions to it.
- **Names have to fit together.** The `artifactId` names the startup class, and every context name produces a set of classes. The design keeps them apart; a project called `return-request-service` with a context `return_request` has two classes named `ReturnRequestService` and does not start.
- **Say when you do not want to be asked.** Without that, the skill waits at the three confirmation points; with it, the skill decides and records the reason for each decision in the document.

### 2. Create the project — `fastddd-init`

Describe the project in one sentence, in your own language:

> Help me create a new e-commerce backend with FastDDD: groupId com.example, project name shop, two bounded contexts (order_item, product), PostgreSQL, events enabled.

> 帮我用 FastDDD 新建一个电商后端项目：groupId 用 com.example，项目名叫 shop，需要 order_item 和 product 两个限界上下文，数据库用 PostgreSQL，要开启领域事件。

For a command request, the skill gives the exact command and applicable follow-up steps. For a request to create the project, it runs the scaffold and compiles it when the toolchain is available:

```bash
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9:init-project \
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

### 3. Develop — `fastddd-development`

Open the project and give one task at a time:

> Implement the Order aggregate: replace the sample fields, add a `cancel()` operation with a state guard, and add the endpoint with a permission check.

> 给订单聚合加一个“取消”方法和对应的接口，要有权限控制。

> Review this Repository against the DDD layering rules.

> We enabled security in our FastDDD project — how do we log in, and what do we have to implement to protect endpoints with permission codes?

A PRD is not required. Each task needs its own inputs: the table columns or DDL, the business rules (state transitions, who may do what), and — for a review — the scope to review.

### How the three skills fit together

1. `fastddd-architecture-design` turns requirements into decisions and writes them down: the contexts, the model strategy, the modules, the data, the security topology and the configuration, each with its reason — and the command that carries the scaffold-level decisions.
2. `fastddd-init` runs that command (or one described in a sentence), verifies the scaffold against the request, then identifies the applicable datasource, schema and capability checks. Full seed setup applies to a fresh target, while existing databases follow their migration workflow.
3. `fastddd-development` detects the project's layout. For implementation it applies the matching patterns and the implementation constraints handed over with the request, and verifies the changed module. Review requests use the applicable checklist and report findings with evidence.

## Version baseline

| | |
|---|---|
| Framework | `io.github.gallop.fastddd:*:1.1.4` |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9` |
| Platform | JDK 21 · Spring Boot 3.5.16 · Maven 3.9+ |

The skills were verified against these versions. Projects generated from the Maven Central plugin — RICH and ANEMIC, for the H2, MySQL and PostgreSQL dialects, with security on and off, with events, and in English — were compiled, and the ones started in the runs below were also packaged. On them these were run:

- `init-data.sql` as generated: applied twice to fresh databases of MySQL 8.0.37 and PostgreSQL 17.5 and three times to one file-based database of H2 2.3.232 (the script of a RICH project and of an ANEMIC one), and applied at the start of a packaged H2 project and by the integration test below; on PostgreSQL one column is changed first for audit rows to be stored — the database guide of the `fastddd-init` skill says which
- the local password login with the two templates and its integration test: 7 of 7 on each of those three databases
- audit logging on MySQL 8.0.37 and H2 (rows stored, no fallback line), and on PostgreSQL after the column change
- domain events and the Outbox, on each of the three
- the response contract (H2)
- the permission-consistency test template, with its package declaration added, in scaffolds for MySQL, PostgreSQL and H2: its 17 tests pass, the PostgreSQL and H2 ones on the seed form Tooling 1.0.9 writes; with one annotated permission code left out of the seeds, the test fails and names the code
- `generate-code` and `generate-doc` against MySQL 8.0.37 and PostgreSQL 17.5, including a table that exists in two databases and in two schemas
- the packaged MySQL and PostgreSQL projects, started from the jar with their dev profile against those servers, with security on and off: with security on, login, business endpoints (list and create) and a request without a token; with security off, the business endpoints with no token
- the packaged H2 project with security on, its tables created by the generated scripts at startup: login and business endpoints over HTTP
- the token endpoints of a packaged H2 project over HTTP: userinfo, refresh and logout, also after a restart with the same signing secret, with the framework's token store and with one supplied by the application
- both API documentation pages in a headless Chrome: RICH and ANEMIC, security on and off, the English scaffold, and with the response wrapper and Jackson switched on
- in a Linux container, with Claude Code 2.1.347 and Maven working offline from a prepared repository: the full acceptance workflow passed with all 21 independent checks and the review left its inputs unchanged; the `create-project-login` and `create-project-login-split-coordinates` evals passed with 5 of 5 checks each; `create-project` passed 14 of 14 after its `compile-command` check was corrected — in the first run of the round it passed 13 of 14, because the agent wrote the compile command on the line after a `cd`, a form the old check did not recognise, while the compile itself passed; what each run took and the limits used are under [Skill regression cases](#skill-regression-cases)

The runs down to the API documentation pages were made on Windows 11, the last one in a Linux container. Not exercised end to end: Oracle and SQL Server as databases, the cache, search and monitor modules against their external services, the effect of knife4j Basic authentication and interface settings (their switches are listed from the framework's source), the `rocketmq` event transport, whether a comma-separated CORS list binds and the effect of `fastddd.security.cors.dev-disable-cors` (these three likewise come from the framework's source), and the Docker image build. For those, the skills pass on what the plugin's parameters and the framework's source and documentation state.

The POM generated by Tooling 1.0.9 pins Jackson 2.21.5 and Log4j2 2.25.5 through `jackson-bom.version` and `log4j2.version`; `mvn dependency:list` resolved both in a RICH project with all five modules and in an ANEMIC project without modules. A project generated with Tooling 1.0.8 or earlier resolves Boot's 2.21.4 and 2.24.3 until it is generated again or the two properties are added.

For `fastddd-architecture-design`, a fresh agent with only the three skills designed two systems from a requirements document: one in English with three contexts, security, cache, search and monitoring on PostgreSQL; one in Chinese with a single context and no login on MySQL. Both commands were executed with Tooling 1.0.8, the baseline of plugin 0.3.0, and not repeated on 1.0.9; each generated project was checked against its document, compiled and started, and the gates its document lists for the moment after scaffolding passed as written — in the English design one of its seven, applying the corrected `init-data.sql` before the first login, was not run (Windows 11, PostgreSQL 17.5 and MySQL 8.0.37). Also run for the statements of the skill, on Tooling 1.0.8 as well: a RICH project with all five switches on; an ANEMIC project with none — it has no actuator, and `/actuator/health` answers 500; the AI and analyzer starters added by hand to the POM — active by presence, the application starts; and the identity starter added by hand: it brings Spring Security along, so on a scaffold generated without security every address answers 401, while on one generated with security the application starts as before. Not exercised for this skill: the identity module switched on (login mode, directory source, schema migrations), the AI starter with a model dependency, PostgreSQL 16, the Redis and Meilisearch back ends, and every gate that needs business code and a login — permission checks, response shape, id precision, audit.

## Skill regression cases

The [generate-and-verify login case](evals/create-project-login/README.md) asks Claude Code to create a RICH project with local password login, then independently runs the repository's login tests against the generated application.

The [full acceptance workflow](evals/cancel-order-item/README.md) uses the verified project to exercise the order item cancellation change and a fresh read-only review of its actual diff.

The [architecture design case](evals/architecture-design/README.md) gives Claude Code the requirements of a return request service and grades the design document and the `init-project` command it writes: the plugin and version parameters, the five module switches, the context names and the `artifactId`, and the verification gates in two groups. It executes nothing, so it needs only the `Write` grant: `claude plugin eval . --case architecture-design --allow-tools Write --no-publish`. It has run to the end twice on Windows 11 with Claude Code 2.1.346, with 24 of 24 checks both times: with the skills and cases of this release, 19 turns and 673 s; before the last edits, 12 turns and 279 s. A run before those stopped at 22 turns and 1389 s on the provider's usage limit and left no result, so the case gives an agent 96 turns and 3600 s. A run does not keep the document it graded — what was checked is the list of graders; whole designs are examined in the acceptance runs under [Version baseline](#version-baseline).

A 4-CPU container run with a model that used about a hundred turns per stage, as the eval counts them, showed the limits of three cases, now raised: `create-project-login`, `create-project-login-split-coordinates` and `cancel-order-item` give an agent 96 turns and 3600 s instead of 48 and 1800 s. At the old limits three runs had the work done and lost the final report: the login case once, at the time limit, and the split-coordinates case twice, at the turn limit. At the higher limits the workflow's login stage finished after 107 turns and 1685 s, and its cancellation stage has run at the higher limits twice since, in 103 turns and 1312 s and, on Tooling 1.0.9, in 115 turns and 3035 s; the eval's turn count is not the number a turn limit is compared with — on Tooling 1.0.9 the cancellation stage and the read-only review case both ended with a final report after more of these turns than their limits name, 115 against 96 and 36 against 16. `create-project-login-split-coordinates` has run once at the new limits, on Tooling 1.0.9: 5 of 5 checks in 83 turns and 1144 s. The four portable cases that came before state the 900 s they were run with.

The cancellation checks read the item back as a user who holds every permission in the application seed, because the login stage puts the resource's view permission on the detail endpoint, as the [permission model](skills/fastddd-development/references/security-and-permissions.md) lays out; with a reader holding only `order:item:cancel`, that check failed in the first container run. The revised checks passed 14 of 14 on Windows 11 against that run's cancellation change, applied to a project built from the same scaffold and templates. A second container run on the committed cases and checks then passed the workflow with all 21 independent checks; its login stage had left the detail endpoint unguarded, so the conflict did not arise there; that stage took 37 turns and 247 s, the cancellation stage 60 turns and 587 s.

The container runs on Tooling 1.0.9 were made once each, on the cases and checks of 0.3.1: the workflow passed in 82 minutes with 21 of 21 independent checks (login 72 turns and 1473 s, cancellation 115 turns and 3035 s, review 36 turns and 321 s); `create-project-login` passed with 5 of 5 in 83 turns and 1502 s and `create-project-login-split-coordinates` with 5 of 5 in 83 turns and 1144 s; `create-project` passed 13 of 14 in 28 turns and 171 s, and 14 of 14 in 23 turns and 173 s after its check was corrected. The check that failed first, `compile-command`, looks for the compile command the prompt gives. The agent ran that command unchanged, on the second line of a shell command whose first line was `cd <project> || exit 99`, and the old pattern's `\b` before `mvn` does not hold after an escaped line break. A probe in the same container confirmed it: of three commands — on one line with a `cd`, on two lines, and without a `cd` — the old pattern matched the first and the third only and the corrected one all three. The compile had passed (`compile.exit` held `0`, `compile.log` `BUILD SUCCESS`), and the two checks that read those files passed. The corrected check takes `mvn` at the start of a line as well; in the second run, in a new container, the agent wrote the command on one line.

The eval suite checks skill selection and outcomes for project creation, PostgreSQL recovery, read-only CQRS review, permission seeds, and architecture design. On the skills and cases of 0.3.1 all five were run once with the with-plugin arm on Windows 11, with `--ablation none`: the design case passed with 24 of 24 checks (33 turns, 2878 s) and three read-only cases passed in 8 to 20 turns; `existing-postgresql` ran out of its 900 s after six turns in that run and passed when run alone right after (18 turns, 599 s), so its limit is now 1800 s. On 0.3.0 all five had passed in one run each: the read-only cases in 4 to 7 turns, the design case in 19 turns and 673 s. Compare the portable cases with `claude plugin eval . --tag portable --allow-tools Write --no-publish`: four of them only read, the architecture design case writes one document and needs the `Write` grant. For a release check that requires the Skill invocation to pass, add `--ablation none` to score the with-plugin arm, including its invocation checks. The `maven` case needs a shell sandbox (Linux with bubblewrap and socat, or WSL2; native Windows has none), JDK 21, Maven 3.9+, and two grants a case cannot give itself, the shell and the Maven repository's host (a mirror needs its own): `claude plugin eval . --case create-project --allow-tools Bash "WebFetch(domain:repo.maven.apache.org)" --no-publish`. It checks the generated POM, domain packages, datasource and English comment, reads both version pins through Maven, and verifies the compile exit code and log, so a cold Maven repository counts against the case timeout. The judge model defaults to `haiku`; pass `--judge-model` when your account cannot use it. `disallowed_tools` in `review-cqrs` needs Claude Code 2.1.299 or later. [Claude Code plugin evals](https://code.claude.com/docs/en/plugin-evals)

## Documentation

- [FastDDD Framework](https://github.com/gallop/fastddd-framework) — guides under `docs/`
- [FastDDD Tooling](https://github.com/gallop/fastddd-tooling) — `init-project`, `generate-code`, `generate-doc`
- [Changelog](CHANGELOG.md) — what changed in each version

## Contributing

Issues and pull requests are welcome, in English or Chinese. [CONTRIBUTING.md](CONTRIBUTING.md) lists the checks a change to the skills should come with; security problems go through [SECURITY.md](SECURITY.md).

## License

[Apache-2.0](LICENSE)
