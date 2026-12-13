# Glossary (English ↔ Chinese term mappings)

Authoritative term mappings for rendering Chinese deliverables from the English references and template. When producing a Chinese architecture design document (or any Chinese user-facing output), use the Chinese column consistently. Keep the "keep as-is" terms untranslated in both languages.

## Core DDD terms

| English | Chinese | Notes |
|---|---|---|
| bounded context | 限界上下文 | |
| aggregate / aggregate root | 聚合 / 聚合根 | |
| entity | 实体 | |
| value object | 值对象 | |
| domain event | 领域事件 | |
| domain model | 领域模型 | |
| rich model (充血模型) | 充血模型 | "RICH" stays as RICH in both |
| anemic model (贫血模型) | 贫血模型 | "ANEMIC" stays as ANEMIC in both |
| domain layer | 领域层 | |
| application layer | 应用层 | |
| interfaces layer | 接口层 | |
| infrastructure layer | 基础设施层 | |
| repository | 仓储 | Repository 接口/RepositoryImpl 类名不译 |
| repository trio | 三件套 | Repository interface + Converter + RepositoryImpl |
| application service | 应用服务 | |
| shared components | 共享组件 | |
| shared domain service | 共享域服务 | |

## Architecture & design terms

| English | Chinese |
|---|---|
| technology baseline | 技术基线 |
| module selection | 模块选型 |
| security topology | 安全拓扑 |
| dependency DAG | 依赖 DAG |
| acyclic | 无环 |
| dual-track mixing | 双轨混合 |
| scaffold / scaffolding | 脚手架 |
| verification gate | 验证门禁 |
| deliverable | 交付物 / 交付物清单 |
| interview checklist | 访谈清单 |
| decision record | 决策记录 |
| implementation constraints handoff | 实现约束交棒 |
| architecture self-check | 架构自检 |
| non-functional constraints | 非功能约束 |
| scenario | 场景 |
| actor | 角色 |
| end / multi-end | 端 / 多端 |
| core scenario | 核心场景 |
| data entity | 数据实体 |
| context inventory | 上下文清单 |
| channel division | 通道划分 |
| dependency matrix | 依赖矩阵 |
| version governance | 版本治理 |
| orchestration | 编排 |
| architecture decisions | 架构决策 |
| structural reservations | 结构预留 |

## Data & ID terms

| English | Chinese |
|---|---|
| primary key strategy | 主键策略 |
| optimistic lock | 乐观锁 |
| logical delete | 逻辑删除 |
| audit fields | 审计字段 |
| snowflake ID | 雪花 ID |
| precision loss | 精度丢失 |
| table prefix | 表前缀 |
| database type | 数据库类型 |
| connection pool | 连接池 |
| table inventory | 表清单 |

## Security & permission terms

| English | Chinese |
|---|---|
| authentication | 认证 |
| authorization | 鉴权 |
| channel (JWT channel claim) | 通道 |
| public list / permit-all list | 放行清单（白名单） |
| permission-code plan | 权限码规划 |
| generic write endpoints | 通用写端点 |
| permission code | 权限码 |
| read code (`…:view`) | 读码 |
| write code (`…:<operation>`) | 写码 |
| sensitive API | 敏感 API |
| audit decision | 审计决策 |
| own SSO | 自有 SSO |
| revocation store | 吊销存储 |

## Config & capability terms

| English | Chinese |
|---|---|
| opt-in switch | opt-in 开关 |
| silent degradation | 静默降级 |
| capability | 能力 |
| environment variable placeholder | 环境变量占位符 |
| configuration baseline | 配置基线 |
| connection configuration | 连接配置 |
| response wrapper | 响应包装 |
| system tables | 系统表 |
| POM additions | POM 增补项 |
| reconciliation | 一致性核对 |
| liveness | 存活探测 |
| startup class | 启动类 |
| Incubating | 孵化中 |

## Terms kept as-is in both languages

Product, library, and tool proper nouns (e.g. MySQL, PostgreSQL, H2, Druid, Jackson, BCrypt, Lombok, Tomcat, Micrometer, Swagger / Knife4j, PRD) stay as-is in both languages even when not listed below.

Outbox, CQRS, DAG, DTO, PO, Mapper, Converter, BOM, JWT, SSO, HMAC, RBAC, SPI, CORS, Prometheus, Meilisearch, RocketMQ, Caffeine, Redis, MyBatis-Plus, Spring Boot, Maven, JDK, init-project, generate-code, snake_case, kebab-case, `-Dinit.*`.
