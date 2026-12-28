**[在线体验 · 腾讯云](http://118.195.128.51/)**

# Interview Craft

按目标岗位组织的 AI 面试训练平台。求职者为每个岗位保存 JD、简历和面经，生成专属题集，完成限时模拟面试后逐题复盘，还可以挑出薄弱题重新练习。

**Java 21 · Spring Boot · Spring Security · MyBatis / Spring JDBC · MySQL · React · TypeScript**

[设计取舍](#岗位面试的设计取舍) · [数据隔离](#数据与权限边界) · [测试与验证](#测试与验证) · [本地运行](#本地运行)

后端将模型调用放在数据库写事务之外。出题时先校验再入库，交卷时先保存作答和基础反馈，用户随后可以单独请求 AI 评分。[出题失败用例][generationTest] · [开考防重][start] · [评分超时与重试][review]

### 一道题如何从简历走到复盘

示例岗位要求熟悉 MySQL、Redis 和高并发服务。候选人的简历提到，自己给热门题目做过 Redis 缓存。

> **热点缓存突然失效，怎样保护 MySQL？**
>
> **示例作答**　可以用互斥锁，让第一个请求查数据库，并将结果重新写入缓存。
>
> **继续追问**　回源加锁超时后，调用方应该怎样降级？

复盘页并排展示作答和参考答案，保留追问与资料来源。用户可以比较自己的回答是否讲清了锁的粒度、等待上限和降级策略。[查看内置示例][demo]

## 岗位面试的设计取舍

### 模型少返回一道题，数据库里会留下半套题吗？

出题服务读取工作区最近最多 20 份有正文的资料，将资料上下文限制在 28,000 个字符内。模型调用在写入事务外完成。后端先校验题数、题型、难度、必填字段，并逐条核对引用的文档 ID 和类型。所有校验通过后，题集和题目才在同一个事务里写入。

**可复现的失败场景**　请求 2 题，让模拟模型只返回 1 题。测试断言服务拒绝结果，H2 中的 `question_sets` 仍为 0 行。引用校验只确认文档标识和类型匹配，答案的事实准确性需要另外评估。[生成流程][generation] · [输出校验][validation] · [失败用例][generationTest]

### 开考请求超时，用户又点了一次怎么办？

请求可能已在服务端成功，只有响应丢失。前端重试同一次开考时复用 `requestId`。后端在岗位库事务中锁定 `workspace_meta` 行，先查同一用户的请求记录，再检查进行中的场次。

| 请求情况 | 服务端行为 |
| --- | --- |
| 同一用户的请求 ID 已有记录 | 返回原场次 |
| 新请求 ID，当前题集有进行中的场次 | 继续已有场次 |
| 新请求 ID，另一套题仍在练习中 | 返回冲突并给出已有场次 ID |

岗位库对 `(user_id, request_key)` 建唯一索引，并用生成列 `active_user_id` 的唯一索引限制每位用户在该工作区最多一场进行中的面试。工作区行锁简化了并发判断，代价是同一工作区内不同用户的开考也会短暂串行。[前端重试][client] · [开考事务][start] · [数据库约束][ddl]

### 交卷成功后，AI 评分超时怎么办？

开考时保存题目、参考答案、追问和引用的快照。交卷时先保存完成状态和规则反馈，用户可以立即查看当次作答。AI 评分由单独的请求触发。

```mermaid
sequenceDiagram
    participant U as 练习者
    participant S as Spring Boot
    participant D as 岗位库
    participant M as 用户配置的模型
    U->>S: 交卷
    S->>D: 保存完成状态与规则反馈
    S-->>U: 返回可查看的复盘
    U->>S: 请求 AI 评分
    S->>D: 短事务登记 RUNNING 和本次开始时间
    S->>M: 事务外请求评分
    M-->>S: 返回结果或调用失败
    S->>D: 核对状态和开始时间
    alt 本次请求仍有效
        S->>D: 成功则写入评分，失败则保留规则反馈
    else 请求已过期并被重试
        S-->>S: 丢弃旧结果
    end
    S-->>U: 返回当前复盘
```

登记评分请求的事务在调用模型前已经提交。状态检查会将运行满 90 秒的复盘标记为失败，允许用户重试。旧请求若在重试后才返回，写回前的状态和时间校验会阻止它覆盖新结果。[复盘处理][review] · [超时处理][expiry]

## 数据与权限边界

同一位求职者可以同时准备多个岗位。一个 Spring Boot 应用负责通用练习和岗位练习，两条流程采用不同的数据边界。

| 范围 | 数据和访问方式 |
| --- | --- |
| 平台库 | 保存用户、租户、工作区成员和数据库连接元数据。通用练习也在平台库中，持久化开考锁定用户行。 |
| 岗位库 | 每个工作区使用独立的 MySQL 逻辑库和专用账号。先校验成员角色，再选择数据源。访问个人场次时再核对所属用户。 |
| 个人模型 | 使用当前用户保存的凭证。服务地址要求 HTTPS 和允许的主机名，API Key 加密保存，列表仅显示掩码。 |

独立逻辑库可以通过数据库授权限制访问范围，也增加了逐库迁移和连接管理成本。应用按需创建 HikariCP 连接池，每池最多 5 个连接，初始化时用 Flyway 迁移。工作区增多时，需要按活跃池总数核算 MySQL 连接预算。[授权][access] · [建库][provision] · [连接池和迁移][pools] · [个人模型凭证][credentials]

## 测试与验证

在仓库根目录执行 `mvn -f backend/pom.xml test`。版本 `c85c946` 本地运行 31 个测试，全部通过。下表列出其中四组用例。

| 场景 | 测试环境与断言 |
| --- | --- |
| [岗位出题][generationTest] | H2 和模拟模型。题数不符时零题集写入，超长资料有截断标记。 |
| [岗位权限][workspaceTest] | 模拟成员角色。只读成员无法开考，非法难度会被拒绝。 |
| [通用练习][generalTest] | 内存演示模式。8 个并发开考请求得到同一场次 ID，迟到的答案无法覆盖超时结果。 |
| [模型凭证][keyTest] | 模拟凭证存储，核对返回的密钥末四位，拒绝不受支持的服务商、HTTP 地址和未获允许的主机名。 |

岗位库的并发约束可直接查看 [MySQL 迁移脚本][ddl]。在真实 MySQL 上并发开考、模拟评分超时后旧响应迟到，是两项待补充的集成测试。

## 本地运行

准备 JDK 21+、Maven 和 Node.js 22.12+。在仓库根目录分别打开两个终端。

```sh
# 终端 1
mvn -f backend/pom.xml spring-boot:run
```

```sh
# 终端 2
npm --prefix frontend ci
npm --prefix frontend run dev
```

打开 [本地岗位题集](http://localhost:5173/#/career/demo/question-sets) 或 [示例复盘](http://localhost:5173/#/career/demo/review) 查看内置数据。真实工作区需要配置 MySQL 和建库权限，实际出题与 AI 评分还需在设置中配置个人模型。[完整环境配置][infra]

## 更多工程实现

- **公共题库审核**　审核结果和 Outbox 事件在同一事务中保存。启用 Kafka 中继后，收到发送确认再标记已发布。若确认后进程退出，重试可能重复发送，消费端需要按事件 ID 去重。[审核事务][moderation] · [中继实现][relay]
- **部署与验证**　腾讯云发布脚本将前端静态资源打入 JAR，备份 MySQL 并检查发布后的首页和健康接口。演示部署使用应用和 MySQL，Redis、Kafka 和 Elasticsearch 可按环境启用。[发布脚本][deploy] · [演示配置][compose]

[demo]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/frontend/src/career/demo.ts
[generation]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceQuestionGenerationService.java#L45
[validation]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceQuestionGenerationService.java#L201
[generationTest]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/test/java/com/myinterview/service/WorkspaceQuestionGenerationServiceTest.java#L21
[client]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/frontend/src/career/CareerApp.tsx#L182
[start]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceInterviewService.java#L89
[ddl]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/resources/workspace-migrations/V2__career_workflow.sql#L10
[review]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceInterviewService.java#L180
[expiry]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceInterviewService.java#L224
[access]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceAccessService.java#L13
[provision]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceDatabaseProvisioner.java#L24
[pools]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/WorkspaceDataSourceManager.java#L46
[credentials]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/LlmCredentialService.java
[workspaceTest]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/test/java/com/myinterview/service/WorkspaceInterviewServiceTest.java#L17
[generalTest]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/test/java/com/myinterview/service/InterviewServiceTest.java#L182
[keyTest]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/test/java/com/myinterview/service/LlmCredentialServiceTest.java#L12
[infra]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/infra/README.md
[moderation]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/service/QuestionService.java#L245
[relay]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/backend/src/main/java/com/myinterview/integration/KafkaOutboxRelay.java#L55
[deploy]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/scripts/deploy-to-cvm.ps1
[compose]: https://github.com/mjydear/my-tool-interview/blob/c85c9465b0f9807f96449fb482a40b9a3c0a60c6/deploy/compose.yaml
