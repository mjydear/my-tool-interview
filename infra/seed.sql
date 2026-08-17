-- Preset beginner-friendly knowledge and interview questions.
-- Production administrators are intentionally not seeded. Use the explicit
-- APP_BOOTSTRAP_ADMIN_* deployment settings documented in infra/README.md.
SET NAMES utf8mb4;

INSERT INTO tech_knowledge (slug, name, category, summary, beginner_content, project_usage, related_slugs, sort_order)
VALUES
('java-21','Java 21','后端基础','Java 21 是运行后端服务的语言版本。','把 Java 想成编写后端规则的语言：类、对象和集合帮助我们组织代码；Java 21 提供虚拟线程、记录类等现代能力。','后端服务使用 Java 21 编译和运行，记录类用于接口数据模型。','["spring-boot","maven"]',10),
('maven','Maven','工程化','Maven 负责下载依赖、编译代码和打包应用。','pom.xml 是项目的购物清单，声明 Spring Boot、MySQL 驱动等依赖；执行 mvn package 就能构建 jar 包。','GitHub Actions 使用 Maven 构建后端 Docker 镜像。','["java-21","spring-boot"]',20),
('spring-boot','Spring Boot','后端框架','Spring Boot 用约定好的默认配置快速创建 Java Web 应用。','它会自动装配常见组件，并内置 Web 服务器，让我们专注业务代码。','提供用户、题库、面试和学习进度 REST API。','["spring-mvc","spring-security"]',30),
('spring-mvc','Spring MVC','Web 接口','Spring MVC 将 HTTP 请求映射到 Controller 方法。','浏览器访问 /api/questions 时，Controller 接收请求，Service 处理业务，最后返回 JSON。','前端通过 REST 接口读取和修改题库。','["spring-boot","mybatis"]',40),
('spring-security','Spring Security','安全','Spring Security 负责认证用户和保护接口。','认证回答“你是谁”，授权回答“你能做什么”；RBAC 通过 USER/ADMIN 角色限制操作。','登录、管理员审核和用户数据隔离都由它保护。','["jwt","redis"]',50),
('jwt','JWT / OAuth2','安全','JWT 是包含用户身份信息的签名令牌。','登录成功后服务签发短期 access token 和可刷新 token；服务端验证签名而不是相信前端传来的用户 id。','API 使用 Bearer JWT，刷新令牌白名单存放在 Redis。','["spring-security","redis"]',60),
('mysql','MySQL 8','数据库','MySQL 保存需要可靠持久化的业务数据。','表保存用户、题目和面试记录；事务保证一次操作的多张表要么全部成功，要么全部回滚。','所有用户数据、题库、面试快照和 Outbox 事件保存于 MySQL。','["mybatis","canal"]',70),
('mybatis','MyBatis','数据访问','MyBatis 让 SQL 和 Java 方法建立映射。','SQL 由开发者明确写出，适合复杂查询；参数绑定避免 SQL 注入。','题库和面试查询使用 MyBatis Mapper，关键 SQL 可读、可调优。','["mysql","spring-boot"]',80),
('redis','Redis','缓存','Redis 是内存型键值数据库，读写非常快。','常见结构有 String、Hash、List、Set 和 ZSet；缓存热点数据可以减轻 MySQL 压力。','保存刷新令牌、验证码、页面缓存和计数器。','["redisson","caffeine"]',90),
('redisson','Redisson','分布式工具','Redisson 为 Redis 提供 Java 对象、锁和限流器。','分布式锁让多台应用实例不会同时执行同一件事；看门狗会自动续期锁。','用于刷新令牌操作、任务幂等和防止缓存击穿。','["redis","kafka"]',100),
('caffeine','Caffeine','本地缓存','Caffeine 是运行在应用进程内的高性能缓存。','它适合缓存很少变化、允许每个实例各存一份的数据；设置过期时间避免旧数据长期存在。','缓存技术目录和热门题目，降低重复查询延迟。','["redis"]',110),
('kafka','Apache Kafka','消息队列','Kafka 用追加日志保存事件，让生产者和消费者解耦。','消息写入 topic 后由消费者按 offset 读取；分区提供吞吐，副本提高可靠性。','题目变更、Outbox 和索引更新通过 Kafka 异步处理。','["canal","elasticsearch"]',120),
('canal','Alibaba Canal','数据订阅','Canal 读取 MySQL Binlog，把数据库变更转换成事件。','Binlog 是 MySQL 记录数据变化的日志；Canal 模拟从库读取它，不需要业务代码到处发送同步消息。','监听题库和知识内容变化，再桥接到 Kafka 更新搜索索引。','["mysql","kafka"]',130),
('elasticsearch','Elasticsearch','搜索','Elasticsearch 是面向搜索和分析的分布式引擎。','文本会被分词建立倒排索引，因此能快速按关键词、标签和难度查题。','提供技术知识、题库全文搜索和自动补全。','["rag","kafka"]',140),
('spring-ai-rag','Spring AI / RAG','人工智能','RAG 先检索相关资料，再把资料交给大模型生成答案。','向量把文字变成数字；相似度检索找到相关段落，模型据此回答，能减少胡编。','题库、Markdown 和技术知识建立向量索引，供 DeepSeek 生成题目和讲解。','["elasticsearch","deepseek"]',150),
('deepseek','DeepSeek','大模型','DeepSeek 负责生成通俗讲解、面试题、追问和反馈。','提示词告诉模型角色、背景和输出格式；流式响应可以边生成边显示。','生产环境通过配置接入 DeepSeek；未配置时使用本地演示回答。','["spring-ai-rag"]',160),
('aliyun-oss','阿里云 OSS','对象存储','OSS 用来保存图片、简历等二进制文件。','文件不适合直接塞进数据库；对象存储提供可靠容量和预签名临时地址。','简历 PDF 上传到 OSS，MySQL 只保存对象 key 和解析文本。','["mysql"]',170),
('spring-mail','SMTP 邮件','通知','SMTP 是发送邮件的标准协议。','后端连接邮箱服务商的 SMTP 地址，发送注册验证码和通知邮件。','用户邮箱注册、验证码和重要通知使用 SMTP。','["spring-boot"]',180),
('actuator','Spring Boot Actuator','运维','Actuator 暴露健康检查和指标端点。','/actuator/health 可以告诉部署系统服务是否活着，metrics 能观察请求和 JVM。','Docker 健康检查和生产监控读取 health、metrics。','["spring-boot"]',190),
('react-typescript','React + TypeScript','前端辅助','React 用组件组合界面，TypeScript 在编译时检查数据类型。','组件负责一小块 UI；类型能提前发现接口字段拼写错误。','面试工作台、题库和管理员后台使用 React + TypeScript。','["spring-mvc"]',200)
ON DUPLICATE KEY UPDATE name=VALUES(name), summary=VALUES(summary), beginner_content=VALUES(beginner_content), project_usage=VALUES(project_usage), related_slugs=VALUES(related_slugs), sort_order=VALUES(sort_order);

