# AGENTS.md

本文件是 `mcp` 服务的 AI 编码入口。AI 修改本项目代码前，必须先阅读本文件，再按任务风险阅读 `README.md` 和 `docs/ai-coding` 下的规范。

## Nacos 配置注释要求

- 新增或修改 Nacos 配置、模板、引导配置及渲染/发布工具前，必须阅读 [Nacos 注释与归类规范](docs/ai-coding/NACOS_COMMENT_SPEC.md)。
- 每个 dataId 写明职责、环境归属、消费者；每个可调参数写明用途、必要单位、格式、空值及开关影响。YAML 使用 `#` 注释，渲染结果必须保留说明。
- 注释整理保持键、类型、值、占位符和列表/import 顺序不变；发布前读回权威配置并备份，使用旧版本比对/CAS，发布后逐项读回。真实凭据不得进入 Git 或注释。
- 只处理明确授权的仓库及环境；Yudao 项目排除，不随本规范同步修改。

## GitHub 分支与交付管理

- 长期分支只保留 `main`，禁止删除或 force push，不再创建 `test`、`preprod`。新任务先核对仓库、HEAD、dirty、worktree 并 fetch，从最新 origin/main 建独立短分支；同一任务可核对后复用。
- 功能分支承载完整功能及测试、文档、契约、migration 和精确依赖；正式候选在最新 main 上独立验证完整功能与跨仓配套。
- 本任务短分支完整合入各仓 main、main 推送并远端读回、完整包含关系确认后才清理；保护 `main`、未合入或仍有唯一提交、dirty 及其他 worktree 使用中的分支，不用强删绕过保护。
- Git、验证、CI、制品、部署和真实验收分别取证；GitHub 不继承公司自动部署 lane。已授权 commit/push/merge 按当前任务完成，tag/发布/部署不从分支名推定授权。
- 命名、集成、清理、版本与交付按 `docs/ai-coding/BRANCHING_SPEC.md` 和 `VERSIONING_SPEC.md`，不使用旧 main-only 或 personal/dev 流程。
- 维护者本人，以及维护者本机用维护者账号运行的 Claude / Codex 会话，可以直接合并到 `main`：合并前本机验证命令全过，合并后看 CI，红了马上修。推送后读回精确提交的 CI 结论。
- 云端会话（`CLAUDE_CODE_REMOTE=true`，或会话里没有本机配置）只推会话分支，由维护者或本机会话合并。其他人的代码走 PR：CI 全绿、维护者审核批准、评审对话解决后再合并。代理不修改 ruleset 与仓库权限，除非用户当场明确要求。

## 项目定位

- 项目名称：`mcp`
- 项目类型：MCP 三方系统接入服务 / AI 工具接入中心
- 技术栈：Java 21、Spring Boot、Gradle、MyBatis-Plus、Nacos、Nacos AI Registry、Dubbo、`com:utils`、`com:rpc-api`
- 同级依赖：`../rpc-api` 提供跨服务 RPC 接口和 DTO 契约；`../utils` 提供公共响应、认证上下文、租户、多数据源和基础工具；`../gateway` 负责路由；`../ai` 和 `../ai-agent` 负责 AI 编排和模型执行；`../admin-web` 负责后台配置页面
- 核心风险：未复用统一鉴权（Keycloak 令牌经 utils 资源服务器校验）、工具越权调用、租户隔离失效、三方系统出站凭据泄露、AI 工具幻觉调用、SSRF、批量数据外发、调用审计缺失、Nacos AI Registry MCP Server / AgentCard 地址不可达

## 修改前阅读顺序

任何代码修改前必须先阅读：

