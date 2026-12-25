**[在线体验 · 腾讯云](http://118.195.128.51/)**

# Interview Craft

面向求职者的 **AI 面试训练平台**。按岗位建立工作区，用 JD 和个人模型生成练习题及参考答案。平台还提供技术知识库、模拟面试与历史复盘。

**Java 21 · Spring Boot · MyBatis · MySQL · React · TypeScript**

[产品功能](#产品功能) · [工程设计](#工程设计) · [系统架构](#系统架构) · [本地运行](#本地运行)

![Interview Craft 工作台演示截图](docs/screenshots/overview.png)

## 产品功能

| 场景 | 可以做什么 |
| --- | --- |
| **学习技术** | 打开「技术知识」，按分类浏览文章、搜索技术概念、定位章节。Maven、Java 21、Spring Boot、MySQL、Redis 等教程包含项目示例和可展开的面试答案。此入口无需登录。 |
| **准备具体岗位** | 在「岗位工作区」创建岗位、保存 JD 并生成题目。后端资料接口还支持保存简历文本、手动整理的面经及来源链接。 |
| **接入个人模型** | 在「设置」填写兼容 OpenAI API 的服务地址、模型和个人 API Key，可先测试连接，再保存配置。出题接口返回题目、参考答案和追问，页面展示题目与参考答案。 |
| **管理题库与训练** | 导入 Markdown 题目、整理私有题库、提交公共题审核。模拟面试支持服务端计时、继续未完成场次和历史复盘。 |

## 工程设计

| 工程问题 | 实现 |
| --- | --- |
| **普通用户、管理员和团队成员如何授权** | Spring Security 保护管理接口，平台角色控制后台入口。个人与企业租户共享同一套成员模型，岗位工作区按成员角色检查读取、编辑和管理权限。 |
| **如何隔离不同岗位的资料** | 主库保存账号、租户、成员关系与工作区元数据。每个岗位工作区按需创建独立 MySQL 数据库和专用账号，后端在校验成员权限后连接对应数据源。 |
| **如何管理用户自己的 API Key** | 凭证按用户归属保存，使用 AES-GCM 加密存储，列表只返回掩码。测试接口验证用户提交的模型配置，出题时使用当前用户的已保存凭证。 |
| **如何处理重复开考和超时** | MySQL 用户行锁串行化开考，生成列唯一索引约束同一用户的进行中场次。服务端记录开题时间、处理超时，并保存题目快照供历史复盘。Redisson 可为多实例部署提供分布式锁。 |
| **如何治理公共内容并扩展中间件** | 草稿、提交、审核、公开由状态机控制。MySQL Outbox 支持接入 Kafka 发送领域事件，题库缓存可配置 Caffeine 与 Redis，公共搜索可接 Elasticsearch。 |
| **如何把代码发布到腾讯云** | PowerShell 脚本将 React 静态资源打入可执行 JAR，经 SSH 上传，使用 Podman Compose 发布。脚本复用数据库卷，在重新启动容器前备份 MySQL，发布后检查首页和健康接口。 |

代码入口见 [工作区授权](backend/src/main/java/com/myinterview/service/WorkspaceAccessService.java) · [数据库开通](backend/src/main/java/com/myinterview/service/WorkspaceDatabaseProvisioner.java) · [岗位出题](backend/src/main/java/com/myinterview/service/WorkspaceQuestionGenerationService.java) · [发布脚本](scripts/deploy-to-cvm.ps1)。

## 系统架构

```mermaid
flowchart LR
    UI["React 工作台"]
    API["Spring Boot API"]
    Auth["JWT 与 RBAC"]
    Platform[("平台 MySQL 数据库")]
    Workspace[("岗位独立数据库")]
    LLM["用户配置的 LLM"]
    Extensions["Redis / Kafka / Elasticsearch"]
    UI -->|"REST / SSE"| API
    API --> Auth
    Auth --> Platform
    API -->|"租户与成员数据"| Platform
    API -->|"成员授权后路由"| Workspace
    API -->|"岗位资料与个人模型配置"| LLM
    API -.->|"按部署配置启用"| Extensions
```

腾讯云演示环境运行应用和 MySQL。Redis、Kafka、Canal、Elasticsearch、SMTP 与 OSS 可通过配置启用，使用方式见 [部署配置](infra/README.md)。

## 本地运行

需要 JDK 21+、Maven 和 Node.js。在仓库根目录分别打开两个终端。

```powershell
# 后端的本地演示模式
mvn -f backend/pom.xml spring-boot:run

# 前端开发服务器
cd frontend
npm ci
npm run dev
```

打开 [本地工作台](http://localhost:5173/)。演示模式可体验技术知识、题库和模拟面试。验证真实账号、多租户工作区或个人模型时，按 [MySQL 与应用配置](infra/README.md) 启动完整环境。

```powershell
# 从仓库根目录验证
mvn -f backend/pom.xml test
npm --prefix frontend run build
```

## 深入查看

- 分层职责、接口流程和中间件取舍。[架构文档](docs/ARCHITECTURE.md) · [技术细节](docs/TECHNICAL_HIGHLIGHTS.md)
- 腾讯云一键同步与数据库备份。[发布说明](scripts/DEPLOY.md)
- 独立验证 Kafka Outbox 和 Canal CDC。[Kafka 本地验证](docs/KAFKA_LOCAL.md) · [Canal 本地验证](docs/CANAL_LOCAL.md)
