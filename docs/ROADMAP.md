# 路线图（ROADMAP）

> 本文如实记录"**已经做了什么**"和"**还没有做什么**"，用于简历/面试口径对齐，避免夸大。
> 状态图例：✅ 完成并验证 ｜ 🟡 代码完整、待真实环境点亮 ｜ ⏳ 预留（有 DDL/接口，无业务） ｜ ❌ 明确未做。

---

## 1. 当前完成度（✅）

| 领域 | 状态 | 证据 |
| --- | --- | --- |
| 认证体系 | ✅ | JWT access(15min) + refresh 轮换/单次使用/吊销；refresh 仅存 SHA-256 哈希于 MySQL；Spring Security + ADMIN/USER RBAC（`@PreAuthorize`）；BCrypt 密码；`/api/auth/*` permitAll |
| 题库 CRUD | ✅ | 创建/编辑（仅原作者）/列表可见性（私有 + 公共）；标签规范化为 JSON；内容长度与标签数量校验 |
| Markdown 批量导入 | ✅ | 按 `#` 标题层级拆题（H1 单个文档 + H2 多题等场景），无标题退化单题，上限 100 题 |
| 审核状态机 | ✅ | DRAFT → PENDING → APPROVED/REJECTED；编辑自动回 DRAFT；驳回必填原因；条件更新防并发越权 |
| 模拟面试 | ✅ | 固定 10 题（客户端不可改）；初级 120s / 中级 180s / 高级 300s 服务端计时；超时自动空答案推进（1s 定时清扫）；每用户一场进行中（用户行锁 + 生成列唯一索引双保险）；断线可恢复 |
| 复盘 | ✅ | 完成生成评分维度 + 总结（DeepSeek 或规则降级）；历史面试快照不受题库变动影响 |
| 学习进度 | ✅ | 面试完成按技术 slug 更新 `learning_progress`（掌握度/次数/连续天数/薄弱点），失败不阻塞完成 |
| 事件 Outbox | ✅ | 领域事件与业务同事务写 `outbox_events`；真实库联调已见落库 |
| 缓存 | ✅ | Caffeine L1（默认）+ Redis L2（可选）版本号失效 |
| 搜索 | ✅ | ES 8.15.3（本地 D 盘部署，xpack 关闭）BM25 全文检索 `/api/search`；题目走 ES、技术知识走 MySQL；审核通过触发索引写入；`/api/questions/reindex` 回填；ES 可完全禁用（Noop 降级，health 不误报） |
| AI 接口 | ✅ | DeepSeek 流式 SSE `/api/ai/stream` + 非流式 complete；未配置 key 时 Demo 降级（确定性文本） |
| 简历 | ✅ | PDFBox 文本提取（拒绝扫描版）；元数据 + 提取文本入库 |
| 运维 | ✅ | Actuator health/info/metrics（db/redis/es 探针）；`APP_DEMO_MODE=true` 全内存离线可跑 |
| 测试 | ✅ | 24 个 JUnit 5 + Mockito 单元测试（面试状态机 9 / 审核流 8 / 用户认证 3 / JWT 4），`mvn test` 全绿；JDK24 兼容（mock-maker-subclass + jdk.attach.allowAttachSelf） |
| 前端工作台 | ✅ | React + TS + Vite：登录/注册/演示登录、题库/导入/编辑、模拟面试（模式/难度/10 题/语音输入）、复盘、历史、管理后台（审核/驳回原因）、搜索、主题持久化、本地收藏；vite proxy `/api` 联调 |
| 基础设施 | ✅ | 本机真实运行（全 D 盘）：MySQL 8.0.35（interview_assistant，14 张表，schema.sql 唯一可信源）、Redis、ES、Kafka（KRaft 单节点）、Canal 1.1.8；后端连接真实库，重启后数据持久化验证通过 |
| 消息事件链路 | ✅ | 两条通道均端到端点亮：①Outbox→Kafka（`interview-assistant.events`，同事务落库 + 中继 at-least-once）；②binlog→Canal→Kafka（`canal.changes`，Canal ack 在 Kafka 发送成功后） |
| 分布式锁 | ✅ | Redisson 接入 `InterviewService.start`（跨实例第二道防线，事务外拿锁/提交后释放），并发开考实测仅一场；Noop 兜底默认关闭 |
| 邮件通知 | ✅ | SMTP 接入 `QuestionService.review` 审核通知链（作者收件，best-effort），GreenMail 本地实测收信 |

