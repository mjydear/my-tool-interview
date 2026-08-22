# 架构说明（ARCHITECTURE）

> 本文面向两类读者：**面试官**快速确认系统边界与设计合理性；**接手的同学**了解代码怎么组织、请求怎么流转。
> 全部描述与 `backend/src/main/java` 真实代码一一对应，不虚构组件。后端为 Spring Boot 3.4.7（Java 21，`--release 21`），持久层 MyBatis，部署形态 Docker Compose。

---

## 1. 分层总览

代码按包名分为六层 + 领域模型，依赖方向严格单向（web → service → repository → MySQL；集成层被 service 依赖，配置层被全局依赖）：

| 层 / 包 | 职责 | 关键类 |
| --- | --- | --- |
| `web`（Controller 层） | HTTP 入站：参数校验、认证上下文、SSE；`@PreAuthorize` 做 RBAC 方法级控制 | AuthController、QuestionController、InterviewController、AiController、SearchController、ResumeController、TechKnowledgeController、ProgressController、ApiExceptionHandler |
| `service`（业务层） | 用例编排、事务边界、状态机、降级逻辑 | InterviewService（面试状态机）、QuestionService（题库+审核流）、UserService、OutboxEventService、TechKnowledgeService、ProgressService、ResumeService |
| `security` | JWT 签发/解析、refresh 会话存储 | JwtService、JwtAuthenticationFilter、SessionService |
| `repository`（Mapper 层） | MyBatis 接口 + 注解 SQL / XML，单一数据访问入口 | 各 `*Mapper`（InterviewMapper、QuestionMapper、UserMapper、RefreshTokenMapper、OutboxEventMapper 等） |
| `cache` | 题库两级缓存 | QuestionCache（Caffeine L1 + Redis L2） |
| `integration` | 外部系统适配，全部**可选、可降级** | KafkaOutboxRelay、EventPublisher、DeepSeekAiInterviewService/DemoAiInterviewService、ElasticsearchVectorIndexService/NoopVectorIndexService、CanalKafkaBridge、OssStorageService、RedissonDistributedLockService/NoopDistributedLockService、SmtpNotificationService/NoopNotificationService |
| `config` | 装配：Security、ES 客户端、Redisson、BootstrapAdmin、Outbox 调度 | SecurityConfig、IntegrationConfig、IntegrationProperties、RedissonIntegrationConfiguration、BootstrapAdminConfiguration、OutboxSchedulingConfig |
| `domain` | 不可变领域模型（record） | Models |

**贯穿性的三个设计基调：**

1. **一切外部依赖默认关闭**：`application.yml` 中 Kafka/Canal/ES/DeepSeek/Redisson/SMTP/Redis 会话/Redis 缓存全部 `*_ENABLED=false` 起步，未点亮时注入对应的 Noop 实现（如 `NoopVectorIndexService`、`DemoAiInterviewService`、`NoopDistributedLockService`、`NoopNotificationService`）。demo 模式（`APP_DEMO_MODE=true`）下业务层全部走内存 Map 存储。
2. **两条存储轨道共用一套状态机**：每个 Service 内部 `if (demoMode) { ...内存... } else { ...真实库事务... }`，行为语义一致，避免"演示是一套、生产是另一套"。
3. **副作用 best-effort**：缓存失效、ES 索引同步、AI 复盘生成、学习进度记录失败都只记日志、不阻断主流程（写后同步捕获异常）。

---

## 2. 核心调用链

### 2.1 登录与令牌轮换

```
POST /api/auth/login { login, password, remember }
  → AuthController.login
    → UserService.authenticate（demo：内存 Map + BCrypt.matches；生产：UserMapper.findByLogin + status=ACTIVE 校验 + BCrypt）
    → JwtService.issueAccess（15min access）+ issueRefresh（remember ? 30d : 7d，含 jti）
    → SessionService.save（生产：SHA-256 摘要写 refresh_tokens 表；Redis 可选加速）
  → 返回 { accessToken, refreshToken, userId, role }

POST /api/auth/refresh { refreshToken }        ← @Transactional
  → JwtService.parse（验签 + type=refresh）
  → SessionService.consume（先查活跃摘要，再 revokeActive 置失效 —— 旧令牌当场作废）
  → UserService.find → 签发新 access + 新 refresh（轮换），SessionService.save 新摘要
  → 旧令牌若被重放，consume 返回 null → 拒绝（单次使用）
```

### 2.2 题库导入与审核（含事件、缓存、索引）

