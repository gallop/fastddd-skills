# fastddd-skills

![License](https://img.shields.io/badge/license-Apache--2.0-blue) ![JDK](https://img.shields.io/badge/JDK-21-orange) ![FastDDD](https://img.shields.io/badge/FastDDD-Framework%201.1.4%20%C2%B7%20Tooling%201.0.9-brightgreen)

[English](README.md) | **简体中文**

基于 [FastDDD](https://github.com/gallop/fastddd-framework) 框架（JDK 21、Spring Boot 3.5）开发业务系统的 Agent 技能：一个在写代码之前设计系统，一个创建项目，一个指导项目里的业务代码。

| 技能 | 用途 |
|---|---|
| [`fastddd-architecture-design`](skills/fastddd-architecture-design/SKILL.md) | 根据 PRD 或对话为新系统做技术架构设计：限界上下文、模型策略、模块、数据与主键、安全拓扑、可选能力。交付设计文档、与之一致的 `init-project` 命令和验证清单。 |
| [`fastddd-init`](skills/fastddd-init/SKILL.md) | 用 `init-project` Maven 插件新建 FastDDD 项目：选定模型类型、限界上下文和可选模块，执行一条命令，再完成生成后的准备。数据库表已经存在时怎么开始，也在这里。 |
| [`fastddd-development`](skills/fastddd-development/SKILL.md) | 在已有的 FastDDD 项目里写业务代码：DDD 分层、聚合根与 Repository、实现模式、安全与权限设计，以及 16 份 Review 检查清单。 |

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

插件名是 `fastddd`，安装后三个技能显示为 `fastddd:fastddd-architecture-design`、`fastddd:fastddd-init` 和 `fastddd:fastddd-development`。

### Claude Code（手动安装）和其他 Agent

把 `skills/` 下的三个目录复制到 Agent 的技能目录。Claude Code 是 `~/.claude/skills/`（个人）或 `<项目>/.claude/skills/`（仅当前项目）：

```bash
git clone https://github.com/gallop/fastddd-skills.git
cp -r fastddd-skills/skills/fastddd-architecture-design fastddd-skills/skills/fastddd-init fastddd-skills/skills/fastddd-development ~/.claude/skills/
```

## 使用

使用步骤见 [FastDDD Skills 使用指南](docs/user-guide.zh-CN.md)：安装之后依次是新系统的架构设计、生成并验证登录、实现一项业务变更和只读评审。

### 1. 设计系统 —— `fastddd-architecture-design`

附上 PRD，或者直接描述系统、回答几个问题：

> 基于 FastDDD 为退货申请服务做技术架构设计，PRD 见附件。

> Design the technical architecture for a return request service on FastDDD. The PRD is attached.

技能会划分限界上下文，确定模型策略、模块、数据与主键、安全拓扑和可选能力，交付三样东西：十三个章节的**设计文档**、与文档一致的 **`init-project` 命令**、分两组的**验证清单**（脚手架生成后就能过的，和实现之后才能过的）。文档用你的语言写。技能会停下来确认三次：上下文划分之后，模型与数据决策之后，安全与配置之后。

几点值得提前知道：

- **命令就是交接物。** 它原样交给 `fastddd-init` 执行。设计把脚手架生成的 POM 和配置当作底稿，只列出要增补的内容，不另写一套。
- **名字要彼此错开。** `artifactId` 决定启动类的名字，每个上下文名又会生成一组类。项目叫 `return-request-service`、上下文叫 `return_request`，就有两个同名的 `ReturnRequestService`，项目启动不了；设计会避开这种情况。
- **不想被打断就直说。** 不说的话，技能会在三处等你确认；说了，技能就自己定，并把每项决定的理由写进文档。

### 2. 创建项目 —— `fastddd-init`

用自己的语言用一句话描述项目即可：

> 帮我用 FastDDD 新建一个电商后端项目：groupId 用 com.example，项目名叫 shop，需要 order_item 和 product 两个限界上下文，数据库用 PostgreSQL，要开启领域事件。

> Help me create a new e-commerce backend with FastDDD: groupId com.example, project name shop, two bounded contexts (order_item, product), PostgreSQL, events enabled.

只问命令时，技能会给出完整命令和适用的后续步骤。明确要求创建项目时，会在工具链可用的情况下执行生成并编译：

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

几点值得提前知道：

- **数据库表已经设计好了？** 直接说明。技能会切换到“表对齐”路线：先只读检查表结构，再按业务边界选择手工适配或对指定业务表运行 `generate-code`。新库、已有库和初始化中断分别按[数据库指南](skills/fastddd-init/references/database-setup.md)处理。
- **非中文团队**：脚手架的注释、README 和提示信息默认是中文。直接要求英文脚手架，或者加 `-Dinit.language=en`。
- **PowerShell**：每个 `-D` 参数都要加引号，否则会被拆开。技能会给出 PowerShell 写法。
- **接口文档**：生成的项目自带 Swagger UI（`/swagger-ui/index.html`）和 knife4j（`/doc.html`）两个页面，开不开 security 都会列出接口（ANEMIC 项目没有自己的接口，打开的是空分组）。想在某个环境把文档关掉，或者启动时停在 `FastDDD 的接口文档配置有矛盾`（同一个开关的两个名字写成了不同的值），问接口文档即可，技能会给出地址和开关。

### 3. 开发 —— `fastddd-development`

打开项目，一次给一个具体任务：

> 给订单聚合加一个“取消”方法和对应的接口，要有权限控制。

> Implement the Order aggregate: replace the sample fields, add a `cancel()` operation with a state guard, and add the endpoint with a permission check.

> 按 DDD 分层规则 Review 这个 Repository 的代码。

> 项目开启了 security，怎么登录？要实现什么才能用权限码保护接口？

不需要 PRD。每个任务有它自己的输入：表字段或 DDL、业务规则（状态流转、谁能做什么）；做 Review 时再给出范围。

### 三个技能如何配合

1. `fastddd-architecture-design` 把需求变成决定并写下来：上下文、模型策略、模块、数据、安全拓扑和配置，每项带理由；再给出承载脚手架层面各项决定的那条命令。
2. `fastddd-init` 执行这条命令（或者一句话描述的项目），核对生成结果与需求是否一致，随后按需要检查数据源、表结构和已启用能力。全量种子脚本用于确认过的项目新库，已有库走项目迁移流程。
3. `fastddd-development` 先识别项目布局，再按任务处理。实现时沿用已有模式，以及随任务交接过来的实现约束，并验证受影响模块。评审时依据对应清单，报告有证据的问题和影响。

## 版本基线

| | |
|---|---|
| Framework | `io.github.gallop.fastddd:*:1.1.4` |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9` |
| 平台 | JDK 21 · Spring Boot 3.5.16 · Maven 3.9+ |

技能按以上版本验证过。用 Maven Central 上的插件生成的项目——RICH 和 ANEMIC，H2、MySQL、PostgreSQL 三种方言，security 开和关，带领域事件，以及英文脚手架——都已编译，下面启动过的项目还打了包。在这些项目上实跑过的有：

- `init-data.sql` 用生成原样：在 MySQL 8.0.37 和 PostgreSQL 17.5 的新库上各执行两遍，在 H2 2.3.232 的同一个文件库上执行三遍（RICH 和 ANEMIC 两种项目的脚本），打包后的 H2 项目启动时执行一遍，下面的集成测试也执行了一遍；PostgreSQL 上要先改一列，审计行才存得进去——改哪一列见 `fastddd-init` 技能的数据库指南
- 本地用户名密码登录：装上两份模板后，登录集成测试在上述三种数据库上各 7 项全过
- 审计日志：MySQL 8.0.37 和 H2 上（行已入库，日志里没有回退提示），PostgreSQL 上是改完那一列之后
- 领域事件与 Outbox，三种数据库各一遍
- 响应格式（H2）
- 权限一致性测试模板：补上 package 声明后放进 MySQL、PostgreSQL、H2 三种脚手架，17 个测试全过，其中 PostgreSQL 和 H2 用的是 Tooling 1.0.9 写出的种子形式；有一个注解用到的权限码没播种时，测试失败并点名这个码
- `generate-code`、`generate-doc`：对着 MySQL 8.0.37 和 PostgreSQL 17.5，含一张同时存在于两个库、两个 schema 里的表
- 打包后的 MySQL、PostgreSQL 项目用 jar 和 dev 配置启动，连上对应的数据库并通过 HTTP 访问，security 开和关各一次：开的时候是登录、业务接口（列表和新增）和不带令牌的请求，关的时候是不带令牌访问业务接口
- 打包后的 H2 项目（security 开），表由生成的脚本在启动时建出：通过 HTTP 登录并访问业务接口
- 打包后的 H2 项目通过 HTTP 访问令牌接口：用户信息、刷新、登出，以及用同一个签名密钥重启之后再访问一遍；框架自带的令牌存储和应用自己提供的存储各一次
- 两个接口文档页面用无头模式的 Chrome 打开过：RICH 和 ANEMIC，security 开和关，英文脚手架，以及打开 response wrapper 和 Jackson 的情况
- Linux 容器里，用 Claude Code 2.1.347，Maven 用预先准备好的仓库离线运行：完整验收流程通过，21 项独立检查全过，评审阶段没有改动它的输入；`create-project-login` 和 `create-project-login-split-coordinates` 评测各 5 项检查全过；`create-project` 在 `compile-command` 检查修正之后 14 项全过——这一轮的第一次运行是 13 项：代理把题目给的编译命令原样写在 `cd` 的下一行，旧的检查认不出这种写法；编译本身是通过的。每次运行用了多少轮、多少秒，以及当时的上限，见 [Skill 回归评测](#skill-回归评测)

从 `init-data.sql` 到接口文档页面的各项在 Windows 11 上完成，最后一项在 Linux 容器里完成。没有端到端验证过的部分：Oracle 和 SQL Server 数据库，缓存、搜索、监控模块对接外部服务，knife4j 的 Basic 认证和界面设置开关的实际效果（开关清单取自框架源码），`rocketmq` 事件传输，逗号分隔的 CORS 列表能否绑定以及 `fastddd.security.cors.dev-disable-cors` 的实际效果（这三项同样取自框架源码），以及 Docker 镜像构建。这些部分的内容依据插件参数和框架的源码与文档。

Tooling 1.0.9 生成的 POM 用 `jackson-bom.version` 和 `log4j2.version` 钉住了 Jackson 2.21.5 和 Log4j2 2.25.5；`mvn dependency:list` 在五个模块全开的 RICH 项目和不开模块的 ANEMIC 项目上解析到的都是这两个版本。Tooling 1.0.8 及更早生成的项目解析到的仍是 Boot 的 2.21.4 和 2.24.3，重新生成或加上这两个属性之后才变。

对 `fastddd-architecture-design`，让只拿到三个技能的全新 agent 根据需求文档设计了两个系统：一个是英文的，三个上下文，开启安全、缓存、搜索和监控，数据库用 PostgreSQL；一个是中文的，单上下文、不做登录，数据库用 MySQL。两条命令都用 Tooling 1.0.8（插件 0.3.0 的基线）执行，没有在 1.0.9 上重跑；生成的项目逐一与设计文档核对，再编译、启动；两份文档为“脚手架生成后”列出的门禁按原样通过，英文那份有一项没有跑：在首次登录之前执行修正后的 `init-data.sql`（Windows 11，PostgreSQL 17.5 和 MySQL 8.0.37）。为核对技能里的陈述，在 Tooling 1.0.8 上还跑了：五个开关全开的 RICH 项目；一个开关都不开的 ANEMIC 项目——它没有 actuator，访问 `/actuator/health` 返回 500；把 AI 和 analyzer 两个 starter 手工加进 POM——在类路径上即生效，应用能启动；把 identity starter 手工加进 POM——它会带入 Spring Security，加在没开安全的脚手架上，所有地址都返回 401，加在开了安全的脚手架上则照常启动。这个技能没有验证过的部分：identity 模块打开后的状态（登录模式、目录来源、schema 迁移），AI starter 带模型依赖的情况，PostgreSQL 16，Redis 和 Meilisearch 两个后端，以及所有需要业务代码和登录才能验证的门禁——权限、响应格式、ID 精度、审计。

## Skill 回归评测

[本地登录生成用例](evals/create-project-login/README.md)让 Claude Code 根据自然语言创建带本地登录的 RICH 项目，再用仓库的测试独立验收生成产物。

[完整验收流程](evals/cancel-order-item/README.md)继续在验收通过的项目上实现订单明细取消，再用新的只读会话评审实际改动。

[架构设计用例](evals/architecture-design/README.md)给 Claude Code 一份退货申请服务的需求，对它写出的设计文档和 `init-project` 命令评分：插件和版本参数、五个模块开关、上下文名和 `artifactId`、分两组的验证门禁。它不执行任何东西，只需要 `Write` 授权：`claude plugin eval . --case architecture-design --allow-tools Write --no-publish`。它在 Windows 11 上用 Claude Code 2.1.346 完整跑过两次，两次都是 24 项检查全过：用这个版本的技能和用例是 19 轮、673 秒，最后几处修改之前是 12 轮、279 秒。此前有一次运行在第 22 轮、1389 秒时停在服务商的用量上限上，没有留下结果，所以用例给 agent 的上限是 96 轮和 3600 秒。运行不保留它评过的文档，核对的范围就是评分项清单；通读整份设计的是[版本基线](#版本基线)下的验收试跑。

那次 4 核容器运行用的模型每个阶段大约要一百轮（按评测统计的轮数计），暴露出三个用例的上限问题，现已放宽：`create-project-login`、`create-project-login-split-coordinates` 和 `cancel-order-item` 给 agent 的上限从 48 轮和 1800 秒改为 96 轮和 3600 秒。旧上限下有三次运行做完了工作却没有最终报告：登录用例 `create-project-login` 一次（时间上限），`create-project-login-split-coordinates` 两次（轮数上限）。放宽后，验收流程的登录阶段用了 107 轮和 1685 秒跑完，取消阶段在放宽后的上限下跑过两次（103 轮，1312 秒；Tooling 1.0.9 上 115 轮，3035 秒）；评测统计的轮数与轮数上限比较的并不是同一个数——Tooling 1.0.9 那次，取消阶段和只读评审用例按这个数分别是 115 轮和 36 轮，都超过了各自写的 96 和 16，仍然给出了最终报告。`create-project-login-split-coordinates` 按新上限跑过一次，在 Tooling 1.0.9 上：5 项检查全过，83 轮，1144 秒。此前的四个便携用例的 `timeout_seconds` 写明实际运行时用的 900 秒。

取消检查改为让拥有应用种子中全部权限的用户读回明细，因为登录阶段会按[权限模型](skills/fastddd-development/references/security-and-permissions.md)给详情接口加上该资源的 view 权限；第一次容器运行里让只持有 `order:item:cancel` 的用户读回时，这项检查没有通过。修改后的检查先在 Windows 11 上针对那次运行的取消改动跑过，取消改动应用在用同一套脚手架和模板生成的项目上，14 项全部通过。随后用提交后的用例和检查在容器里重跑完整流程，21 项独立检查全过；重跑那次的登录阶段没有给详情接口加权限，所以没有遇到这个冲突，登录阶段用了 37 轮和 247 秒，取消阶段 60 轮和 587 秒。

Tooling 1.0.9 上的容器运行用 0.3.1 的用例和检查各跑了一次：验收流程 82 分钟跑完并通过，独立检查 21 项全过（登录阶段 72 轮、1473 秒，取消阶段 115 轮、3035 秒，评审阶段 36 轮、321 秒）；`create-project-login` 5 项检查全过，83 轮，1502 秒；`create-project-login-split-coordinates` 5 项检查全过，83 轮，1144 秒；`create-project` 第一次 14 项过了 13 项，28 轮，171 秒，检查修正后 14 项全过，23 轮，173 秒。第一次没过的那一项 `compile-command` 用来确认代理运行了题目给出的编译命令。那条命令原文一字未改，只是写在第二行，第一行是进项目目录的 `cd <项目目录> || exit 99`；旧正则里 `mvn` 前面的 `\b` 在转义的换行之后不成立。在同一个容器里用探针确认过：三条命令（一行带 `cd`、分两行、不带 `cd`），旧正则只认出第一和第三条，修正后的三条都认出。编译是通过的（`compile.exit` 是 `0`，`compile.log` 里有 `BUILD SUCCESS`），读这两个文件的两项检查都过了。修正后的检查也接受 `mvn` 出现在行首；第二次运行在新容器里，代理把命令写在了一行。

评测覆盖实际创建项目、已有 PostgreSQL 库恢复、CQRS 只读评审、权限种子和架构设计。用 0.3.1 的技能和用例，五个便携用例在 Windows 11 上各用有插件臂（`--ablation none`）跑过一次：架构设计用例 24 项检查全过（33 轮，2878 秒），三个只读用例 8 到 20 轮通过；`existing-postgresql` 在那次运行里 900 秒超时、只走了 6 轮，紧接着单独重跑通过（18 轮，599 秒），所以它的上限改成了 1800 秒。用 0.3.0 的技能和用例，五个也各跑过一次并全部通过：四个只读用例 4 到 7 轮，架构设计用例 19 轮、673 秒。便携用例的两臂比较可运行 `claude plugin eval . --tag portable --allow-tools Write --no-publish`：其中四个只读，架构设计用例要写一份文档，需要 `Write` 授权；差值只反映结果评分。单独验收 Skill 是否触发时，加 `--ablation none` 运行有插件臂，使触发检查计入得分。`maven` 用例还需要 Shell 沙箱（Linux 需安装 bubblewrap 和 socat，或使用 WSL2；原生 Windows 没有）、JDK 21、Maven 3.9+，以及用例自身无法授予的两项权限（Shell 和 Maven 仓库域名，用镜像时换成镜像域名）：`claude plugin eval . --case create-project --allow-tools Bash "WebFetch(domain:repo.maven.apache.org)" --no-publish`。该用例检查生成的 POM、领域包、数据源和英文注释，通过 Maven 读取两个版本属性，并以退出码和日志验证编译，Maven 本地仓库为空时的下载时间计入用例超时。评审模型默认为 `haiku`，账号不可用时加 `--judge-model`。`review-cqrs` 的 `disallowed_tools` 需要 Claude Code 2.1.299 及以上版本。[Claude Code 插件评测](https://code.claude.com/docs/en/plugin-evals)

## 文档

- [FastDDD Framework](https://github.com/gallop/fastddd-framework) —— 指南在 `docs/` 下
- [FastDDD Tooling](https://github.com/gallop/fastddd-tooling) —— `init-project`、`generate-code`、`generate-doc`
- [Changelog](CHANGELOG.zh-CN.md) —— 各版本的改动

## 参与贡献

欢迎用中文或英文提交 issue 和 PR。[CONTRIBUTING.md](CONTRIBUTING.md) 列出了修改 skill 时应附带的检查；安全问题请按 [SECURITY.md](SECURITY.md) 反馈。

## 许可证

[Apache-2.0](LICENSE)
