package com.myinterview.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.domain.Models;
import com.myinterview.repository.TechKnowledgeMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/** Published technical explanations; demo mode mirrors the production shape. */
@Service
public class TechKnowledgeService {
    private static final List<Models.TechKnowledge> DEMO_KNOWLEDGE = List.of(
            new Models.TechKnowledge(1L, "java-21", "Java 21", "后端基础",
                    "Java 21 是运行后端服务的语言版本。",
                    "把 Java 想成编写后端规则的语言：类、对象和集合帮助我们组织代码；Java 21 提供记录类等现代能力。",
                    "后端服务使用 Java 21 编译和运行，记录类用于接口数据模型。",
                    List.of("spring-boot", "maven"), 10),
            new Models.TechKnowledge(2L, "spring-boot", "Spring Boot", "后端框架",
                    "Spring Boot 用约定好的默认配置快速创建 Java Web 应用。",
                    "它会自动装配常见组件，并内置 Web 服务器，让我们专注业务代码。",
                    "提供用户、题库、面试和学习进度 REST API。",
                    List.of("spring-mvc", "spring-security"), 30),
            new Models.TechKnowledge(3L, "mysql", "MySQL 8", "数据库",
                    "MySQL 保存需要可靠持久化的业务数据。",
                    "表保存用户、题目和面试记录；事务保证一次操作的多张表要么全部成功，要么全部回滚。",
                    "所有用户数据、题库、面试快照和 Outbox 事件保存于 MySQL。",
                    List.of("mybatis", "canal"), 70),
            new Models.TechKnowledge(4L, "redis", "Redis", "缓存",
                    "Redis 是内存型键值数据库，读写非常快。",
                    "常见结构有 String、Hash、List、Set 和 ZSet；缓存热点数据可以减轻 MySQL 压力。",
                    "保存刷新令牌、页面缓存和计数器。",
                    List.of("redisson", "caffeine"), 90),
            new Models.TechKnowledge(5L, "kafka", "Apache Kafka", "消息队列",
                    "Kafka 用追加日志保存事件，让生产者和消费者解耦。",
                    "消息写入 topic 后由消费者按 offset 读取；分区提供吞吐，副本提高可靠性。",
                    "题目变更、Outbox 和索引更新通过 Kafka 异步处理。",
                    List.of("canal", "elasticsearch"), 120),
            new Models.TechKnowledge(6L, "spring-ai-rag", "Spring AI / RAG", "人工智能",
                    "RAG 先检索相关资料，再把资料交给大模型生成答案。",
                    "向量把文字变成数字；相似度检索找到相关段落，模型据此回答，能减少胡编。",
                    "题库、Markdown 和技术知识建立向量索引，供 DeepSeek 生成题目和讲解。",
                    List.of("elasticsearch", "deepseek"), 150),
            new Models.TechKnowledge(7L, "maven", "Maven", "工程化",
                    "Maven 负责依赖、编译和打包。", "pom.xml 是项目依赖清单，构建命令会按它下载组件。",
                    "GitHub Actions 用 Maven 构建后端镜像。", List.of("java-21", "spring-boot"), 20),
            new Models.TechKnowledge(8L, "spring-mvc", "Spring MVC", "Web 接口",
                    "Spring MVC 把 HTTP 请求映射到 Controller。", "Controller 接收请求，Service 处理业务并返回 JSON。",
                    "前端通过 REST 接口读取和修改题库。", List.of("spring-boot", "mybatis"), 40),
            new Models.TechKnowledge(9L, "spring-security", "Spring Security", "安全",
                    "Spring Security 负责认证和接口保护。", "认证回答你是谁，授权回答你能做什么；RBAC 通过角色限制操作。",
                    "登录、管理员审核和用户数据隔离都由它保护。", List.of("jwt", "redis"), 50),
            new Models.TechKnowledge(10L, "jwt", "JWT / OAuth2", "安全",
                    "JWT 是包含身份信息的签名令牌。", "短期 access token 配合可撤销 refresh token 兼顾安全和体验。",
                    "API 使用 Bearer JWT，刷新令牌哈希存入 MySQL，Redis 可选加速。", List.of("spring-security", "redis"), 60),
            new Models.TechKnowledge(11L, "mybatis", "MyBatis", "数据访问",
                    "MyBatis 让明确的 SQL 和 Java 方法建立映射。", "参数绑定避免注入，开发者可以直接理解查询和索引。",
                    "题库和面试查询使用 MyBatis Mapper。", List.of("mysql", "spring-boot"), 80),
            new Models.TechKnowledge(12L, "redisson", "Redisson", "分布式工具",
                    "Redisson 为 Redis 提供锁、限流器等 Java 对象。", "分布式锁让多台实例不会同时执行同一件事。",
                    "用于可选的分布式锁和任务幂等；核心面试排他由 MySQL 锁保证。", List.of("redis", "kafka"), 100),
            new Models.TechKnowledge(13L, "caffeine", "Caffeine", "本地缓存",
                    "Caffeine 是应用进程内的高性能缓存。", "它适合缓存变化少的数据，并通过 TTL 避免长期陈旧。",
                    "题库使用 Caffeine + 可选 Redis 两级缓存。", List.of("redis"), 110),
            new Models.TechKnowledge(14L, "canal", "Alibaba Canal", "数据订阅",
                    "Canal 读取 MySQL Binlog 并产生变更事件。", "Binlog 记录数据变化，Canal 模拟从库读取它。",
                    "可选 Canal TCP 桥接 Kafka，驱动下游索引更新。", List.of("mysql", "kafka"), 130),
            new Models.TechKnowledge(15L, "elasticsearch", "Elasticsearch", "搜索",
                    "Elasticsearch 用倒排索引快速搜索文本。", "文档被分词建立索引，查询不必扫描每一行。",
                    "可选索引题库和知识内容，供全文检索和 RAG 使用。", List.of("rag", "kafka"), 140),
            new Models.TechKnowledge(16L, "deepseek", "DeepSeek", "大模型",
                    "DeepSeek 负责生成通俗讲解、追问和反馈。", "提示词定义角色、背景和输出格式，流式响应边生成边显示。",
                    "配置 API key 后通过后端 SSE 接入；未配置时使用确定性演示回答。", List.of("spring-ai-rag"), 160),
            new Models.TechKnowledge(17L, "aliyun-oss", "阿里云 OSS", "基础设施",
                    "OSS 适合保存简历等二进制文件。", "数据库保存对象 key 和元数据，文件由对象存储托管。",
                    "简历 PDF 可选上传到 OSS，解析文本仍写入 MySQL。", List.of("mysql"), 170),
            new Models.TechKnowledge(18L, "spring-mail", "SMTP 邮件", "通知",
                    "SMTP 是发送邮件的标准协议。", "后端连接邮箱服务商发送验证码和通知。",
                    "邮件服务作为可选适配器，未配置时不会阻塞核心业务。", List.of("spring-boot"), 180),
            new Models.TechKnowledge(19L, "actuator", "Spring Boot Actuator", "运维",
                    "Actuator 暴露健康检查和指标端点。", "/actuator/health 告诉部署系统服务是否存活。",
                    "Compose 健康检查和生产监控读取 health、metrics。", List.of("spring-boot"), 190));

