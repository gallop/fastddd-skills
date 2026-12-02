# fastddd-skills

![License](https://img.shields.io/badge/license-Apache--2.0-blue) ![JDK](https://img.shields.io/badge/JDK-21-orange) ![FastDDD](https://img.shields.io/badge/FastDDD-Framework%201.1.3%20%C2%B7%20Tooling%201.0.7-brightgreen)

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
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:init-project \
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
- **API documentation**: with these versions the generated project's Swagger UI and knife4j pages show no endpoints until three small changes are made (a dependency when security is off, one class, one setting; one more class when the response wrapper is on). The skill gives them when you ask for the documentation.
- **A warning you will see**: `目标 Framework 版本 1.1.3 未在兼容矩阵登记…` ("target Framework version 1.1.3 is not registered in the compatibility matrix"). Plugin 1.0.7 prints it on every run; it is a known false alarm and the generated project pins Framework 1.1.3.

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
| Framework | `io.github.gallop.fastddd:*:1.1.3` |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7` |
| Platform | JDK 21 · Spring Boot 3.5.16 · Maven 3.9+ |

The skills were verified against these versions: a project generated from the Maven Central plugin compiles, the permission-consistency test template was run inside it, and the post-generation steps — `init-data.sql`, login, the response contract, domain events, the Outbox, audit logging, `generate-code`, `generate-doc` — were exercised on that project against MySQL 8.0 and PostgreSQL 17. The two API documentation pages were opened in a real browser, as generated and with the changes the `fastddd-init` skill describes.

The local password login workflow was also exercised on H2, and all of these runs were made on Windows 11. Not exercised end to end: Oracle and SQL Server as databases, the cache, search and monitor modules against their external services, the API documentation changes on ANEMIC and on English scaffolds, and the Docker image build. For those, the skills pass on what the plugin's parameters and the framework's documentation state.

## Skill regression cases

The [generate-and-verify login case](evals/create-project-login/README.md) asks Claude Code to create a RICH project with local password login, then independently runs the repository's login tests against the generated application.

The [full acceptance workflow](evals/cancel-order-item/README.md) uses the verified project to exercise the order item cancellation change and a fresh read-only review of its actual diff.

The eval suite checks skill selection and outcomes for project creation, PostgreSQL recovery, read-only CQRS review, and permission seeds. Compare the read-only outcomes with `claude plugin eval . --tag portable --no-publish`. For a release check that requires the Skill invocation to pass, add `--ablation none` to score the with-plugin arm, including its invocation checks. The `maven` case needs a shell sandbox (Linux with bubblewrap and socat, or WSL2; native Windows has none), JDK 21, Maven 3.9+, and two grants a case cannot give itself, the shell and the Maven repository's host (a mirror needs its own): `claude plugin eval . --case create-project --allow-tools Bash "WebFetch(domain:repo.maven.apache.org)" --no-publish`. It checks the generated POM, domain packages, datasource and English comment, reads both version pins through Maven, and verifies the compile exit code and log, so a cold Maven repository counts against the case timeout. The judge model defaults to `haiku`; pass `--judge-model` when your account cannot use it. `disallowed_tools` in `review-cqrs` needs Claude Code 2.1.299 or later. [Claude Code plugin evals](https://code.claude.com/docs/en/plugin-evals)

## Documentation

- [FastDDD Framework](https://github.com/gallop/fastddd-framework) — guides under `docs/`
- [FastDDD Tooling](https://github.com/gallop/fastddd-tooling) — `init-project`, `generate-code`, `generate-doc`

## Contributing

Issues and pull requests are welcome, in English or Chinese. [CONTRIBUTING.md](CONTRIBUTING.md) lists the checks a change to the skills should come with; security problems go through [SECURITY.md](SECURITY.md).

## License

[Apache-2.0](LICENSE)
