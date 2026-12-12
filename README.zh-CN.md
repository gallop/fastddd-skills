# fastddd-skills

![License](https://img.shields.io/badge/license-Apache--2.0-blue) ![JDK](https://img.shields.io/badge/JDK-21-orange) ![FastDDD](https://img.shields.io/badge/FastDDD-Framework%201.1.4%20%C2%B7%20Tooling%201.0.8-brightgreen)

[English](README.md) | **简体中文**

基于 [FastDDD](https://github.com/gallop/fastddd-framework) 框架（JDK 21、Spring Boot 3.5）开发业务系统的 Agent 技能：一个负责创建项目，另一个指导项目里的业务代码。

| 技能 | 用途 |
|---|---|
| [`fastddd-init`](skills/fastddd-init/SKILL.md) | 用 `init-project` Maven 插件新建 FastDDD 项目：选定模型类型、限界上下文和可选模块，执行一条命令，再完成生成后的准备。数据库表已经存在时怎么开始，也在这里。 |
| [`fastddd-development`](skills/fastddd-development/SKILL.md) | 在已有的 FastDDD 项目里写业务代码：DDD 分层、聚合根与 Repository、实现模式、安全与权限设计，以及 16 份 Review 检查清单。 |

架构设计阶段的第三个技能 `fastddd-architecture-design` 计划在后续版本加入。

## 环境要求

- 支持 [Agent Skills](https://agentskills.io) 格式（`SKILL.md`）的 Agent。下面的安装方式以 Claude Code 为例。
- JDK 21 和 Maven 3.9+
- 能访问 Maven Central，或者能访问代理它的镜像 / 内部仓库

## 安装

### Claude Code（插件市场）

```
/plugin marketplace add gallop/fastddd-skills
/plugin install fastddd@fastddd-skills
```

插件名是 `fastddd`，安装后两个技能显示为 `fastddd:fastddd-init` 和 `fastddd:fastddd-development`。

### Claude Code（手动安装）和其他 Agent

把 `skills/` 下的两个目录复制到 Agent 的技能目录。Claude Code 是 `~/.claude/skills/`（个人）或 `<项目>/.claude/skills/`（仅当前项目）：

```bash
git clone https://github.com/gallop/fastddd-skills.git
cp -r fastddd-skills/skills/fastddd-init fastddd-skills/skills/fastddd-development ~/.claude/skills/
```

## 使用

首次使用可按 [FastDDD Skills 使用指南](docs/user-guide.zh-CN.md) 操作，依次完成安装、生成并验证登录、实现一项业务变更和只读评审。

### 1. 创建项目 —— `fastddd-init`

用自己的语言用一句话描述项目即可：

> 帮我用 FastDDD 新建一个电商后端项目：groupId 用 com.example，项目名叫 shop，需要 order_item 和 product 两个限界上下文，数据库用 PostgreSQL，要开启领域事件。

> Help me create a new e-commerce backend with FastDDD: groupId com.example, project name shop, two bounded contexts (order_item, product), PostgreSQL, events enabled.

只问命令时，技能会给出完整命令和适用的后续步骤。明确要求创建项目时，会在工具链可用的情况下执行生成并编译：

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

几点值得提前知道：

- **数据库表已经设计好了？** 直接说明。技能会切换到“表对齐”路线：先只读检查表结构，再按业务边界选择手工适配或对指定业务表运行 `generate-code`。新库、已有库和初始化中断分别按[数据库指南](skills/fastddd-init/references/database-setup.md)处理。
- **非中文团队**：脚手架的注释、README 和提示信息默认是中文。直接要求英文脚手架，或者加 `-Dinit.language=en`。
- **PowerShell**：每个 `-D` 参数都要加引号，否则会被拆开。技能会给出 PowerShell 写法。
- **接口文档**：生成的项目自带 Swagger UI（`/swagger-ui/index.html`）和 knife4j（`/doc.html`）两个页面，开不开 security 都会列出接口（ANEMIC 项目没有自己的接口，打开的是空分组）。想在某个环境把文档关掉，或者启动时停在 `FastDDD 的接口文档配置有矛盾`（同一个开关的两个名字写成了不同的值），问接口文档即可，技能会给出地址和开关。

### 2. 开发 —— `fastddd-development`

打开项目，一次给一个具体任务：

> 给订单聚合加一个“取消”方法和对应的接口，要有权限控制。

> Implement the Order aggregate: replace the sample fields, add a `cancel()` operation with a state guard, and add the endpoint with a permission check.

> 按 DDD 分层规则 Review 这个 Repository 的代码。

> 项目开启了 security，怎么登录？要实现什么才能用权限码保护接口？

不需要 PRD。每个任务有它自己的输入：表字段或 DDL、业务规则（状态流转、谁能做什么）；做 Review 时再给出范围。

### 两个技能如何配合

1. `fastddd-init` 负责生成和编译，随后按需要检查数据源、表结构和已启用能力。全量种子脚本用于确认过的项目新库，已有库走项目迁移流程。
2. `fastddd-development` 先识别项目布局，再按任务处理。实现时沿用已有模式并验证受影响模块。评审时依据对应清单，报告有证据的问题和影响。

## 版本基线

| | |
|---|---|
| Framework | `io.github.gallop.fastddd:*:1.1.4` |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8` |
| 平台 | JDK 21 · Spring Boot 3.5.16 · Maven 3.9+ |

技能按以上版本验证过。用 Maven Central 上的插件生成的项目——RICH 和 ANEMIC，H2、MySQL、PostgreSQL 三种方言，security 开和关，带领域事件，以及英文脚手架——都已编译，下面启动过的项目还打了包。表结构由手工执行脚本建好之后，在这些项目上实跑过的有：

- `init-data.sql`：H2、MySQL 8.0、PostgreSQL 17 各一遍（MySQL 用生成原样；PostgreSQL 按数据库指南修正之后；H2 改掉重名索引之后——审计列是在审计那几轮里单独放宽的）
- 本地用户名密码登录：装上两份模板后，登录集成测试在上述三种数据库上各 7 项全过
- 领域事件与 Outbox、审计日志：三种数据库各一遍
- 响应格式（H2）和权限一致性测试模板
- `generate-code`、`generate-doc`：对着 MySQL 8.0 和 PostgreSQL 17
- 打包后的 MySQL、PostgreSQL 项目用 jar 和 dev 配置启动，连上对应的数据库并通过 HTTP 访问，security 开和关各一次
- 打包后的 H2 项目在启动时用修正后的 `init-data.sql` 建表，再通过 HTTP 访问令牌接口：登录、用户信息、刷新、登出，以及用同一个签名密钥重启之后再访问一遍；框架自带的令牌存储和应用自己提供的存储各一次
- 两个接口文档页面用无头模式的 Chrome 打开过：RICH 和 ANEMIC，security 开和关，英文脚手架，以及打开 response wrapper 和 Jackson 的情况
- Linux 容器里，用 Claude Code 2.1.341，Maven 用预先准备好的仓库离线运行：`create-project` 评测（14 项检查全过），以及完整验收流程，共跑了两次——第一次 21 项独立检查通过 20 项，第二次用提交后的用例和检查 21 项全过，两次评审阶段都没有改动它的输入；第一次没通过的那一项和当时用的上限见 [Skill 回归评测](#skill-回归评测)

从 `init-data.sql` 到接口文档页面的各项在 Windows 11 上完成，最后一项在 Linux 容器里完成。没有端到端验证过的部分：Oracle 和 SQL Server 数据库，缓存、搜索、监控模块对接外部服务，knife4j 的 Basic 认证和界面设置开关的实际效果（开关清单取自框架源码），以及 Docker 镜像构建。这些部分的内容依据插件参数和框架的源码与文档。

## Skill 回归评测

[本地登录生成用例](evals/create-project-login/README.md)让 Claude Code 根据自然语言创建带本地登录的 RICH 项目，再用仓库的测试独立验收生成产物。

[完整验收流程](evals/cancel-order-item/README.md)继续在验收通过的项目上实现订单明细取消，再用新的只读会话评审实际改动。

那次 4 核容器运行用的模型每个阶段大约要一百轮（按评测统计的轮数计），暴露出三个用例的上限问题，现已放宽：`create-project-login`、`create-project-login-split-coordinates` 和 `cancel-order-item` 给 agent 的上限从 48 轮和 1800 秒改为 96 轮和 3600 秒。旧上限下有三次运行做完了工作却没有最终报告：登录用例 `create-project-login` 一次（时间上限），`create-project-login-split-coordinates` 两次（轮数上限）。放宽后，验收流程的登录阶段用了 107 轮和 1685 秒跑完，取消阶段只在放宽后的上限下跑过（103 轮，1312 秒）；评测统计的轮数与轮数上限比较的并不是同一个数。`create-project-login-split-coordinates` 还没有按新上限运行过。四个便携用例的 `timeout_seconds` 写明实际运行时用的 900 秒。

取消检查改为让拥有应用种子中全部权限的用户读回明细，因为登录阶段会按[权限模型](skills/fastddd-development/references/security-and-permissions.md)给详情接口加上该资源的 view 权限；第一次容器运行里让只持有 `order:item:cancel` 的用户读回时，这项检查没有通过。修改后的检查先在 Windows 11 上针对那次运行的取消改动跑过，取消改动应用在用同一套脚手架和模板生成的项目上，14 项全部通过。随后用提交后的用例和检查在容器里重跑完整流程，21 项独立检查全过；重跑那次的登录阶段没有给详情接口加权限，所以没有遇到这个冲突，登录阶段用了 37 轮和 247 秒，取消阶段 60 轮和 587 秒。

评测覆盖实际创建项目、已有 PostgreSQL 库恢复、CQRS 只读评审和权限种子。两臂比较可运行 `claude plugin eval . --tag portable --no-publish`，差值只反映结果评分。单独验收 Skill 是否触发时，加 `--ablation none` 运行有插件臂，使触发检查计入得分。`maven` 用例还需要 Shell 沙箱（Linux 需安装 bubblewrap 和 socat，或使用 WSL2；原生 Windows 没有）、JDK 21、Maven 3.9+，以及用例自身无法授予的两项权限（Shell 和 Maven 仓库域名，用镜像时换成镜像域名）：`claude plugin eval . --case create-project --allow-tools Bash "WebFetch(domain:repo.maven.apache.org)" --no-publish`。该用例检查生成的 POM、领域包、数据源和英文注释，通过 Maven 读取两个版本属性，并以退出码和日志验证编译，Maven 本地仓库为空时的下载时间计入用例超时。评审模型默认为 `haiku`，账号不可用时加 `--judge-model`。`review-cqrs` 的 `disallowed_tools` 需要 Claude Code 2.1.299 及以上版本。[Claude Code 插件评测](https://code.claude.com/docs/en/plugin-evals)

## 文档

- [FastDDD Framework](https://github.com/gallop/fastddd-framework) —— 指南在 `docs/` 下
- [FastDDD Tooling](https://github.com/gallop/fastddd-tooling) —— `init-project`、`generate-code`、`generate-doc`
- [Changelog](CHANGELOG.zh-CN.md) —— 各版本的改动

## 参与贡献

欢迎用中文或英文提交 issue 和 PR。[CONTRIBUTING.md](CONTRIBUTING.md) 列出了修改 skill 时应附带的检查；安全问题请按 [SECURITY.md](SECURITY.md) 反馈。

## 许可证

[Apache-2.0](LICENSE)
