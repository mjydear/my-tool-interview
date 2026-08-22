# 技术亮点（面试讲稿）

> 每条都是"**背景 → 方案 → 效果**"三段式，可在面试中直接口头展开。共 10 条，全部基于真实代码（文件路径已附），可按需挑选讲述。
> 统一口径提醒：**RAG/向量检索未实现**，搜索为 BM25 全文检索；Kafka/Canal/Redisson/SMTP/DeepSeek key/OSS 尚未在真实环境点亮（见 [ROADMAP.md](ROADMAP.md)），讲述时避免夸大。

---

## 1. 并发下如何保证"每用户只有一场进行中面试"

**背景**：模拟面试是长事务状态机（10 题 × 每道上限 5 分钟），用户可能开多个标签页、App 多端并发、甚至后端多实例部署。如果"同用户两场进行中"发生，面试记录、学习进度、复盘全部错乱。

**方案**（两重防线，`service/InterviewService.java` + `infra/schema.sql`）：
1. **应用层：用户行锁**。每个面试操作（start/answer/finish/abandon/resume/list/超时清扫）都在 MySQL 事务内先执行 `SELECT id FROM users WHERE id = ? FOR UPDATE`。这把同一用户的所有面试操作串行化——锁粒度是"用户"而不是"面试"，因为面试本来就按用户串行，这样代价最小且天然跨实例生效（行锁在数据库侧）。
2. **库级兜底：生成列唯一索引**。`interviews` 表加虚拟生成列 `active_user_id = CASE WHEN status='IN_PROGRESS' THEN user_id ELSE NULL END`，并在其上建唯一索引。MySQL 唯一索引允许多个 NULL，所以只有进行中的行会暴露 user_id，数据库层面物理保证"每个用户至多一个非 NULL 值"。任何绕过应用层的并发写入都会撞唯一键。

**效果**：同一用户并发点"开始面试"只会得到同一场（甚至复用已有进行中面试实现断线续面）；多实例部署也无需引入分布式锁，排他语义完全落在数据库。面试排他这一点不需要 Redisson（Redisson 在本项目是可选的预留组件，核心排他由 MySQL 锁保证）。

---

## 2. 服务端权威计时：不信任浏览器时钟

**背景**：面试计时如果放在前端，用户改本地时间、断网、开两个标签页都能作弊或产生状态不一致；而且用户可能中途关掉浏览器，题目永远卡住。

**方案**（`InterviewService.expireCurrentTurn` + `@Scheduled` 清扫）：
1. 每道题的服务端开题时间 `opened_at` 在面试时写入：首题 = `started_at`，后续题 = 前一题结算时刻（`openTurnIfMissing` 只写一次，`opened_at is null` 条件保证幂等）。
2. 后端每 1 秒扫描超时题目（`expireTimedOutInterviews`），到点就把当前题**写空答案并自动推进**；最后一题超时自动完成整场面试。浏览器断线也能结算。
3. 每个请求进来也先做同样的到期检查（`expireCurrentTurn`），所以"超时后迟到的提交"会被转成空答案结算，永远无法覆盖已发生的超时。

**效果**：计时权威在服务端，用户无法通过改时钟/开新页作弊；断线、刷新、忘关页面都不丢进度，状态永远收敛。这是"长任务状态机 + 定时补偿"的典型做法，面试官问"如果用户一直不提交怎么办"时直接讲这条。

---

## 3. Outbox 事务性事件：业务与事件同事务落库

**背景**：题库变更（创建/编辑/发布/审核）之后通常要驱动下游——发 Kafka 事件、同步搜索索引。若先改库再发消息，消息发送失败就出现"业务成功但事件丢失"；若先发消息再改库，则可能下游消费了不存在的变更。

**方案**（`service/OutboxEventService.java` + `integration/KafkaOutboxRelay.java`）：
1. 领域事件和业务数据在**同一个 MySQL 事务**里写入 `outbox_events`（状态 PENDING、带聚合类型/聚合 ID/事件类型/JSON payload）。业务提交则事件必然落库（序列化失败会直接抛错回滚，不提交"改了但没事件"的数据）。
2. 独立定时中继（默认 5s 轮询、批 50 条）把 PENDING 行发送到 Kafka：发送成功才 `markPublished`；失败保留 PENDING 并 `incrementRetryCount`，下次重试——**至少一次投递**语义。
3. 中继由 `KAFKA_ENABLED` 控制，未点亮时事件就安静地停在 PENDING，等点亮后继续投递，不丢不重（消费端需幂等，这是标准 Outbox 的已知边界）。

**效果**：业务与事件强一致（同事务原子提交），投递与业务解耦、可重试、可追溯（retry_count / published_at 都是可观测字段）。真实库联调已确认 outbox 行正确落库。这是微服务事件一致性的标准答案，面试官看到"你没用分布式事务怎么做事件可靠投递"就讲这条。

---

## 4. Refresh Token 单次使用轮换 + 哈希存储

**背景**：access token 短效（15 分钟）必须配 refresh token 续期；但 refresh 是长期凭证，若明文落库、可无限重放，一旦泄露就等于账号永久失守。

