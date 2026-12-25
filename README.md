**[在线体验 Interview Craft](http://118.195.128.51/)**

# Interview Craft（面试助手）

面向小白的全栈技术学习 + 面试训练工作台。一个仓库装下完整闭环：**后端技术知识学习 → Markdown 题库导入 → 私有/公共题库与 RBAC 审核 → 固定 10 题模拟面试（服务端计时）→ AI/规则复盘 → 学习进度与历史**。

后端是 Java 21 + Spring Boot 3.4.7 的独立服务（REST API），前端是 React + TypeScript + Vite 单页工作台，二者经 `/api` 代理联调；部署形态为 Docker Compose（MySQL/Redis/Kafka/Canal/可选 ES + Nginx 前端）。

> 本 README 是一份"能力包装"文档：把已实现的技术能力翻译成面试官/简历筛选者能快速看懂的内容。**全部内容基于真实代码与本地实测，不夸大**；未点亮的能力（阿里云 OSS、Docker Compose 全栈编排）在文末"已知限制与演进方向"中如实标注。

![工作台总览（demo 模式运行截图）](docs/screenshots/overview.png)

## 目录

- [技术栈（徽章式清单）](#技术栈徽章式清单)
- [亮点速览](#亮点速览每条都可展开讲)
- [架构总览](#架构总览)
- [核心设计决策](#核心设计决策为什么这么做)
- [目录结构](#目录结构)
- [怎么跑](#怎么跑)
- [API 一览](#api-一览)
- [已知限制与演进方向](#已知限制与演进方向如实标注)

---

## 技术栈（徽章式清单）

| 领域 | 技术 |
| --- | --- |
| 语言 / 构建 | Java 21（JDK 24 编译，`--release 21` 目标）· Maven |
| 框架 | Spring Boot 3.4.7 · Spring MVC · Spring Security · Spring Data Redis · Spring Kafka · WebFlux（WebClient 非阻塞调用 DeepSeek，SSE 由 MVC SseEmitter 提供） |
| 数据访问 | MyBatis 3.0.3 · MySQL 8.0（本地真实运行 8.0.35，Compose 镜像 8.0.39）· schema.sql 唯一可信源 |
| 认证安全 | JWT（jjwt 0.12.5）access + refresh 轮换 · BCrypt · Spring Security RBAC（`@PreAuthorize`） |
| 缓存 | Caffeine 3.1.8（默认 L1）· Redis（可选 L2，版本号失效） |
| 消息 | MySQL Outbox（`outbox_events` 表）· Kafka 中继（可选）· Canal binlog 桥接（可选） |
| 搜索 | Elasticsearch 8.15.3（BM25 全文检索，可完全禁用降级 Noop） |
| AI | DeepSeek（流式 SSE + 非流式，可选）· 未配置时 Demo 规则降级 |
| 简历 | PDFBox 2.0.31 文本提取 · 阿里云 OSS 存原文（可选） |
| 运维 | Spring Boot Actuator（health/info/metrics）· demo 模式全内存离线可跑 |
| 测试 | JUnit 5 + Mockito（24 个单元测试，`mvn test` 全绿） |
| 前端 | React + TypeScript + Vite · 经 `/api` 代理联调 · Nginx 生产反代 |

---

## 亮点速览（按系统/机制组织，每条都可展开讲）

- **面试系统（并发排他）**：MySQL 用户行锁（`SELECT ... FOR UPDATE`）+ 生成列唯一索引 + **Redisson 分布式锁**三重防线，任何并发路径下每用户仅一场进行中面试。**行锁 + 唯一索引 + 分布式锁**
- **面试系统（服务端计时）**：开题/截止时间以服务端 `opened_at` 为准，1s 定时清扫自动结算超时题，浏览器断线/改时钟均无法作弊，迟到提交被条件更新挡掉。**服务端权威计时**
- **事件系统（Outbox）**：领域事件与业务同事务写 `outbox_events`，Kafka 中继发送成功才标 PUBLISHED、失败保留 PENDING 重试。**Outbox 模式（至少一次投递）**
- **事件系统（CDC 旁路）**：Canal 伪装从库订阅 MySQL ROW binlog，业务零侵入捕获全库变更并转发 Kafka。**binlog 旁路（Change Data Capture）**
- **认证系统**：JWT 双令牌，refresh 仅存 SHA-256 哈希 + 单次使用轮换，即时吊销。**双令牌 + 哈希存储 + 轮换**
- **缓存系统**：Caffeine L1（进程内、零依赖）+ Redis L2（可选），版本号失效策略写后自增、天然失效全部列表缓存，Redis 故障自动回退。**两级缓存 + 版本号失效**
- **搜索系统**：ES BM25 全文检索（审核通过才入索引），可完全禁用降级 Noop 且健康检查不误报。**BM25 + 可降级**
- **AI 系统**：DeepSeek 流式 SSE 生成讲解/评分/复盘，AI 不可用时自动退回确定性规则输出。**流式 + 规则降级**
- **内容治理**：题库 DRAFT → PENDING → APPROVED/REJECTED 状态机，编辑自动回草稿、驳回必填原因、越权写在 SQL 条件里。**RBAC 审核状态机**
- **快照设计**：每道面试题存题目/答案/讲解快照，题库后续修改不影响历史复盘。**面试快照**
- **离线演示**：`APP_DEMO_MODE=true` 全内存运行同一套状态机代码，不依赖任何外部服务 5 分钟跑通闭环。**同代码双模式**

每条的"背景 → 方案 → 效果"讲稿见 [docs/TECHNICAL_HIGHLIGHTS.md](docs/TECHNICAL_HIGHLIGHTS.md)。

---

## 架构总览

```
浏览器（React + TS 工作台）
  · 开发：Vite dev server（:5173），/api 代理到后端
  · 生产：Nginx 容器反代 /api → backend:8080
                │
                │ HTTP/JSON（REST）+ SSE（/api/ai/stream）
                ▼
┌───────────────────────────────────────────────┐
│ web 层（Controller）                           │
│ Auth / Question / Interview / Ai / Resume /    │
│ Search / TechKnowledge / Progress             │
│ JwtAuthenticationFilter + @PreAuthorize(RBAC)  │
└───────────────────────┬───────────────────────┘
                        ▼
┌───────────────────────────────────────────────┐
│ service 层（业务核心 + 安全 + 缓存）            │
│ InterviewService 面试状态机（行锁 + 超时清扫）   │
│ QuestionService 题库 CRUD / 导入 / 审核状态机   │
│ UserService / SessionService / ProgressService │
│ QuestionCache：Caffeine L1 + Redis L2（可选）   │
│ OutboxEventService：事务内写领域事件            │
└───────────────────────┬───────────────────────┘
                        ▼
┌───────────────────────────────────────────────┐
│ repository 层（MyBatis Mapper / XML）          │
└───────────────────────┬───────────────────────┘
                        ▼
┌───────────────────────────────────────────────┐
│ MySQL 8 · interview_assistant（14 张表）        │
│ schema.sql 唯一可信源 · 行锁 for update         │
└───────────────────────────────────────────────┘

集成（单机已点亮实测，未点亮时对应 Noop 实现，零依赖）：
  ┌──────────────┐   ┌───────────────┐   ┌─────────────────────┐
  │ Redis ✅     │   │ Kafka ✅      │   │ Elasticsearch ✅     │
  │ 分布式锁已验 │   │ Outbox 中继    │   │ BM25 全文检索        │
  │ L2 缓存可选  │   │ KAFKA_ENABLED │   │ ELASTICSEARCH_ENABLED│
  └──────────────┘   └───────┬───────┘   └─────────────────────┘
                             │
                    ┌────────┴────────┐
                    │ Canal ✅ binlog │
                    │ → Kafka 桥接     │
                    └─────────────────┘
  ┌──────────────┐   ┌─────────────────┐   ┌──────────────┐
  │ DeepSeek ✅  │   │ 阿里云 OSS      │   │ SMTP ✅      │
  │ 流式 SSE     │   │ 简历原文存储     │   │ 审核通知     │
  │ DEEPSEEK_ENABLED │ (未点亮)       │   │ SMTP_ENABLED │
  └──────────────┘   └─────────────────┘   └──────────────┘
  ✅ = 单机真实点亮并端到端验证（详见"已知限制"）；未标 = 代码完整待配置
```

更细的分层说明、模块职责与四条核心调用链（登录 / 导入审核 / 面试全流程 / 搜索）见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 核心设计决策（为什么这么做）

**① 面试排他：用户行锁 + 生成列唯一索引双保险**
一个用户同时只允许一场进行中的面试。方案是两重防线：应用层在事务内先 `SELECT id FROM users WHERE id=? FOR UPDATE` 拿到用户行锁，串行化同一用户的所有面试操作（跨实例也生效）；数据库层用生成列 `active_user_id = CASE WHEN status='IN_PROGRESS' THEN user_id END` 上的唯一索引兜底，任何绕过应用层的并发写入都会撞唯一键失败。锁粒度是"用户"而非"面试"，因为面试是按用户串行的，代价最小、语义最直接。

**② 服务端权威计时（不信任浏览器时钟）**
每道题的开题时间 `opened_at` 由服务端写入（首题=面试开始时间，后续题=上一题结算时间）。后端定时任务（1s 一次）扫描超时题目，写空答案并推进；每次请求也先做同样检查。这样浏览器断线、刷新、改本地时钟都无法作弊，迟到的答案请求会被 `answered_at IS NULL` 条件更新挡掉，保证结算一致性。

**③ Outbox 事务性事件（至少一次投递）**
领域事件和业务数据在同一 MySQL 事务里写入 `outbox_events`，杜绝"业务成功但事件丢失"。Kafka 中继轮询 PENDING 行，发送成功才标记 PUBLISHED，失败保留 PENDING 并累计重试次数——天然"至少一次投递"。事件消费端需幂等（当前架构里事件是下游扩展的入口，如索引/统计）。

**④ Refresh Token 单次使用 + 哈希存储**
refresh 令牌是长期凭证，明文落库风险高：库中只存 SHA-256 摘要。每次刷新先吊销旧令牌再签发新令牌（轮换），任何一枚 refresh 令牌只能用一次；配合 access 短 TTL（15 分钟）降低泄露窗口。Redis 只是可选加速层，MySQL 始终是权威存储，重启不丢会话。

**⑤ 两级缓存：Caffeine 默认 + Redis 可选**
题库读取是热点路径。Caffeine 进程内缓存无需任何外部服务、demo 模式立即可用；Redis 作为可选的第二级，多实例共享。失效用"版本号"策略：写操作把全局版本号 +1，列表缓存键带版本号，天然失效所有用户列表，不用枚举 Redis key；Redis 不可用时自动回退 Caffeine/DB，缓存故障不阻断业务。

**⑥ ES 可降级（Noop 不误报）**
搜索是增强能力而不是核心路径。`ElasticsearchRestClientAutoConfiguration` 被显式排除，仅当 `ELASTICSEARCH_ENABLED=true` 才创建客户端；关闭时注入 `NoopVectorIndexService`，所有索引/搜索调用变成空操作，Actuator 健康检查也不会因为本地没有 ES 而报 DOWN。索引写入是 best-effort（失败只记日志），并提供管理员 reindex 回填。

**⑦ 审核状态机保证公共内容质量**
公共题库面向所有人，质量必须可控。题目归属原作者，编辑即退回私有 DRAFT，发布只是提交审核（PENDING），管理员 APPROVED 才公开、REJECTED 必填原因；改回公共必须重新走审核。授权边界写在 SQL 条件里（`update ... where id=? and owner_id=?`），即使并发请求也无法越权编辑。

**⑧ demo 模式离线可跑**
所有 Service 都有 `demoMode` 分支：内存 Map 存储 + 同一套业务逻辑。`APP_DEMO_MODE=true` 时不需要 MySQL/Redis/Kafka/ES 任何服务即可演示完整闭环（demo 账号 `admin@example.com` / 密码 `admin123`，仅本地演示）。这让新同学 5 分钟上手、CI 也能无依赖跑冒烟，同时生产模式的行为与 demo 模式共享同一状态机代码，不会出现两套逻辑漂移。

---

## 目录结构

- `backend/`：Java 21 + Spring Boot 3.4.7 后端（web/service/security/repository/integration/config/cache 分层）。
- `frontend/`：React + TypeScript + Vite 工作台（登录/题库/导入/面试/复盘/历史/管理/搜索/语音/主题/收藏）。
- `infra/`：Docker Compose 部署、`schema.sql`（唯一可信源）、`seed.sql`（预置技术知识与面试题）、Canal 配置、`.env.example`。
- `docs/`：能力包装文档（架构 / 技术亮点 / 演进路线）与截图。
- `.codex/skills/grill-me/`：需求访谈 skill。

---

## 怎么跑

### 1. 运行前端（开发模式）

```powershell
cd frontend
npm.cmd install
npm.cmd run dev        # http://localhost:5173，/api 自动代理到 :8080
```

生产构建：`npm.cmd run build`。

### 2. Docker Compose 部署（生产形态）

```powershell
cd infra
Copy-Item .env.example .env
# 编辑 .env：替换所有 change-me-* 值
docker compose up -d --build
```

- 前端入口 `http://localhost`（默认 80 端口），后端健康检查 `http://localhost:8080/actuator/health`。
- 首次创建 MySQL 数据卷时自动执行 `schema.sql` + `seed.sql`（预置技术知识与面试题）。
- 启用搜索：`.env` 中 `ELASTICSEARCH_ENABLED=true`，然后 `docker compose --profile search up -d --build`。
- 完整变量说明、Kafka topic 初始化、Redis 密码传递、DeepSeek/OSS 配置、生产管理员初始化见 [infra/README.md](infra/README.md)。

### 3. 本地后端演示（最快上手）

需要 JDK 21 和 Maven：

```powershell
cd backend
mvn spring-boot:run          # 默认 APP_DEMO_MODE=true，全内存离线可跑
```

- 本地演示账号：`admin@example.com` / `admin123`（仅 demo 模式存在，勿用于生产）。
- 连接真实 MySQL/Redis：配置 `DB_URL/DB_USERNAME/DB_PASSWORD` 并设 `APP_DEMO_MODE=false`。
- 生产环境管理员必须通过 `APP_BOOTSTRAP_ADMIN_ENABLED/EMAIL/PASSWORD` 显式初始化，初始化完成后应立即关闭该开关。

### 4. 测试

```powershell
cd backend
mvn test     # 24 个 JUnit 5 + Mockito 单元测试，全绿（含超时状态机、并发防重、分布式锁、审核通知用例）
```

---

## API 一览

公开（免登录）：`GET /api/knowledge`、`GET /api/knowledge/{slug}`、`GET /api/search?q=`、`GET /actuator/health`。

| 模块 | 端点 |
| --- | --- |
| 认证 | `POST /api/auth/register` · `POST /api/auth/login` · `POST /api/auth/refresh` · `POST /api/auth/logout` |
| 题库 | `GET/POST /api/questions` · `POST /api/questions/import` · `PUT /api/questions/{id}` · `POST /api/questions/{id}/publish` · `GET /api/questions/pending`(ADMIN) · `POST /api/questions/{id}/review`(ADMIN) · `POST /api/questions/reindex`(ADMIN) |
| 面试 | `GET/POST /api/interviews` · `GET /api/interviews/{id}`（恢复） · `POST /api/interviews/{id}/answers` · `POST /api/interviews/{id}/finish` · `POST /api/interviews/{id}/abandon` |
| 学习进度 | `GET /api/progress` · `GET /api/progress/{technology}` · `POST /api/progress/{technology}` |
| 简历 | `POST /api/resumes`（multipart PDF） · `GET/DELETE /api/resumes/{id}` |
| AI | `GET /api/ai/status` · `POST /api/ai/stream`（SSE，DeepSeek 或 demo 降级） |

---

## 已知限制与演进方向（如实标注）

**已点亮（本地实测验证过）：**

- **Kafka Outbox 中继**：已在本地点亮验证——KRaft 单节点（`D:\tools\kafka`）+ `KAFKA_ENABLED=true`，创建/发布/审核题目的事件经 outbox 同事务落库后被中继投递到 `interview-assistant.events`，topic 中可消费到完整事件流（含 `question.created` / `publication_requested` / `reviewed`）。本地点亮步骤见 [docs/KAFKA_LOCAL.md](docs/KAFKA_LOCAL.md)。
- **Canal binlog 桥接**：已在本地点亮验证——Canal server 1.1.8（`D:\tools\canal`，连本机 MySQL ROW binlog）+ `CANAL_ENABLED=true` + `KAFKA_ENABLED=true`，对 `interview_assistant` 库的写操作（INSERT/UPDATE/DELETE）经 Canal 捕获、后端 `CanalKafkaBridge` 转发到 `canal.changes` topic，topic 中可消费到带 before/after 的 binlog 事件流。本地点亮步骤见 [docs/CANAL_LOCAL.md](docs/CANAL_LOCAL.md)。
- **Redisson 分布式锁**：已接入真实调用方——`InterviewService.start` 在 MySQL 行锁之外叠加 Redisson 分布式锁（`interview:start:{userId}`，3s 等待/10s 租约，事务外拿锁、提交后释放），作为多实例部署时的跨实例第二道防线；并发开考实测只产生一场面试。`REDISSON_ENABLED=true` 时生效。
- **SMTP 审核通知**：已接入审核链——`QuestionService.review` 在审核落库后向题目作者发送审核结果邮件（通过 `NotificationService`，`SMTP_ENABLED=true` 时用真实 JavaMailSender，本地可用 GreenMail 验证）。best-effort 发送，邮件失败不影响审核结果。
- **DeepSeek**：已配置真实 API key 实测——流式 SSE 正常返回，`/api/ai/status` 显示 `mode=deepseek`。

**代码完整但本地默认关闭（需 Compose 真实环境点亮）：**

- **阿里云 OSS**：适配器实现完整，未配置真实账号实测；未配置时原始 PDF 不落 OSS，提取文本仍入库。

**明确未做：**

- **RAG / 向量检索未实现**：搜索用的是 Elasticsearch **BM25 全文检索**（非向量）；`spring-ai` 依赖已移除。RAG 是演进方向，由作者在另一个 Agent 项目中覆盖。注意：知识库课程里含"Spring AI / RAG"的学习词条，那是教学内容，不代表本工程已接入向量检索。
- **部分表仅有 DDL 无业务**：`markdown_imports`（导入记录）、`question_versions`（题目版本历史）、`question_favorites`（服务端收藏，当前前端收藏是 localStorage 实现）、`verification_codes`（验证码）为预留扩展；前端语音输入基于浏览器 Web Speech API，后端语音识别为演进方向。

完整路线图见 [docs/ROADMAP.md](docs/ROADMAP.md)。
