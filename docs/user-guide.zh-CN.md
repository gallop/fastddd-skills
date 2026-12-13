# FastDDD Skills 使用指南

如果你第一次使用 FastDDD，从第 3 节开始，从空目录创建一个能登录的 `shop` 后端，再用两个独立会话实现和评审一项业务变更。如果你已有 FastDDD 项目，可直接进入[已有项目](#已有项目)或[只读评审](#5-只读评审业务变更)。新系统动工之前，先做[技术架构设计](#2-新系统先做架构设计)。

| 你要做的事 | 使用的 Skill |
| --- | --- |
| 新系统动工之前做技术架构设计：划分上下文，定模型、模块、数据、安全和配置，产出设计文档和 init-project 命令 | `fastddd-architecture-design` |
| 新建项目、选择模型和数据库、接通首次登录，或从已有表创建新项目 | `fastddd-init` |
| 在已有项目中新增接口、修改领域规则、排查权限，或评审差异 | `fastddd-development` |

## 1. 安装和确认

准备已配置可用模型的 Claude Code、JDK 21、Maven 3.9+，以及可访问 Maven Central 的网络或镜像。用 `mvn -version` 确认 Maven 实际使用 Java 21。本指南对应 FastDDD Framework `1.1.4`、Tooling `1.0.8`、Spring Boot `3.5.16`。

当 `gallop/fastddd-skills` 已对你的账号开放时，在 Claude Code 会话中执行市场安装命令。

```text
/plugin marketplace add gallop/fastddd-skills
/plugin install fastddd@fastddd-skills
```

如果你拿到的是本地检出或发布包，也可以进入其根目录，在终端运行以下命令。这个目录应包含 `.claude-plugin/marketplace.json`。

```sh
claude plugin marketplace add ./
claude plugin install fastddd@fastddd-skills --scope user
```

选择其中一种来源即可。新开 Claude Code 会话后，可在终端用 `claude plugin details fastddd` 确认插件包含 `fastddd-architecture-design`、`fastddd-init` 和 `fastddd-development`。其他 Agent 或手动安装见[安装说明](../README.zh-CN.md#安装)。[Claude Code 本地市场文档](https://code.claude.com/docs/en/plugins/create-marketplace)

## 2. 新系统先做架构设计

系统还不存在、手上有 PRD 或一份需求说明时，先让 `fastddd-architecture-design` 出设计，再按[第 3 节](#3-从空目录生成并验证登录)的方式创建项目。在一个可以写入的目录启动 Claude Code，附上 PRD 并提出请求：

```text
请基于 FastDDD 为这个系统做技术架构设计，PRD 见附件。
不要停下来等我确认：需要决定的地方由你决定，并在设计文档里写明理由。
```

你会拿到三样东西：`docs/architecture/` 下的设计文档（十三个章节，用你的语言写）、一条完整的 `init-project` 命令、一份分两组的验证清单。先看文档第 10 节的命令和第 11.1 节的清单：在终端执行这条命令，生成的项目应当能编译、能启动，并与文档第 2、5、8、9 节一致——POM 里的版本属性和模块、配置里的 `fastddd:` 块、启动类的名字。登录、权限、响应格式要等业务代码写完才能验证，清单把它们放在第 11.2 节。

两点提醒。命令里的 `artifactId` 是启动类的名字，不能和某个上下文生成的类同名，例如项目叫 `return-request-service` 而上下文叫 `return_request`，文档第 10 节会说明取名。设计只在脚手架生成的 POM 和配置之上列出要增补的内容，不另写一份去替换它们。

## 3. 从空目录生成并验证登录

在一个可以写入的空目录启动 Claude Code，把以下需求发给它。示例会创建 `shop/`，并使用 H2 进行本地开发。

```text
请在当前目录新建 FastDDD 后端 shop，Maven groupId 和 Java 基础包都用 com.example.shop。
使用富领域模型（RICH），创建 order_item 业务上下文，开发数据库用 H2。
请接通本地用户名密码登录，沿用脚手架系统表，实现登录、查询当前用户、刷新令牌，
并验证角色和权限控制。请实际生成项目并运行登录测试，只在隔离测试库创建测试账号。
完成后给出项目目录、测试命令和结果。
```

进入生成的 `shop/`，确认有 `pom.xml`、`src/main/java/com/example/shop/orderItem/domain/` 下的领域代码，以及从系统表加载用户的本地身份服务和加载角色、权限的权限服务——两份模板分别替换脚手架生成的 `AppIdentityService` 和 `AppPermissionService` 骨架。在终端独立执行下列命令，检查本次 Maven 退出码及 `target/surefire-reports/` 中的 `LocalRbacSmokeTest` 报告。模板预期 7 项通过，覆盖登录、用户信息、令牌刷新、错误密码、失效账号和权限变化。

```sh
cd shop
mvn "-Dtest=LocalRbacSmokeTest" "-DfailIfNoTests=true" test
```

这组测试通过 MockMvc 运行 Spring 应用和安全链。要验证实际服务器，请按[本地 RBAC 登录说明](../skills/fastddd-development/references/local-rbac-login.md)配置 `JWT_SECRET` 和 H2 测试账号，在应用模块目录用 `dev` profile 启动应用。H2 内存库会在每次启动时重新初始化，账号 SQL 文件放在模块目录并加入 `.gitignore`。

```sh
mvn "-Dspring-boot.run.profiles=dev" "-Dspring-boot.run.arguments=--server.address=127.0.0.1" spring-boot:run
```

在本机调用 `POST /api/auth/login`，发送包含 `username` 和 `password` 的 JSON。用响应 `data.accessToken` 作为 Bearer 令牌调用 `GET /api/auth/userinfo`，确认 `data.user.username` 是刚创建的用户。把登录返回的 `data.refreshToken` 放入 `POST /api/auth/refresh` 的 JSON 请求体 `refreshToken` 字段，确认响应有可用的 `data.accessToken`。再用错误密码验证登录响应体 `code` 为 `401` 且没有令牌。把服务器验证和 Maven 测试结果分别记录。

## 4. 实现取消订单明细

把通过测试的 `shop/` 保存成 Git 基线。在该目录启动新的 Claude Code 会话，提交下面的业务需求。

```text
请在当前 FastDDD RICH 项目中新增 POST /api/orderItems/{id}/cancel。
仅允许 created 明细取消并持久化为 cancelled，重复取消返回已取消的明细。
active 和 closed 返回 HTTP 400 及 ORDER_ITEM_NOT_CANCELLABLE，原状态保持不变。
成功后用原有详情接口也能读到 cancelled。
接口要求 order:item:cancel 权限，未登录返回 401，缺权限返回 403，
拒绝访问时保证数据保持原样。允许获得该权限的普通用户调用，并为 ADMIN 补齐权限种子。
请沿用现有分层和响应格式，在隔离 H2 中运行取消操作和原登录相关测试，并报告结果。
```

检查业务规则位于 `orderItem` 上下文的领域层，应用层负责写入流程，接口层声明权限。核对 `init-data.sql` 中的权限码与接口相同，并确认 `ADMIN` 的权限关联已增加。阅读新增测试，检查它们是否覆盖状态落库及回读、重复取消、非法状态、缺少权限时的数据状态。再从 `shop/` 执行 `mvn test`，核对 Surefire 报告中的新测试和原登录测试。

## 5. 只读评审业务变更

先确认 `git status --short` 和 `git diff HEAD` 所见范围。`git diff HEAD` 不包含未跟踪文件，评审时请附上相关新文件路径。另开 Claude Code 会话，在 `shop/` 发出下面的评审请求，也可以提供完整 diff 和必要的上下文。

```text
只读评审当前针对“取消订单明细”的实际工作区改动，包括相关的未跟踪文件。
这是由 init-project 生成的 FastDDD 1.1.4 RICH 项目，按业务上下文分层。
请核对状态规则、事务和落库、权限注解、权限种子和实际角色授权。
按严重程度列出问题，每条写明文件或符号、影响及修复建议。
没有发现问题时，请给出已核对的证据和未验证的行为。保持只读，不执行会写文件或改数据库的操作。
```

对照真实改动检查评审结论，例如在权限种子中找到 `ADMIN` 实际获得 `order:item:cancel` 的关联语句。涉及修复的结论可以另开实现会话处理，修复后重跑受影响的测试。

## 已有项目

- **已有 FastDDD 代码**。在项目根目录使用 `fastddd-development`，附上相关模块、变更范围、业务规则和验收条件。以项目现有布局为准，例如 `init-project` 的按业务上下文分层，或 `generate-code` 的 Flat CQRS。评审代码片段时，附上版本、所属层和关键依赖即可开始。
- **已有数据库表，要建新项目**。让 `fastddd-init` 在新的目标目录生成代码，用只读连接查看现有表。新模块的权限、表结构和数据变更通过项目已有迁移流程落实，避免对既有库重放全量初始化脚本。MySQL 和 PostgreSQL 应使用同引擎的隔离测试库再验证。见[数据库准备与代码生成](../skills/fastddd-init/references/database-setup.md)。

## 常见问题

| 现象 | 检查方法 |
| --- | --- |
| Claude Code 看不到 Skill | 用 `claude plugin details fastddd` 检查安装，确认当前会话加载了对应安装范围，然后重开会话。 |
| Maven 编译提示 `release version 21 not supported` | 检查 `mvn -version` 和 `JAVA_HOME`，确认 Maven 进程使用 JDK 21。 |
| 生成时打印 `目标 Framework 版本 … 未在兼容矩阵登记` | 只在 `-Dinit.fastdddVersion` 指定了插件没有登记的版本时出现。1.1.4 和 1.1.3 都已登记，按 README 的命令生成不会打印；去掉这个参数，或换成版本基线里的版本。 |
| Security 项目能编译但登录报错 | 先确认两个骨架类都被替换：`AppIdentityService` 还是脚手架原样时每次登录都返回 `认证失败`；`AppPermissionService` 还是脚手架原样时能登录，但角色和权限都是空的。每个 SPI 只能有一个实现类，多一个启动就报 `expected single matching bean but found 2`。再检查它们是否接入项目用户表、启动环境中的 `JWT_SECRET`、激活的 profile 及测试账号是否实际入库。 |
| H2 已成功启动，登录却返回 HTTP 200、响应体 `code: 401` | 检查密码和 BCrypt 哈希，并确认应用从包含 `local-dev-user.sql` 的模块目录启动。文件缺失时 `optional:` 配置会让应用正常启动。 |

插件维护者可以使用[完整验收流程](../evals/cancel-order-item/README.md)。它在 Linux 或 WSL2 中从自然语言重新生成项目，独立运行登录和取消操作测试，再对实际差异做只读评审。日常使用三个 Skill 时可以沿用本机 Claude Code 与 Maven 环境。
