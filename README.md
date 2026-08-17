# Interview Craft

面向小白的全栈技术学习与面试助手。项目把后端技术讲解、Markdown 题目导入、私有/公共题库、RBAC 审核和模拟面试放在同一个工作台中；所有文件均位于本目录。

## 目录

- `backend/`：Java 21 + Spring Boot 3.2.4，包含 Spring Security/JWT/RBAC、MyBatis/MySQL、Redis/Caffeine、Kafka Outbox、Elasticsearch 索引适配、DeepSeek 流式反馈、OSS/PDF 简历处理与 Actuator。
- `frontend/`：React + TypeScript + Vite，提供学习、题库、Markdown 导入、模拟面试、复盘和管理员工作区。
- `infra/`：可部署的 Docker Compose、MySQL schema/预置学习数据，以及 Redis、Kafka、Canal 和可选 Elasticsearch 服务。
- `.codex/skills/grill-me/`：需求访谈 skill。

## 运行前端

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

生产构建可运行 `npm.cmd run build`。

## Docker Compose 部署

Docker Compose 会构建前后端容器，并在生产模式下连接 MySQL、Redis、Kafka 和 Canal：

```powershell
cd infra
Copy-Item .env.example .env
# 先编辑 .env，替换所有 change-me 值。
docker compose up -d --build
```

默认浏览器入口为 `http://localhost`，后端健康检查为
`http://localhost:8080/actuator/health`。首次创建 MySQL 数据卷时会写入预置技术知识与面试题；不会依赖生产默认管理员账号。

Elasticsearch 搜索默认关闭，避免不使用搜索时成为启动阻塞项。需要启用时，将 `.env` 中的 `ELASTICSEARCH_ENABLED=true`，再运行：

```powershell
docker compose --profile search up -d --build
```

完整变量说明、Kafka topic 初始化、Redis 密码传递、DeepSeek/OSS 配置与生产管理员初始化方式见 [infra/README.md](infra/README.md)。

## 本地后端演示

需要 JDK 21 和 Maven：

```powershell
cd backend
mvn spring-boot:run
```

未配置服务时可使用 `APP_DEMO_MODE=true` 的内存演示路径；部署环境使用 `.env` 中的 `APP_DEMO_MODE=false`。生产管理员必须通过显式的 `APP_BOOTSTRAP_ADMIN_ENABLED`、`APP_BOOTSTRAP_ADMIN_EMAIL` 和 `APP_BOOTSTRAP_ADMIN_PASSWORD` 初始化，之后应立即关闭该开关。