**方案**（`security/SessionService.java` + `security/JwtService.java` + `AuthController.refresh`）：
1. **只存摘要**：refresh 令牌在 MySQL 里只存 SHA-256 哈希（`token_hash`），DB 泄露不直接暴露令牌。
2. **单次使用（轮换）**：`consume` 先查活跃摘要，命中即 `revokeActive` 吊销旧行，再签发新令牌、存新摘要——同一枚 refresh 只能成功用一次；重放旧令牌会命中已吊销状态而被拒。
3. **类型与过期双校验**：JWT 里带 `type=refresh`、`remember` 标志和唯一 `jti`（同秒轮换也不撞车）；access TTL 15 分钟、refresh 7 天（记住登录 30 天）。
4. Redis 只是可选的加速层，MySQL 始终是权威存储，重启不丢会话。

**效果**：令牌泄露窗口被限制到"一次使用"；库表里即使被拖库也拿不到可用的令牌明文。安全面试题的常规考点（轮换、吊销、哈希存储、短 TTL）一次讲全。

---

## 5. 两级缓存：Caffeine 默认 + Redis 可选，版本号失效

**背景**：题库列表/详情是热点读路径，每次都查 MySQL 没必要；但缓存方案不能引入部署负担——demo 模式（无任何外部服务）也要能用。

**方案**（`cache/QuestionCache.java`）：
1. **L1 = Caffeine（进程内，默认开）**：`maximumSize` + `expireAfterWrite`，无需外部依赖。
2. **L2 = Redis（可选，`QUESTION_CACHE_REDIS_ENABLED`）**：多实例共享，读失败自动回退 Caffeine/DB，写失败只记日志（缓存故障不阻断业务）。
3. **失效用"版本号"而不是枚举 key**：列表缓存键形如 `interview:questions:list:v{version}:user:{id}:public:{flag}`。一次写操作把全局版本号 +1（Redis 里是 `VERSION_KEY` 自增，本地是 `AtomicLong`），所有用户列表缓存立即逻辑失效，不用去 Redis 里扫描删除每个用户的 key。单题缓存则直接删除该题 key。

**效果**：热点读 QPS 大幅下降，MySQL 只在缓存未命中时被访问；缓存失效 O(1) 版本号自增，避免了"枚举删除"这种常见实现缺陷；并且缓存是可选项——关掉 Redis 项目照跑，这正是"可选集成不绑架核心"的体现。

---

## 6. Elasticsearch BM25 全文检索 + Noop 可降级

**背景**：题库到一定规模后 `LIKE '%xx%'` 扫描不可行，需要全文检索；但 ES 是重依赖，不能因为"没起 ES"就把整个服务搞挂，健康检查也不能误报 DOWN。

**方案**（`config/IntegrationConfig.java` + `integration/ElasticsearchVectorIndexService.java` + `NoopVectorIndexService`）：
1. **条件装配**：`ElasticsearchRestClientAutoConfiguration` 被显式排除，仅当 `ELASTICSEARCH_ENABLED=true` 才创建 RestClient/ElasticsearchClient——启动时不探测 localhost:9200，health 不会因为 ES 关闭而报 DOWN。
2. **BM25 检索**：`/api/search` 对题目走 ES（`match` 全文匹配 + `term` 过滤文档类型），技术知识走 MySQL（已发布课程子串匹配），两类结果合并返回。
3. **索引维护**：题目审核通过才 `upsert`（`isPublic` 判定），退回/下架 `delete`（索引不存在时静默跳过）；提供 `POST /api/questions/reindex`（ADMIN）全量回填，应对启用搜索或索引故障后的恢复。写入是 best-effort，失败只记日志。
4. **Noop 降级**：ES 关闭时注入 `NoopVectorIndexService`，所有索引/搜索调用变为空操作，接口照常返回（题目结果为空、知识结果照出），不报错。

**效果**：搜索能力与核心路径解耦——ES 是"可插拔的增强件"。面试官问"可选组件怎么做可用性兜底、健康检查怎么不误报"就讲这条。注意口径：这是 **BM25 全文检索，不是向量/RAG**。

---

## 7. 审核状态机：公共内容质量的把关

**背景**：公共题库面向所有用户，任何人都能建题。如果写错、过时、垃圾内容直接进公共区，平台质量立刻崩；同时编辑权、发布权、审核权必须分清。

**方案**（`service/QuestionService.java`）：
1. 状态机：`DRAFT → PENDING → APPROVED / REJECTED`。创建即私有 DRAFT；"发布"其实是提交审核（PENDING）；管理员 APPROVED 才公开，REJECTED 必须填原因（`normalizeReviewComment` 强制）。
2. **编辑自动回 DRAFT**：已公开题目被原作者修改后强制回到私有草稿，重新提交审核通过才能再次公开——杜绝"改完直接变公共内容"的漏洞。
3. **仅原作者可编辑**：授权检查写在 SQL 条件里（`update ... where id=? and owner_id=?`，命中 0 行即拒绝），并发请求也无法越权；`reviewPending` 也是条件更新（仅 PENDING 可审，一次成功），双人同时审核只有一个生效。
4. 公开判定 `isPublic = published && APPROVED`，同时驱动"可见性过滤 + ES 索引"两条下游。