1. `README.md`：确认当前 MCP 服务职责、接口范围、Nacos dataId、MCP Server / AgentCard 自动发布和验证命令。
2. `docs/ai-coding/README.md`：确认 AI 编码入口和阅读顺序。
3. `docs/ai-coding/AI_CODING_GUIDE.md`：确认执行步骤、注释规则、测试和安全要求。
4. `docs/ai-coding/AI_DIRECTORY_STRUCTURE_GUIDE.md`：确认 Java 微服务目录、测试、资源、文档和跨项目边界。
5. `docs/ai-coding/AI_COMMENT_STYLE_GUIDE.md`：确认注释规范、自解释优先、禁止注释掉死代码和排版要求。
6. `docs/ai-coding/AI_DESIGN_PATTERN_GUIDE.md`：确认 connector、adapter、strategy、registry、audit 等 MCP 设计模式边界。
7. `docs/ai-coding/BRANCHING_SPEC.md`：确认分支命名、短分支生命周期、release/hotfix、tag 和清理规则。
8. `docs/ai-coding/ENVIRONMENT_CONFIG_SPEC.md`：确认环境、Nacos namespace、Java profile 和前端边界。
9. `docs/ai-coding/VERSIONING_SPEC.md`：确认 `group = 'com'`、`version = '1.0.0'`、补丁递增和消费者同步规则。
10. `docs/ai-coding/RPC_API_CODING_SPEC.md`：涉及 Dubbo RPC provider、consumer、接口或 DTO 时必须阅读。
11. `docs/ai-coding/TESTING_SPEC.md`：确认 SpringBootTest、真实 HTTP 集成测试、三方系统 stub 和安全测试边界。
12. `docs/ai-coding/PROJECT_CODING_SPEC.md`：确认微服务分层、RESTful、权限、多租户、数据权限和 DDL 规范。
13. `docs/ai-coding/AI_ENGINEERING_GUARDRAILS.md`：确认风险分级、Definition of Done 和交付门禁。
14. `docs/ai-coding/SECURITY_CODING_SPEC.md`：涉及接口、权限、三方凭据、工具调用、数据隔离、脱敏、SSRF、上传下载、SQL 或测试安全时必须阅读。
15. `docs/ai-coding/UTILS_PUBLIC_SPEC.md`：涉及公共规范、错误码、数据库、乐观锁或 `utils` 能力时阅读。
16. `docs/ai-coding/NACOS_CONFIG_SPEC.md`：修改 Nacos 配置中心、AI Registry、共享 dataId 或 `application.yml` import 前必读。

## 个人公共库坐标

- 本仓仅依赖个人 `com:utils`（版本以 `build.gradle` 为准）与 `com:rpc-api:2.0.0`。公司同名制品使用 `com.kellen` group；即使远端 Maven 地址相同，也不能混用完整坐标。
- 跨仓同步禁止把公司 `com.kellen:utils` / `com.kellen:rpc-api` 坐标带回个人依赖或发布配置；不得因同名制品或共用仓库地址撤销 group 隔离。
- Java package 的 `com.kellen.*` 保持不变；Maven group 隔离不属于 Java 包名迁移。
- 凭据只从用户私有配置/环境变量读取，不复制进仓库；远端已存在或 metadata 曾列出的版本不覆盖。

## 项目边界

- `mcp` 负责 MCP 工具目录、三方系统连接器、工具调用编排、调用审计、限流、重试、Nacos MCP Server 发布和 AgentCard 发布。
- `mcp` 的入站认证统一由 utils 资源服务器负责：只收 Keycloak 签给受众 `github-mcp` 的 RS256 令牌，用户的权限码与活动租户经 `../user` 的业务上下文取得；受保护资源元数据（RFC 9728）用 Spring Security 内置实现。不得在本服务另写鉴权过滤器、HMAC 签名或 nonce 校验。
- `mcp` 不负责模型执行；模型执行继续在 `../ai-agent`，AI 编排和 AgentCard 消费继续在 `../ai`。
- `mcp` 不直接把三方系统密钥返回给 AI、前端或调用方；只暴露受控工具和稳定结构化结果。
- 新增 connector 时必须明确系统边界、鉴权方式、租户映射、权限码、数据范围、审计字段、超时、重试和降级策略。
- 新增业务表必须按 `docs/ai-coding/PROJECT_CODING_SPEC.md` 补齐公共治理字段；`version` 只做乐观锁，业务版本使用 `*_version` 命名。
- 公共响应、认证上下文、多租户、错误码和工具能力优先复用 `../utils`。
- 跨服务 Dubbo RPC 调用优先复用 `../rpc-api` 中的接口和 DTO，不在本服务复制契约。
- 新增本服务 OpenAPI 入口、调整服务前缀，或新增同级 Java 微服务需要接入网关时，必须同步检查 `../gateway` 的 Nacos `gateway-spring.yaml`；需要聚合到 Swagger UI 的服务要补业务路由和 `springdoc.swagger-ui.urls`，并验证对应网关文档路径与 `/swagger-ui/index.html`。
- 多个 MCP 功能默认继续放在当前 `mcp` 模块内，按工具、connector、credential、audit、job 分层；只有独立部署、安全隔离、资源瓶颈或生命周期明显不同才拆新服务。

## AI Registry 边界

- `mcp` 作为 MCP Server 生产端，默认 Server 名称为 `mcp`，通过 `mcp.server.registry.*` 自动发布到 Nacos MCP 管理。
- `mcp.server.registry.enabled=false` 时不发布 MCP Server；本地编译和单元测试默认关闭。
- MCP Server 使用 `mcp-streamable`；显式 public-base-url 时宣告受控网关地址，空值兼容 REF 服务发现。Java 微服务不要配置成 Stdio。
- MCP Server 的工具清单、JSON Schema 和协议路径属于代码契约；Registry 版本由 BuildProperties 与规范化内容摘要自动生成，启停和受控 endpoint 地址放 Nacos。
- `mcp` 作为工具接入 AgentCard 生产端，默认 Agent 名称为 `mcp-tool-agent`。
- `mcp.agent.registry.enabled=false` 时不连接 Nacos AI Registry，便于本地编译和测试。
- AgentCard 地址必须是 `ai` / `ai-agent` 所在网络可达地址；容器部署应显式配置 `mcp.agent.registry.advertise-host` 和必要的端口。
- AgentCard 内容或稳定地址变化时自动生成新内容修订；同内容重启不增版，旧制品不抢占较新 latest，发布后读回核对；不要求手工递增旧 card-version 配置。
- Nacos AI Registry 只保存工具发现元数据，不保存三方系统真实凭据、OAuth token 或业务密钥。