```
POST /api/questions/import { markdown }
  → QuestionController.importMarkdown（@Valid）
    → QuestionService.importMarkdown
      1) parseMarkdown：按 # 标题层级拆块（无标题内容退化为单题；一次最多 100 题）
      2) 事务内逐题 insertDraft：
         - 写 questions（DRAFT, published=false）
         - OutboxEventService.append("QUESTION", id, "question.created", payload) —— 同事务
      3) 提交后 afterWrite：缓存失效（版本号+1）+ syncSearchIndex（非公共题 → ES delete）
  → 返回导入的私有草稿列表

POST /api/questions/{id}/publish                    → DRAFT/REJECTED → PENDING（published=true）
POST /api/questions/{id}/review  （@PreAuthorize ADMIN）
  → QuestionService.review
    - reviewPending 条件更新（仅 PENDING 可审，一次成功）
    - REJECTED 必填 comment；APPROVED → isPublic 成立
    - 事务内写 outbox（"question.reviewed"）
    - afterWrite：缓存失效 + syncSearchIndex（APPROVED → ES upsert；REJECTED → ES delete）
GET  /api/questions/pending（@PreAuthorize ADMIN） → 审核队列

编辑边界：QuestionService.update 用 `update ... where id=? and owner_id=?` 条件更新，
         命中 0 行即拒绝 —— 授权检查写在 SQL 里，天然防并发越权；编辑后状态强制回 DRAFT。
```

### 2.3 模拟面试全流程（核心状态机）

```
POST /api/interviews { mode, difficulty }          ← questionCount 参数被忽略，固定 10 题
  → InterviewService.start
    1) 事务开始 → lockPersistentUser：SELECT id FROM users WHERE id=? FOR UPDATE
       （用户行锁：同一用户所有面试操作串行，多实例也生效）
    2) findInProgressForUpdate：有进行中面试则先按服务端时间结算超时，仍进行中则直接返回（断线续面）
    3) availableQuestions 取可见题池（需 ≥10 题）→ insert interviews + 10 行 interview_questions
       （首题 opened_at = now，其余为 NULL，待前一题结算时写入 —— 服务端权威计时）

POST /api/interviews/{id}/answers { turnIndex, answer }
  → InterviewService.answer（同事务 + 用户行锁）
    1) expireCurrentTurn：若当前题已到服务端截止时间 → 写空答案并推进（迟到提交被转为超时结算）
    2) 仅接受当前题（turnIndex 必须等于 currentIndex）
    3) updateTurnAnswer：`where answered_at is null` —— 幂等，二次提交无法覆盖首答
    4) advance：`where current_index = 期望值` 乐观推进 + openTurnIfMissing 打开下一题（写 opened_at）

定时任务（@Scheduled 1s）InterviewService.expireTimedOutInterviews
  → findInProgressBatch(100) → 对每个候选按用户行锁重读 → expireCurrentTurn
  → 浏览器断线也能自动结算：超时 → 空答案 → 推进 → 最后一题 → COMPLETED

POST /api/interviews/{id}/finish
  → 结算当前题 → completePersistent：score = answered/10*100，status=COMPLETED
  → recordProgressSafely：题目 tags → 技术 slug → 更新 learning_progress（失败吞掉，不阻塞完成）
  → ensureReview（事务外）：buildReview → DeepSeek.complete 生成评分维度 JSON + 复盘总结；
    AI 不可用/失败 → ruleReview 规则降级 → updateReview 落库

GET /api/interviews / GET /api/interviews/{id}     ← list / resume：同样先锁用户 + 结算超时，
                                                     返回权威状态（刷新/重进不丢进度）
```

### 2.4 搜索

```
GET /api/search?q=xx&limit=10        ← permitAll
  → SearchController.search
    → VectorIndexService.search("question", q, limit)
       - ES 启用：ElasticsearchVectorIndexService → match("text") + term 过滤 type=question → BM25 命中
       - ES 禁用：NoopVectorIndexService → 空列表（搜索降级为只出知识结果，不报错）
    → TechKnowledgeService.search(q, limit)：已发布技术知识（名称/分类/摘要/正文/项目用法 子串匹配）
  → 合并返回 { questions: [...], knowledge: [...] }

索引维护：审核通过（isPublic）→ upsert；退回/下架 → delete；
         POST /api/questions/reindex（ADMIN）全量回填，用于启用搜索或索引故障后恢复。
```

---

## 3. 数据模型（14 张表，`infra/schema.sql` 唯一可信源）

