# Canal 本地点亮指南（MySQL binlog → Canal → Kafka）

本文记录在**本机（Windows，无 Docker）**点亮 Canal Server 1.1.8，打通「MySQL binlog → Canal（TCP 11111）→ 后端 `CanalKafkaBridge` → Kafka `canal.changes`」链路中 **Canal 一侧**的完整步骤。Kafka 的本地部署见 [KAFKA_LOCAL.md](./KAFKA_LOCAL.md)，后端桥接集成验证（`CANAL_ENABLED=true` + `KAFKA_ENABLED=true`）由主流程最后统一执行。

## 1. 版本与依赖

- Canal Server：**1.1.8**（与后端 `canal.client 1.1.8` 协议兼容）
- MySQL：8.0.35（localhost:3306，binlog 已开：`log_bin=ON`、`binlog_format=ROW`、`server_id=1`）
- Kafka：3.7.1（localhost:9092）
- Java：`D:\jdk-24\bin\java.exe`

## 2. MySQL 账号权限（关键前置）

Canal 需要 **REPLICATION SLAVE / REPLICATION CLIENT + SELECT** 权限。普通应用账号 `interview/interview123` 只有 `interview_assistant` 库的 ALL，**不能**执行 `SHOW MASTER STATUS`（报 `ERROR 1227 Access denied`）。

项目自带的 `infra/schema.sql` 已定义专用账号（本地 MySQL 中已存在，无需再授权）：

```sql
CREATE USER IF NOT EXISTS 'canal'@'%' IDENTIFIED BY 'canal';
GRANT REPLICATION SLAVE, REPLICATION CLIENT, SELECT ON *.* TO 'canal'@'%';
```

验证：

```powershell
D:\Mysql\mysql-8.0.35-winx64\bin\mysql.exe --host=127.0.0.1 --port=3306 --user=canal -pcanal -e "SHOW MASTER STATUS;"
# 返回 File=binlog.00000x、Position=... 即权限 OK
```

> 本次点亮**未执行任何授权 SQL**（canal 账号已存在且权限正确）。

## 3. 下载与解压（GitHub 直连不稳定，用 Java 下载器 + 镜像）

- 官方地址：`https://github.com/alibaba/canal/releases/download/canal-1.1.8/canal.deployer-1.1.8.tar.gz`（约 111MB）
- 沙箱中 PowerShell 无法直接 HTTPS 下载，使用 Java 下载器（支持 Range 断点续传）：

```powershell
Set-Location D:\tools\tmp
& D:\jdk-24\bin\javac.exe DownloadResume.java          # 编译一次
# GitHub 直连常被 Connection reset，走镜像（实测 gh-proxy.com 可用）：
& D:\jdk-24\bin\java.exe DownloadResume `
    "https://gh-proxy.com/https://github.com/alibaba/canal/releases/download/canal-1.1.8/canal.deployer-1.1.8.tar.gz" `
    D:\tools\canal\canal.deployer-1.1.8.tar.gz

tar -xf D:\tools\canal\canal.deployer-1.1.8.tar.gz -C D:\tools\canal
# tarball 顶层直接是 bin/conf/lib/logs/plugin，无外层目录；
# 若想保持 D:\tools\canal\canal.deployer-1.1.8\ 结构，把这几目录移进去即可
```

## 4. 配置

### 4.1 `conf/canal.properties`

```properties
canal.port = 11111                     # TCP 服务端口（后端桥接连这里，默认不变）
canal.serverMode = tcp                 # 保持 tcp；Kafka 转发由后端 CanalKafkaBridge 做，不开启 canal 自带 kafka producer
canal.destinations = example           # 默认 destination
canal.instance.tsdb.enable = false     # 1.1.8 + 本机环境兼容性：关闭 tsdb（默认 true 已改 false）
```

### 4.2 `conf/example/instance.properties`

```properties
canal.instance.mysql.slaveId=20            # 不能与 MySQL server_id=1 冲突
canal.instance.master.address=127.0.0.1:3306
canal.instance.dbUsername=canal
canal.instance.dbPassword=canal
canal.instance.connectionCharset = UTF-8
canal.instance.tsdb.enable=false           # 与 canal.properties 同步关闭
canal.instance.filter.regex=interview_assistant\\..*   # 只订阅业务库；properties 中 \\ 转义为 \，正则即 ^interview_assistant\..*$
```

## 5. 启动（受管后台 job，前台运行 java）

不要用 `Start-Process`（沙箱会回收独立进程）。用受管后台 job 直接前台跑 java，**工作目录必须设为 `bin`**（logback 的 `../logs`、`canal.conf.dir=../conf` 都相对它解析）。