**效果**：公共内容全部经过人工审核闸门；权限边界在 SQL 层，天然防并发越权；审核动作本身也走 Outbox 产生事件。题目归属、审核、回退规则闭环，是内容型系统的标准治理模型。

---

## 8. 面试快照：历史复盘不随题库变动而失真

**背景**：面试进行中/结束后，题目可能被作者编辑、下架甚至删除。如果复盘时再去 join 当前题库，历史面试的题目、参考答案就会"变"或"没了"，评分和讲解失去依据。

**方案**（`repository/InterviewMapper.java` + `infra/schema.sql`）：
1. 开始面试时，把 10 道题的 `question_snapshot`、`reference_answer_snapshot`、`explanation_snapshot` 一次性**快照写入** `interview_questions` 表（`fk_iq_question` 是 `ON DELETE SET NULL`，删题也不影响记录）。
2. 每题的作答（`answer_text`/`answered_at`）、服务端开题时间（`opened_at`）、截止秒数（`answer_deadline_seconds`）与面试主表的状态机联动。

**效果**：复盘/历史页读到的永远是"当时那道题长什么样、你当时怎么答的"，与题库现状完全解耦；题库可以放心迭代（改题、删题），历史数据零污染。这是面试类/考试类系统的关键建模，也解释了为什么 `interviews` 和 `interview_questions` 要拆两张表。

---

## 9. 幂等提交与乐观推进：状态机不重不漏

**背景**：回答提交可能被前端重复发送（网络重试、双击），多个请求并发到达；面试又是严格顺序状态机（只能答当前题）。必须保证：同一题只能答一次、推进只能发生一次、状态只能朝前走。

**方案**（`InterviewMapper` 的条件更新 + `InterviewService`）：
1. **答题幂等**：`update interview_questions set answer_text=?, answered_at=? where id=? and answered_at is null`——只有未作答的题能被写入，重复提交第二次命中 0 行，直接抛"已提交，请刷新"。
2. **推进乐观锁**：`advance` 条件 `where current_index = 期望值`，两个并发请求只有一个能把 current_index 从 5 推到 6。
3. **仅当前题可答**：`answer` 校验 `turnIndex == currentIndex`，答错题号直接拒绝。
4. 所有条件更新在**用户行锁事务**内执行，再加一层串行化保险。

**效果**：网络重试、双标签页、并发请求都不会造成"重复答题覆盖首答"或"状态跳变"；配合超时结算，任何时刻的面试状态都是唯一确定的。面试官问"分布式/并发下状态机怎么做幂等"就讲条件更新 + 乐观推进这套组合。

---

## 10. 双轨存储：demo 模式与真实模式共用一套状态机

**背景**：作品集要"开箱即演示"——面试官 clone 下来 5 分钟能跑通全流程，不能要求先装 MySQL/Redis/Kafka/ES；但生产形态又要连真实库，两种模式不能出现行为漂移。

**方案**（各 Service 的 `demoMode` 分支）：
1. `APP_DEMO_MODE=true` 时，所有 Service 用内存 Map（`ConcurrentHashMap`）存储，demo 种子数据（管理员 `admin@example.com`/`admin123`、预置题目与知识课程）在构造时装载；面试状态机、审核流、评分逻辑与生产**完全同一套代码**，只是存储后端不同（demo 下用 `synchronized` 用户锁代替行锁）。
2. 所有外部集成默认关闭 + Noop/Demo 实现兜底（`DemoAiInterviewService` 输出确定性文本、`NoopVectorIndexService` 空操作、`NoopEventPublisher` 不发事件），所以 demo 模式下"集成缺失"不是错误而是特性。
3. 真实模式下 `schema.sql` 是唯一可信源（应用 `spring.sql.init.mode=never`，禁用类路径 DDL 防陈旧脚本），连接真实 MySQL 已联调、重启后数据持久化验证通过。

**效果**：演示零依赖、CI 无依赖可跑冒烟；生产与 demo 共享状态机，不存在"演示能跑生产炸了"的隐藏分支；"可选集成不绑架核心 + 双轨存储不漂移"本身就是可讲的设计主张。

---

## 附：测试与构建事实（避免夸大）

- 17 个 JUnit 5 + Mockito 单元测试，`mvn test` 全绿：面试状态机 5（`InterviewServiceTest`）、题库审核流 5（`QuestionServiceTest`）、用户认证 3（`UserServiceTest`）、JWT 4（`JwtServiceTest`）。
- JDK 24 下 Mockito 兼容：`mock-maker-subclass` 扩展 + surefire `-Djdk.attach.allowAttachSelf=true`（JDK 24 默认禁止 JVM 自 attach，影响 inline mock maker 初始化）。
- 以上为单元测试；未做集成测试（无 Testcontainers/真实 ES 的自动化测试），如实说明即可。
