# Changelog

[English](CHANGELOG.md) | **简体中文**

本文件记录 `fastddd` 插件的所有显著变更，格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

---

## [未发布]

### 变更
- **`fastddd-init` 的 `post-generation.md`**：删掉两段只对 Tooling 1.0.8 及更早生成的项目成立的说明——手工加两个版本属性的那一段，以及 `init-data.sql` 在 PostgreSQL 上执行失败、或第二次执行失败的那条 FAQ。“`log4j-bom.version` 在 Boot parent 下不起作用”这一句保留，挪到了讲需要别的版本的那一段。

## [0.3.1] - 2026-12-16

基线升到 Tooling 1.0.9，Framework 仍是 1.1.4。Tooling 1.0.9 改了 `init-project` 生成的内容，也改了 `generate-code`、`generate-doc` 读表的方式，所以三个技能里的相关陈述都在它上面重新核对过。跑了什么、哪些没有跑，见 README 的[版本基线](README.zh-CN.md#版本基线)一节。

### 变更
- **版本基线**：所有版本号、插件坐标、评测用例和 README 版本表都改为 Tooling 1.0.9。
- **`init-data.sql` 用生成原样即可执行**：数据库指南里的方言修正去掉了——脚本按数据库各写一份，在 MySQL、PostgreSQL、H2 上都可以重复执行。它给每个上下文建一张示例业务表；H2 项目在开发环境启动时执行它（RICH 项目连同新增的 `schema.sql`），所以表建好之后业务接口就能用。登录参考里的 `application-dev.yml` 片段只加账号文件。
- **PostgreSQL 上留一处修改**：生成的脚本仍把 `sys_audit_log.success` 写成 `SMALLINT`，而框架写入的是布尔值；改成 `BOOLEAN DEFAULT TRUE` 之后审计行才存得进去。
- **生成项目 POM 里的版本**：Tooling 1.0.9 生成的 POM 自己钉住了 Jackson 2.21.5 和 Log4j2 2.25.5，0.3.0 的那段说明换成现在的写法，设计文档不再另加这两个属性。
- **三种输入让构建失败**：`init.idStrategy` 不是 `AUTO`、`ASSIGN_ID`、`INPUT`、`NONE` 之一，启动类和上下文生成的类同名，`init.contexts` 里两个名字只差大小写——这三种都在生成之前让 `init-project` 失败。技能改写成报错信息，不再写以前引起的后果。
- **名字以 s 结尾的上下文的接口路径**：`after_sales` 对应 `/api/afterSales`；脚手架参考写明了这条规则。
- **`generate-code`、`generate-doc` 只读一个库**：MySQL 上读 JDBC URL 里写的那个库，不再需要 `nullCatalogMeansCurrent=true`；URL 里没写库名时不限库。系统表按所在位置判断，所以 `sys_user` 这类表会写进文档，`fastdoc.tablePattern` 也生效了。PostgreSQL 仍然读整个库的所有 schema。
- **权限一致性测试模板**：`fastddd-development` 技能的模板能读 Tooling 1.0.9 为 PostgreSQL 和 H2 写出的种子，即 `INSERT … SELECT * FROM (VALUES …) AS seed WHERE NOT EXISTS (…)`；此前在这样的项目上它报 `Cannot read permission seeds`。其他往 `sys_permission` 插入的 `INSERT … SELECT` 仍然拒绝。
- **评测用例**：在 0.3.1 的技能上，五个 portable 用例带技能的一臂都通过（Windows 11，Claude Code 2.1.347）：`architecture-design` 24 项检查全过，四个只读用例也通过。其中 `existing-postgresql` 在第一次运行里 900 秒超时，紧接着单独重跑通过，所以它的上限现在是 1800 秒。Linux 容器里，`create-project-login` 和 `create-project-login-split-coordinates` 各 5 项检查全过（各 83 轮），验收流程 21 项独立检查全过；`create-project` 先是 14 项过了 13 项，`compile-command` 检查修正后 14 项全过。
- **`create-project` 评测**：代理把编译命令写在 `cd` 的下一行时，`compile-command` 检查也能认出它。正则作用在调用的 JSON 形式上，换行在那里是 `\n` 两个字符，`mvn` 前面的 `\b` 在那里不成立；编译结果本来就是按文件评的。
- **README 和使用指南**：使用指南里的版本改为 Tooling 1.0.9；验证清单里的每一项都在 Tooling 1.0.9 上重跑过，最后一项在 Linux 容器里。

### 已知问题
- PostgreSQL 上，一张表同时存在于多个 schema 时，`generate-doc` 只出一份文档且只列其中一个 schema 的列，`generate-code` 把它们合并成一个类。修复在 Tooling 仓库。
- 生成的 `sys_audit_log.success` 在 PostgreSQL 上是 `SMALLINT`，框架的审计行存不进去。修复在 Tooling 仓库。

---

## [0.3.0] - 2026-12-13

插件加入第三个技能：`fastddd-architecture-design` 在项目还不存在时设计系统，并把它的 `init-project` 命令交给 `fastddd-init`。版本基线不变，仍是 Framework 1.1.4 / Tooling 1.0.8。跑了什么、哪些没有验证，见 README 的[版本基线](README.zh-CN.md#版本基线)一节。

### 新增
- **`fastddd-architecture-design` 技能**：根据 PRD 或访谈把系统划分成限界上下文，确定模型策略、模块、数据与主键、安全拓扑、可选能力和配置基线。交付十三节的设计文档、与文档一致的 `init-project` 命令，以及分两组的验证清单——脚手架生成后就能过的，和实现之后才能过的。技能停下来确认三次；要求不打断时，它自己决定。与另外两个技能重叠的地方以它们为准，并链接过去。它自己补的是设计阶段、脚手架之前必须知道的事：上下文名和 `artifactId` 各自生成什么，哪些模块有开关、其余的代价是什么，生成的 POM 和配置里有什么。
- **这个技能的评测用例**：`architecture-design` 对运行写出的文件评分——命令的参数、五个模块开关、命名规则、文档的结构。它不执行任何东西，需要 `--allow-tools Write`。完整跑过两次，都是 24 项检查全过（Windows 11，Claude Code 2.1.346：用这个版本的技能和用例是 19 轮、673 秒，最后几处修改之前是 12 轮、279 秒）；此前有一次运行停在了服务商的用量上限上。
- **生成项目里 Jackson 和 Log4j2 的版本**：`post-generation.md` 写明 Tooling 1.0.8 生成的 POM 只钉了 Tomcat 和 Commons Lang，它的注释提到了一个文件里并没有导入的 BOM，用哪两个属性把 Jackson 升到 2.21.5、Log4j2 升到 2.25.5（框架 BOM 受管的版本），以及改为导入框架 BOM 时解析到的也是这两个版本。`fastddd-init` 在给出命令时和生成项目之后各用一句话提到它；设计技能的基线让设计文档把这两个属性列为 POM 增补项。

### 变更
- **README、使用指南和 CONTRIBUTING**：增加“设计系统”一节和“三个技能如何配合”一节；插件的描述写明三个技能；CONTRIBUTING 列出设计技能的陈述应附带的检查，以及它的验收怎么做。
- **README 的版本基线**：一段说明为设计技能跑过什么、没有验证什么。

### 已知问题
- 评测用例不保留它评过的文档，并且完整跑过两次。设计技能的陈述另外在两份设计上核对过，它们的命令都执行、编译并启动了。
- Tooling 1.0.8 生成的每个项目里，Jackson 是 2.21.4、Log4j2 是 2.24.3，直到手工加上这两个属性，或者导入框架的 BOM。修复在 Tooling 仓库。
- 设计技能没有验证的：identity 模块打开后的状态；AI starter 带模型依赖；PostgreSQL 16；Redis 和 Meilisearch 两个后端；`rocketmq` 传输；逗号分隔的 CORS 列表能否绑定，以及 `fastddd.security.cors.dev-disable-cors` 的实际效果；所有需要业务代码和登录才能验证的门禁。

## [0.2.0] - 2026-12-12

基线升到 FastDDD Framework 1.1.4 和 Tooling 1.0.8（Spring Boot 3.5.16），原来是 1.1.3 和 1.0.7。插件只陈述这一套基线，不保留旧版本的内容。跑了什么、哪些没有验证，见 README 的[版本基线](README.zh-CN.md#版本基线)一节和 [PR #1](https://github.com/gallop/fastddd-skills/pull/1)。

### 变更
- **版本基线**：所有版本号、插件坐标、评测用例和 README 版本表都改为 1.1.4 / 1.0.8。
- **本地登录**：1.1.4 会生成身份和权限两个骨架，所以本地登录参考（`local-rbac-login.md`）改为讲两份模板（`AppIdentityService` 和新增的 `AppPermissionService`），并说明两份都要替换。参考里写明了 H2 脚手架的 `init-data.sql` 需要的两处修正，以及登录、用户信息、刷新、登出各返回什么。
- **令牌行为**：按真实 HTTP 运行结果写的。刷新接口只读 body 里的 `refreshToken`，每个 refreshToken 只能用一次；登出吊销请求头里的 accessToken 和 body 里的 refreshToken；吊销记录默认只在 JVM 内存里，重启或换实例后失效，应用可以提供自己的 `JwtTokenRevocationStore` bean。
- **接口文档**：按 1.1.4 / 1.0.8 重写——两个页面开箱即可用（security 开关均可）、开关及其别名、配置矛盾时的启动检查。
- **其余按新版本核对过的行为**：响应格式与异常映射、默认公开地址（14 项）、事件与审计、权限检查提示、认证矩阵告警、`generate-doc` 范围、PostgreSQL schema 与保留字。
- **README、使用指南和 CONTRIBUTING**：验证范围改为“跑了什么 / 没跑什么”的清单；新增两条 FAQ；新增“框架或工具发新版时的检查清单”。
- **评测上限**：`create-project-login`、`create-project-login-split-coordinates` 和 `cancel-order-item` 给 agent 的上限从 48 轮 / 1800 秒改为 96 轮 / 3600 秒；四个便携用例写明 `timeout_seconds: 900`。

### 修复
- **验收工具链**：`prepare_maven` 原来只拷 `bin`、`boot`、`lib`，而 Maven 3.9 的 `bin/m2.conf` 要加载 `${maven.conf}/logging`，`./eval-mvn` 一启动就以退出码 100 失败。现在 `conf` 目录也一起拷。
- **取消检查的读回**：`OrderItemCancellationTest` 原来让只持有 `order:item:cancel` 的用户读回已取消的明细；登录阶段给详情接口加上该资源的 `…:view` 权限后，这个用户读到的是 403。现在读回由角色拥有种子中全部有效权限的用户完成，检查相应改名。

### 新增
- 本修改日志，中英文各一份。

### 已知问题
- `create-project-login-split-coordinates` 没有按新上限跑过。它在 48 轮上限下跑过两次，都做完了工作但没有最终报告。
- 修改后的读回检查只在替代项目上遇到过加了权限的详情接口。重跑验收流程时，登录阶段没有给详情接口加权限，这个冲突没有出现。
- 没有验证的：Oracle 和 SQL Server 数据库；缓存、搜索、监控模块对接外部服务；knife4j Basic 认证和界面设置的实际效果；Docker 镜像构建。

## [0.1.0]

首次发布：`fastddd-init` 和 `fastddd-development` 两个技能，基于 Framework 1.1.3 / Tooling 1.0.7。这个版本没有打标签。