INSERT INTO questions (source_type, title, answer, explanation, tags, difficulty, visibility, published, review_status)
VALUES
('PRESET','Spring Boot 自动配置解决了什么问题？','Spring Boot 根据 classpath 中的依赖和 application 配置自动创建常用 Bean，减少手工 XML 配置。','把它理解为“合理默认值”：需要时可以用配置覆盖默认行为。','["spring-boot","小白"]','BEGINNER','PUBLIC',TRUE,'APPROVED'),
('PRESET','Spring Security 中认证和授权有什么区别？','认证确认用户身份，授权判断该身份是否有权限访问资源。例如登录是认证，只有 ADMIN 能审核题目是授权。','先回答“你是谁”，再回答“你能做什么”。','["security","rbac"]','BEGINNER','PUBLIC',TRUE,'APPROVED'),
('PRESET','JWT 为什么要设置过期时间？','令牌泄露后，过期时间限制攻击者可利用的窗口；短期 access token 配合可撤销的 refresh token 兼顾安全和体验。','不要把永久有效的身份凭证放在浏览器。','["jwt","security"]','INTERMEDIATE','PUBLIC',TRUE,'APPROVED'),
('PRESET','MySQL 事务的 ACID 是什么？','原子性、一致性、隔离性和持久性。事务让面试创建、题目快照和事件写入保持一致。','例如 Outbox 与业务写入在同一事务内，避免只写成功一边。','["mysql","transaction"]','INTERMEDIATE','PUBLIC',TRUE,'APPROVED'),
('PRESET','MyBatis 和 JPA 的主要区别？','MyBatis 由开发者编写 SQL 并映射结果，JPA 通过实体和 ORM 自动生成大量 SQL。MyBatis 对复杂 SQL 的控制更直接。','本项目选择 MyBatis，便于解释 SQL、索引和查询性能。','["mybatis","mysql"]','BEGINNER','PUBLIC',TRUE,'APPROVED'),
('PRESET','Redis 缓存击穿如何处理？','热点 key 失效瞬间用互斥锁或 single-flight 只允许一个请求回源，其余请求等待结果；也可以设置随机过期时间。','本项目结合 Caffeine、Redis 和 Redisson 锁。','["redis","redisson","caffeine"]','ADVANCED','PUBLIC',TRUE,'APPROVED'),
('PRESET','Kafka 的 consumer offset 有什么作用？','offset 表示消费者在某个分区读到的位置。提交 offset 后重启可以从上次位置继续，未提交则可能重复消费。','因此消费者处理必须幂等。','["kafka"]','INTERMEDIATE','PUBLIC',TRUE,'APPROVED'),
('PRESET','Canal 如何感知 MySQL 数据变化？','Canal 作为 MySQL 从库读取 Binlog，将 INSERT、UPDATE、DELETE 解析成变更事件。','业务只写数据库，异步同步由 Canal 负责。','["canal","mysql"]','INTERMEDIATE','PUBLIC',TRUE,'APPROVED'),
('PRESET','Elasticsearch 倒排索引为什么适合全文搜索？','它把词映射到包含该词的文档列表，查询时无需扫描每行文本。','索引、分词器和字段类型会影响搜索结果质量。','["elasticsearch"]','BEGINNER','PUBLIC',TRUE,'APPROVED'),
('PRESET','RAG 的基本流程是什么？','切分资料并生成向量，按问题检索相似片段，把片段和问题放入提示词，最后由模型生成答案。','检索质量决定回答上限，提示词约束决定输出格式。','["spring-ai","rag"]','INTERMEDIATE','PUBLIC',TRUE,'APPROVED'),
('PRESET','为什么简历 PDF 不直接存 MySQL？','二进制文件放对象存储更适合扩容和分发，数据库保存 OSS key、解析文本和元数据即可。','删除简历时要同时删除 OSS 对象和数据库记录。','["oss","mysql"]','BEGINNER','PUBLIC',TRUE,'APPROVED'),
('PRESET','Actuator health 端点有什么价值？','它让负载均衡或部署平台知道应用和关键依赖是否可用，便于自动摘除故障实例。','生产环境应限制敏感端点的公开范围。','["actuator","deployment"]','BEGINNER','PUBLIC',TRUE,'APPROVED');