```powershell
$base = 'D:\tools\canal\canal.deployer-1.1.8'
$jargs = @(
  '-Xms256m','-Xmx512m',
  '-Djava.awt.headless=true','-Djava.net.preferIPv4Stack=true','-Dfile.encoding=UTF-8',
  '-DappName=otter-canal',
  "-Dlogback.configurationFile=$base\conf\logback.xml",
  "-Dcanal.conf=$base\conf\canal.properties",
  '-cp', "$base\conf;$base\lib\*",
  'com.alibaba.otter.canal.deployer.CanalLauncher'
)
& D:\jdk-24\bin\java.exe @jargs
```

注意：

- 主类 `CanalLauncher` **不接收位置参数**，conf 必须通过 `-Dcanal.conf=<canal.properties 文件路径>` 传入（见 `bin/startup.sh` / `startup.bat`）。
- PowerShell 直接拼 `-Djava.awt.headless=true` 会被拆坏（报 `ClassNotFoundException: /awt/headless=true`），务必用参数数组 splat（`@jargs`）或整体加引号。
- JDK 24 跑 1.1.8 会打 `sun.misc.Unsafe` 弃用 WARNING，**非致命**。

## 6. 验证

### 6.1 端口与日志

```powershell
netstat -ano | findstr ":11111"   # 应显示 TCP 0.0.0.0:11111 LISTENING
# 日志（相对 bin 目录）：
#   logs\canal\canal.log          server 级日志
#   logs\example\example.log      destination=example 实例日志
```

关键日志（成功标志）：

```
canal.log:    ## start the canal server[172.27.80.1(172.27.80.1):11111]
canal.log:    ## the canal server is running now ......
example.log:  start CannalInstance for 1-example
example.log:  --> init table filter : ^interview_assistant\..*$
example.log:  ---> find start position successfully, EntryPosition[...journalName=binlog.000009,position=2929...]
example.log:  load MySQL @@version_comment : MySQL Community Server - GPL
```

### 6.2 binlog 变更事件捕获（强验证：TCP 客户端订阅）

实例日志在 INFO 级别不打印逐事件内容，直接用 canal.client 1.1.8 写个探针订阅 `destination=example`（临时文件放 `D:\tools\tmp\CanalClient.java`，不属项目代码）：

```powershell
$m = 'D:\Apache\apache-maven-3.9.11\repository'
$cp = ".;$m\com\alibaba\otter\canal.client\1.1.8\canal.client-1.1.8.jar;$m\com\alibaba\otter\canal.protocol\1.1.8\canal.protocol-1.1.8.jar;$m\com\alibaba\otter\canal.common\1.1.8\canal.common-1.1.8.jar;$m\com\google\protobuf\protobuf-java\3.6.1\protobuf-java-3.6.1.jar;$m\org\slf4j\slf4j-api\2.0.17\slf4j-api-2.0.17.jar;$m\com\google\guava\guava\22.0\guava-22.0.jar;$m\commons-lang\commons-lang\2.6\commons-lang-2.6.jar"
Set-Location D:\tools\tmp
& D:\jdk-24\bin\javac.exe -encoding UTF-8 -cp $cp CanalClient.java
& D:\jdk-24\bin\java.exe -cp $cp CanalClient
```

探针里 `connector.getWithoutAck(100, 2000L, TimeUnit.MILLISECONDS)`（1.1.8 API 签名）。同时在 MySQL 执行写操作，探针应打印：

```
[client] event: INSERT interview_assistant.canal_probe logfile=binlog.000009 logpos=5856
[client]   after=[... name: "id" ... value: "4" ... name: "note" ... value: "live-write-2" ...]
```

本次点亮实测：探针捕获 9 个 ROW 事件（CREATE/INSERT/UPDATE/DELETE + 实时注入的写操作），filter 只放行 `interview_assistant` 库，before/after 列数据完整 —— **binlog → Canal 链路确认打通**。

## 7. Kafka topic

后端桥接目标 topic 为 `canal.changes`，已显式创建（3 分区，rf=1）：

```powershell
$k = 'D:\tools\kafka\kafka_2.13-3.7.1'
java -cp "$k\libs\*" org.apache.kafka.tools.TopicCommand --bootstrap-server localhost:9092 `
     --create --topic canal.changes --partitions 3 --replication-factor 1
```

## 8. 关闭

- 停 Canal：结束 `CanalLauncher` 的 java 进程（受管后台 job kill）。数据（meta 游标）保留在 `conf\example\` 下，下次启动会从上次位置继续。
- Canal 自身不写 Kafka，Kafka 消费端为后端 `CanalKafkaBridge`（`CANAL_ENABLED=true` 且 `KAFKA_ENABLED=true` 时启用，连接 localhost:11111、destination=example，binlog 消息 base64 后发 `canal.changes`）。
