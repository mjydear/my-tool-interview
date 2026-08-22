# Kafka 本地点亮指南（Outbox → Kafka 端到端验证）

本文记录在**本机（Windows，无 Docker）**点亮 Kafka，验证「业务事务 → `outbox_events` → Kafka 中继 → topic」整条链路的方法。Compose 部署（Docker 版）见 [infra/README.md](../infra/README.md)。

## 1. 下载与解压（D 盘，不占 C 盘）

```powershell
# 下载 Kafka 3.7.1（tgz 约 115MB），放到 D:\tools\kafka
# 解压
tar -xf D:\tools\kafka\kafka_2.13-3.7.1.tgz -C D:\tools\kafka
```

## 2. KRaft 单节点配置（无 ZooKeeper）

编辑 `D:\tools\kafka\kafka_2.13-3.7.1\config\kraft\server.properties`：

```properties
# 关键配置（3.7 默认即单节点 KRaft）
process.roles=broker,controller
node.id=1
controller.quorum.voters=1@localhost:9093
listeners=PLAINTEXT://:9092,CONTROLLER://:9093
advertised.listeners=PLAINTEXT://localhost:9092
# 日志目录放 D 盘（默认 /tmp/kraft-combined-logs 在 Windows 上不可用）
log.dirs=D:/tools/kafka/data
```

## 3. 格式化存储（首次）

```powershell
$k = 'D:\tools\kafka\kafka_2.13-3.7.1'
$env:JAVA_HOME='D:\jdk-24'; $env:PATH="D:\jdk-24\bin;$env:PATH"
# 生成 cluster id
java -cp "$k\libs\*" kafka.tools.StorageTool random-uuid
# 格式化（-t 后跟上面输出的 uuid）
java -cp "$k\libs\*" kafka.tools.StorageTool format -t <UUID> -c "$k\config\kraft\server.properties"
```

> 注意：Windows 上 `kafka-storage.bat` 可能因命令行过长报 "input line is too long"，直接调 `kafka.tools.StorageTool` 主类即可。

## 4. 启动 Kafka

```powershell
java -Xmx768m -Xms256m "-Dlog4j.configuration=file:D:/tools/kafka/kafka_2.13-3.7.1/config/log4j.properties" `
     -cp "$k\libs\*" kafka.Kafka "$k\config\kraft\server.properties"
```

看到 `[KafkaRaftServer nodeId=1] Kafka Server started` 即成功；`netstat -ano | findstr 9092` 应显示 LISTENING。

## 5. 创建业务 topic

```powershell
java -cp "$k\libs\*" org.apache.kafka.tools.TopicCommand --bootstrap-server localhost:9092 `
     --create --topic interview-assistant.events --partitions 3 --replication-factor 1
```

## 6. 启动后端并开启 Kafka 中继

```powershell
cd backend
$env:APP_DEMO_MODE='false'
$env:DB_URL='jdbc:mysql://localhost:3306/interview_assistant?useSSL=false&serverTimezone=UTC'
$env:DB_USERNAME='interview'; $env:DB_PASSWORD='interview123'
$env:KAFKA_ENABLED='true'          # 开启 Outbox → Kafka 中继
$env:KAFKA_TOPIC='interview-assistant.events'
mvn spring-boot:run
```

启动日志应出现：

```
o.a.k.clients.producer.KafkaProducer : [Producer clientId=interview-assistant-backend-producer-1] Instantiated an idempotent producer.
[Producer clientId=...] Cluster ID: <与本地 broker 一致>
```

## 7. 触发并验证事件

```powershell
# 1) 登录（字段是 login 而非 email）
curl -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' `
     --data-binary '{"login":"admin@example.com","password":"admin123"}'
# 2) 创建一道题（写入 outbox_events，event_type=question.created）
curl -X POST http://localhost:8080/api/questions -H "Authorization: Bearer $TOKEN" `
     -H 'Content-Type: application/json' --data-binary '{"title":"Kafka 验证题","answer":"a","difficulty":"EASY"}'
# 3) 等待中继轮询（默认 5s），然后从 topic 消费
java -cp "$k\libs\*" kafka.tools.ConsoleConsumer --bootstrap-server localhost:9092 `
     --topic interview-assistant.events --from-beginning --max-messages 10
```

看到形如下方的消息即端到端打通：

```json
{"eventId":15,"aggregateType":"QUESTION","aggregateId":21,"type":"question.created",
 "payload":{...,"questionId":21,...},"createdAt":"..."}
```

同时可核对 MySQL：`SELECT id, event_type, status FROM outbox_events ORDER BY id DESC`，对应行应为 `PUBLISHED`（发送成功才标记，失败保持 `PENDING` 并累计重试——即 at-least-once 语义）。

## 8. 关闭

- 停后端：结束 `spring-boot:run` 进程。
- 停 Kafka：结束 `kafka.Kafka` 的 java 进程。数据保留在 `D:\tools\kafka\data`，下次直接 `java ... kafka.Kafka ...` 即可（无需重新 format）。