## AI 工程门禁

- 工具调用、统一鉴权复用、出站 connector 凭据、批量同步、导入导出、Webhook、跨租户查询、MCP Server 发布和 AgentCard 发布默认中高风险。
- 新增或修改功能前，必须按 `AI_AUTOMATION_WORKFLOW.md` 整理需求说明、验收标准和开发手册。
- 完成后必须按 `docs/ai-coding/AI_ENGINEERING_GUARDRAILS.md` 做风险分级、Definition of Done、测试证据、安全检查、风险和回滚说明。
- 涉及当前用户上下文、租户、数据权限、统一鉴权与受保护资源元数据、出站三方凭据、Webhook、SSRF 或批量外发时，必须有针对性测试或清楚说明未验证项。
- 测试分层按 `docs/ai-coding/TESTING_SPEC.md` 执行；核心工具调用不能只靠 mock 或纯对象断言，必须补 Spring Boot 级别测试或三方系统 stub 测试。
- 测试必须稳定可重复，按 `docs/ai-coding/TESTING_SPEC.md`「测试稳定性」：不依赖时序、连接复用或执行顺序；偶发失败按缺陷处理，不用重试、跳过或删除测试掩盖。

## 多智能体协作规则

- 子智能体可以并行分析 Controller、Service、connector、credential、audit、DDL、admin-web 调用、gateway 路由和 Nacos 配置。
- 不允许多个 worker 同时修改同一核心 connector、凭据解析逻辑、权限规则、审计表或 DDL 脚本。
- 表结构只由本服务 `src/main/resources/db/migration` 的 Flyway 迁移管理；已提交的迁移文件不修改，改结构只新增 `V<下一个>__<说明>.sql`；新库保持空库，由服务首次启动时的 Flyway 建表，不手工执行任何公共脚本。Seata AT 的 `undo_log` 在 `V1__baseline.sql` 里；数据源块固定 `spring.datasource.dynamic.seata: true`，不设总开关；建池时 Seata AT 代理就检查该表，utils 在创建任何 Bean 之前先执行 Flyway 迁移，新空库首次启动即建出该表。
- 最终工具权限、凭据边界、租户隔离、AI Registry 注册和测试结论必须由主智能体统一判断。

## 验证命令

按风险选择验证：

```bash
./gradlew clean compileJava -x test
./gradlew test
bash scripts/check-secrets.sh
```

涉及 `rpc-api` 契约、三方系统 connector、MCP Server、AgentCard、权限或数据权限时，还需要说明契约编译、接口验证、数据库验证、Nacos/网关路由验证、AI Registry 读写验证或依赖外部环境的未验证项。

## 禁止事项

- 禁止信任 AI、前端或三方系统传入的当前用户、租户、权限、工具 allowlist 和凭据字段。
- 禁止在 MCP 内重复实现入站鉴权；外部系统调用 MCP 的身份统一由 Keycloak 签发、utils 资源服务器校验，权限码由 `user` 给出。
- 禁止把出站三方系统 API key、OAuth token、refresh token、Webhook secret、签名密钥、数据库密码或 Nacos 密码写入仓库、README 示例或测试数据；唯一的例外是引导配置 `application-prod.yml` 里 Nacos 的地址、账号与口令缺省值（维护者 2026-12-25 定），别处不许出现。
- 禁止把三方系统原始响应、敏感字段、完整认证头、完整 URL 查询串、患者/用户隐私数据直接写入日志或返回给 AI。
- 禁止让工具参数直接决定服务端访问的任意 URL；所有 connector 目标必须来自受控配置，防止 SSRF。
- 禁止写死测试用户、测试租户、三方系统地址、Nacos 地址或本机路径。
- 禁止 AI 触碰真实密钥/凭证（疑似密钥只能告警，由项目负责人处理）；配置中心结构性调整（dataId 拆分/合并、import 顺序、`${}` 引用、Nacos 接入地址、namespace/group）允许 AI 自主完成，但必须保值不改值，不得擅自变更生产业务配置的实际取值。
- 禁止在当前服务复制 `utils` 公共工具源码或 `rpc-api` 契约源码；业务 RPC 契约缺失时回到真实 `../rpc-api` 实现，公共能力缺失时先评估是否应回到 `../utils` 实现。