    private final TechKnowledgeMapper mapper;
    private final ObjectMapper objectMapper;
    private final boolean demoMode;

    public TechKnowledgeService(TechKnowledgeMapper mapper, ObjectMapper objectMapper,
                                @Value("${app.demo-mode:true}") boolean demoMode) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.demoMode = demoMode;
    }

    public List<Models.TechKnowledge> list() {
        if (demoMode) return DEMO_KNOWLEDGE;
        return mapper.findPublished().stream().map(this::toModel).toList();
    }

    public Models.TechKnowledge get(String slug) {
        if (slug == null || slug.isBlank()) throw new IllegalArgumentException("knowledge slug must not be blank");
        if (demoMode) return DEMO_KNOWLEDGE.stream()
                .filter(item -> item.slug().equals(slug))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("technology knowledge not found"));
        TechKnowledgeMapper.TechKnowledgeRow row = mapper.findPublishedBySlug(slug);
        if (row == null) throw new IllegalArgumentException("technology knowledge not found");
        return toModel(row);
    }

    /** Keyword search across the small published curriculum (name/category/summary/content). */
    public List<Models.TechKnowledge> search(String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) return List.of();
        String lower = keyword.trim().toLowerCase(java.util.Locale.ROOT);
        return list().stream()
                .filter(item -> matches(item, lower))
                .limit(Math.max(1, Math.min(limit, 50)))
                .toList();
    }

    private boolean matches(Models.TechKnowledge item, String lower) {
        return contains(item.name(), lower) || contains(item.category(), lower)
                || contains(item.summary(), lower) || contains(item.beginnerContent(), lower)
                || contains(item.projectUsage(), lower);
    }

    private boolean contains(String value, String lower) {
        return value != null && value.toLowerCase(java.util.Locale.ROOT).contains(lower);
    }

    private Models.TechKnowledge toModel(TechKnowledgeMapper.TechKnowledgeRow row) {
        return new Models.TechKnowledge(row.getId(), row.getSlug(), row.getName(), row.getCategory(),
                row.getSummary(), row.getBeginnerContent(), row.getProjectUsage(), relatedSlugs(row.getRelatedSlugs()),
                row.getSortOrder() == null ? 0 : row.getSortOrder());
    }

    private List<String> relatedSlugs(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<String> values = objectMapper.readValue(json, new TypeReference<List<String>>() { });
            return values == null ? List.of() : List.copyOf(values);
        } catch (JsonProcessingException ignored) {
            return List.of();
        }
    }
}