---

## 2. 未点亮项（🟡 代码与配置完整，待真实环境验证）

| 项 | 现状 | 点亮条件 | 点亮后可验证的收益 |
| --- | --- | --- | --- |
| 阿里云 OSS | 适配器实现完整（put/delete/configured 判定） | 配置 `APP_OSS_*` 四项 | 简历原始 PDF 落 OSS，验证对象存储集成 |
| Docker Compose 全栈 | 单机各组件已分别点亮，Compose 编排未整体跑通 | 系统重启后 `scripts/setup-docker.ps1` + `docker compose up -d --build` | 一键部署形态验证（含 canal 容器、ES profile、nginx 前端） |

> 说明：单机模式下 Kafka/Outbox、Canal→Kafka、Redisson 锁、SMTP 通知、DeepSeek 已在本机真实点亮并端到端验证（见 README"已点亮"），Compose 编排形态待系统重启后验证。

---

## 3. 演进方向（按优先级）

**P0 —— 点亮现有集成（收益最大、成本最低）**
1. Compose 全栈点亮：`KAFKA_ENABLED + CANAL_ENABLED`，验证 Outbox 中继 → Kafka、Canal → Kafka 两条事件链路，为下游消费打样。
2. 配置 DeepSeek 真实 key，对比 Demo 降级与真实生成的评分维度质量；补一轮 AI 接口联调记录。

**P1 —— 把预留表变成业务**
3. 服务端收藏：把前端 localStorage 收藏迁移到 `question_favorites` 表（多端同步、可统计）。
4. 验证码：`verification_codes` 表 + SMTP（或短信）发码，注册/找回密码接入；顺势点亮 SMTP 通知（审核结果通知作者）。
5. 题目版本历史：`question_versions` 在每次编辑时落版本，支持"改了什么、谁改的、回滚"。
6. 导入记录：`markdown_imports` 记录导入批次与解析结果，失败可重试。

**P2 —— 新能力**
7. RAG / 向量检索：**明确说明——本工程未实现，且由作者在另一个 Agent 项目中覆盖**。当前搜索是 ES BM25；若要在本项目落地，路径为：接入向量模型 → `vector_documents` 表（已有 DDL）管理版本与状态 → 索引写入接审核通过事件 → 检索融合 BM25 + 向量。Spring AI 依赖已移除，需重新引入。
8. 语音后端识别：当前语音输入是浏览器 Web Speech API（前端），后端识别（如 ASR 服务）可做，但需评估成本。
9. 自动化集成测试：引入 Testcontainers（MySQL/Redis/ES）或 Compose 冒烟脚本，把"真实库联调"固化为可重复的自动化验证。
10. 面试题多样性：当前固定 10 题、模式/难度定死计时；可扩展为按模式出题策略、自定义题数（需同步调整 `question_count=10` CHECK 约束与状态机推进逻辑）。

---

## 4. 口径提醒（防止简历/面试夸大）

- **搜索 = BM25 全文检索**，不是向量检索；"Vector"只出现在类名（`ElasticsearchVectorIndexService`）与预留表名里，实际检索是 `match` 全文查询。
- **知识库课程里有 "Spring AI / RAG" 学习词条**，那是教学内容（seed 数据），不代表工程已接入 RAG。
- **单机已点亮：Kafka/Outbox 中继、Canal→Kafka、Redisson 锁、SMTP 通知、DeepSeek**（均端到端实测）；**未点亮：阿里云 OSS、Docker Compose 全栈编排**。表述时区分"已实测"与"仅代码完整"。
- **单元测试覆盖核心状态机与并发/通知用例**；暂无集成测试（Testcontainers 等），属已知短板，列入 P2。
