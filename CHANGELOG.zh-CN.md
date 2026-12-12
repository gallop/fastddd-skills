# Changelog

[English](CHANGELOG.md) | **简体中文**

本文件记录 `fastddd` 插件的所有显著变更，格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

---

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