应用显式 `spring.sql.init.mode=never`，类路径 DDL 被禁用，避免陈旧脚本改动既有库；Compose 首次建库时挂载执行 `schema.sql`。

| 表 | 用途 | 状态 |
| --- | --- | --- |
| `users` | 账号（BCrypt 密码、角色、状态）；面试排他锁直接锁该行 | ✅ 业务在用 |
| `refresh_tokens` | refresh 令牌 SHA-256 摘要、吊销时间 | ✅ 业务在用 |
| `questions` | 题库主表（审核状态、归属、标签 JSON） | ✅ 业务在用 |
| `interviews` | 面试主表；`active_user_id` 生成列 + 唯一索引 = 每用户一场进行中的库级兜底 | ✅ 业务在用 |
| `interview_questions` | 每道题的快照 + 作答 + 服务端开题/作答时间（`opened_at`/`answered_at`） | ✅ 业务在用 |
| `outbox_events` | 事务性领域事件（PENDING → PUBLISHED，重试计数） | ✅ 业务在用（真实库联调已见落库） |
| `tech_knowledge` | 预置技术知识课程（seed 数据） | ✅ 业务在用 |
| `learning_progress` | 按技术维度的掌握度/练习次数/连续天数 | ✅ 业务在用 |
| `resumes` | 简历元数据 + PDFBox 提取文本（OSS objectKey 可选） | ✅ 业务在用 |
| `verification_codes` | 验证码 | ⏳ 仅 DDL，预留 |
| `markdown_imports` | Markdown 导入记录 | ⏳ 仅 DDL，预留 |
| `question_versions` | 题目版本历史 | ⏳ 仅 DDL，预留 |
| `question_favorites` | 服务端收藏 | ⏳ 仅 DDL，预留（当前前端收藏为 localStorage 实现） |
| `vector_documents` | 向量文档元数据 | ⏳ 仅 DDL，预留（RAG 未接入，见 ROADMAP） |

面试表的关键约束：`question_count = 10`（CHECK）、`answer_deadline_seconds IN (120,180,300)`（CHECK）、`uk_interviews_one_active_user`（生成列唯一索引）、`uk_interview_question_seq`（题序唯一）。

---

## 4. 可选集成矩阵（全部默认关闭）

| 集成 | 开关 | 默认 | 点亮后行为 | 未点亮时 |
| --- | --- | --- | --- | --- |
| MySQL Outbox 写入 | `OUTBOX_ENABLED` | true（写入总是发生，demo 模式跳过） | 事务内落 `outbox_events` | 不写入（demo） |
| Kafka Outbox 中继 | `KAFKA_ENABLED` | false | 5s 轮询 PENDING → 发送 → 标记 PUBLISHED；失败计数重试 | 事件停留在 PENDING，等点亮后继续投递 |
| Canal binlog 桥接 | `CANAL_ENABLED`（需 Kafka） | false | TCP 消费 binlog → 写 Kafka topic，Kafka ack 后才 ack Canal | 不启动 |
| Elasticsearch | `ELASTICSEARCH_ENABLED` | false | 索引 upsert/delete + BM25 search；`/actuator/health` 纳入 ES 探针 | `NoopVectorIndexService`，health 不误报 |
| DeepSeek | `DEEPSEEK_ENABLED` + `DEEPSEEK_API_KEY` | false | `/api/ai/stream` SSE 流式 + 复盘生成 | `DemoAiInterviewService` 确定性文本 |
| Redis（会话加速） | `SESSION_REDIS_ENABLED` | false | refresh 摘要额外写 Redis | 仅 MySQL |
| Redis（缓存 L2） | `QUESTION_CACHE_REDIS_ENABLED` | false | 列表/单题缓存进 Redis，版本号失效 | 仅 Caffeine L1 |
| Redisson 分布式锁 | `REDISSON_ENABLED` | false | `tryAcquire` 真实锁 | `NoopDistributedLockService`（无业务调用方） |
| SMTP 邮件 | `SMTP_ENABLED` | false | `sendEmail` 发信 | `NoopNotificationService`（无业务调用方） |
| 阿里云 OSS | `APP_OSS_*` 四项齐备 | 未配置 | 简历原文入 OSS | 提取文本照常入库 |

> 集成层两条铁律：**① 未点亮 ≠ 报错**，全部有 Noop/Demo 兜底；**② 点亮失败不阻断主流程**，写入/发送/索引都 best-effort。
