export type KnowledgeSection = {
  id: string
  title: string
  paragraphs?: string[]
  terms?: { name: string; description: string }[]
  example?: { label: string; code: string }
  questions?: { prompt: string; answer: string }[]
}

export type KnowledgeArticle = {
  id: string
  name: string
  group: string
  summary: string
  sections: KnowledgeSection[]
  related?: string[]
}

export const knowledgeArticles: KnowledgeArticle[] = [
  {
    id: 'java-21',
    name: 'Java 21',
    group: '后端基础',
    summary: '从不可变数据对象到虚拟线程，理解 Java 21 在后端服务里的位置。',
    sections: [
      { id: 'records', title: '用 record 描述数据', paragraphs: ['record 会生成组件访问器、构造器、equals、hashCode 和 toString。适合传递结构明确的请求、响应和业务结果。组件引用不能在构造后重新赋值，引用指向的集合仍可能发生变化。'] },
      { id: 'threads', title: '虚拟线程适合什么场景', paragraphs: ['大量任务需要等待网络或数据库时，虚拟线程可以降低线程占用。数据库连接池、下游并发上限和 CPU 核数依然决定可承载的负载。CPU 密集任务先测执行时间和并行度。'] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['后端 Maven 项目使用 Java 21 作为编译目标。认证请求和题目等数据使用 record 表达。应用的线程模型需要单独配置，JDK 版本本身不会改变它。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: 'record 能保证对象完全不可变吗？', answer: 'record 的组件字段是 final。组件如果是可变列表，构造时还需要用 List.copyOf 等方式保存不可变视图或防御性副本。' },
        { prompt: '虚拟线程能把计算任务变快吗？', answer: '虚拟线程主要改善等待型任务的并发成本。计算吞吐仍由 CPU 和算法决定。' },
      ] },
    ],
    related: ['maven', 'spring-boot'],
  },
  {
    id: 'spring-boot',
    name: 'Spring Boot',
    group: '后端基础',
    summary: '理解自动配置、应用配置和健康检查如何让 Spring 应用跑起来。',
    sections: [
      { id: 'configuration', title: '自动配置如何生效', paragraphs: ['Boot 根据依赖、配置属性和已有 Bean 判断是否创建默认组件。以 DataSource 为例，JDBC 依赖和连接参数满足对应条件时，自动配置可创建连接池。已有合适的用户自定义 Bean 时，条件通常会让默认 Bean 退出。'] },
      { id: 'profiles', title: '应用配置与运行环境', paragraphs: ['application.yml 可定义默认配置，环境变量可提供线上使用的数据库地址和凭证。Profile 适合按运行环境选择一组配置或 Bean。排查配置问题时先确认实际激活的 Profile 和属性来源。'] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['应用使用 Spring Boot 启动 Web 服务，通过配置切换 MySQL、Redis 和搜索等集成。部署脚本请求 /actuator/health 判断服务是否健康。'], example: { label: '本地服务启动后', code: 'curl http://localhost:8080/actuator/health' } },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: 'Starter 和自动配置是什么关系？', answer: 'Starter 帮项目引入一组相关依赖。自动配置再根据这些依赖、属性值和 Bean 条件决定启用哪些组件。' },
        { prompt: '自己声明了 DataSource 后，该如何判断 Boot 是否仍在创建默认数据源？', answer: '检查装配条件报告和最终注册的 Bean。默认配置通常会判断对应类型的 Bean 是否缺失。' },
      ] },
    ],
    related: ['spring-mvc', 'actuator', 'maven'],
  },
  {
    id: 'spring-mvc',
    name: 'Spring MVC',
    group: '后端基础',
    summary: '沿着一次 REST 请求理解路由、参数绑定、校验和异常响应。',
    sections: [
      { id: 'request', title: '请求怎样进入 Controller', paragraphs: ['DispatcherServlet 接收请求，通过 HandlerMapping 找到处理方法。参数解析器构造方法参数，消息转换器负责 JSON 与 Java 对象之间的转换。Spring Security 的过滤器在业务方法执行前处理认证和访问控制。'] },
      { id: 'boundary', title: '接口参数与业务校验', terms: [
        { name: '@PathVariable', description: '绑定 URL 路径中的资源标识，例如 workspaceId。' },
        { name: '@RequestBody', description: '把 JSON 请求体映射为请求对象，可以配合 @Valid 做字段校验。' },
        { name: '@RestControllerAdvice', description: '集中将业务异常转换为一致的 HTTP 响应。资源权限仍需要在服务端检查。' },
      ] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['题库接口由 Controller 解析请求，由 Service 处理题目可见性、审核和业务状态。工作区数据的访问同时需要检查当前用户和工作区成员关系。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: '@Valid 通过后，为什么还要做业务校验？', answer: '字段校验只能确认请求的形状和取值。题目归属、工作区成员关系和当前审核状态依赖系统数据，由业务层检查。' },
      ] },
    ],
    related: ['spring-boot', 'spring-security', 'mybatis'],
  },
  {
    id: 'maven',
    name: 'Maven',
    group: '工程化',
    summary: '从依赖管理到打包部署，读懂 Java 项目的构建过程。',
    sections: [
      { id: 'purpose', title: 'Maven 解决什么问题', paragraphs: ['团队成员使用同一份 `pom.xml` 构建项目。Maven 按配置下载依赖，并依照生命周期执行编译、测试和打包。每个阶段可绑定一个或多个插件目标。'] },
      { id: 'pom', title: '读懂 pom.xml', terms: [
        { name: 'dependencies', description: '声明项目直接使用的库，例如 Spring Boot Web 和 MySQL 驱动。库还可能引入传递依赖。' },
        { name: 'dependencyManagement', description: '管理依赖的版本等默认信息。项目仍需要通过 dependencies 声明自己直接使用的依赖。' },
        { name: 'build / plugins', description: '配置编译、测试和打包插件。Spring Boot Maven 插件将应用及依赖重新打包成可执行 JAR。' },
      ] },
      { id: 'project', title: '在 Interview Craft 里怎么用', example: { label: '在仓库根目录运行', code: 'mvn -f backend/pom.xml test\nmvn -f backend/pom.xml clean package' }, paragraphs: ['第一条运行后端测试。第二条清理旧产物并重新构建 JAR，产物位于 `backend/target/`。腾讯云发布脚本先构建前端，再用 `cvm` Profile 将前端静态资源和后端一起打进 JAR。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: 'package 和 install 有什么区别？', answer: '`package` 将产物生成到 `target/`。`install` 还会把产物安装到本地 Maven 仓库，让同一台机器上的其他项目通过依赖引用它。' },
        { prompt: '如何定位某个版本是由哪个依赖传递引入的？', answer: '执行 `mvn dependency:tree` 查看引入路径和最终选用的版本，再检查项目的版本管理以及是否需要做精确的依赖排除。' },
      ] },
    ],
    related: ['java-21', 'spring-boot', 'docker'],
  },
  {
    id: 'git',
    name: 'Git',
    group: '工程化',
    summary: '区分工作区、暂存区、本地提交和远端分支，理解代码如何发布。',
    sections: [
      { id: 'areas', title: '代码处于哪个阶段', terms: [
        { name: '工作区', description: '正在编辑的文件，可能包含未跟踪文件。' },
        { name: '暂存区', description: '准备写入下一次提交的内容。' },
        { name: '本地提交', description: 'git commit 生成的版本记录，可以在本地查看和比较。' },
        { name: '远端分支', description: 'git push 成功后，协作者能从 GitHub 等远端读取对应提交。' },
      ] },
      { id: 'project', title: '检查哪些改动会发布', example: { label: '在仓库根目录运行', code: 'git status --short\ngit diff\ngit diff --staged' }, paragraphs: ['部署脚本读取本地工作区并上传构建产物。GitHub 分支只会包含已提交并推送到远端的文件，所以线上版本和 GitHub 可以处于不同状态。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: 'git fetch 和 git pull 有什么区别？', answer: 'fetch 下载远端对象并更新远端跟踪分支。pull 在 fetch 基础上按配置合并或变基到当前分支。' },
      ] },
    ],
    related: ['maven', 'docker'],
  },
  {
    id: 'docker',
    name: 'Docker / Podman',
    group: '工程化',
    summary: '理解镜像、容器和数据卷，并串起应用发布和健康检查。',
    sections: [
      { id: 'layers', title: '镜像、容器和数据卷', terms: [
        { name: '镜像', description: '包含应用与运行环境的构建产物，同一镜像可用于创建多个容器。' },
        { name: '容器', description: '镜像的一次运行实例，端口、环境变量和卷挂载在启动时配置。' },
        { name: '数据卷', description: '持久化写入独立于容器生命周期，数据库容器重建后仍能使用原有数据。' },
      ] },
      { id: 'project', title: 'Interview Craft 的部署流程', paragraphs: ['本地构建包含前端的可执行 JAR，再上传到腾讯云。服务器基于 JRE 构建应用镜像，Compose 启动应用和 MySQL 并挂载原数据库卷。脚本在重建前备份 MySQL，启动后核对首页和健康接口。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: '容器显示在运行，为什么用户还是可能访问不了？', answer: '进程启动后仍可能在等待数据库或尚未监听端口。逐层确认容器健康、端口发布、主机防火墙和云安全组，再从公网验证实际响应。' },
      ] },
    ],
    related: ['maven', 'mysql', 'actuator'],
  },
  {
    id: 'mysql',
    name: 'MySQL 8',
    group: '数据与缓存',
    summary: '用事务、索引和执行计划解释业务数据怎样安全、稳定地读写。',
    sections: [
      { id: 'transactions', title: '事务的边界', paragraphs: ['把必须一起成功的写操作放在同一个事务内。原子性约束一次操作的提交结果，隔离级别则影响并发事务之间能看到哪些数据。MySQL InnoDB 的普通快照读与加锁读有不同语义。'] },
      { id: 'index', title: '索引和执行计划', paragraphs: ['索引能减少扫描量，也占存储空间并增加写入维护成本。联合索引要结合筛选、排序和数据分布设计。先用 EXPLAIN 查看访问方式和估算行数，再用实际数据验证。'] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['平台账号和成员关系由控制库持久化。创建岗位工作区时，应用用单独的工作区数据库存储 JD 和生成题目。现有模拟面试服务保存题目快照，题库修改后仍可还原当时的面试内容。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: '联合索引 (tenant_id, status) 适合哪些查询？', answer: '它通常适合按 tenant_id 筛选，或按 tenant_id 和 status 一起筛选。只按 status 筛选时不能假定优化器会有效使用该索引，应以执行计划为准。' },
        { prompt: '如何从数据库层限制同一用户同时只有一场进行中的面试？', answer: '项目给进行中的记录生成用户标识，完成的记录生成 NULL，再对生成列建唯一索引。并发写入即使同时通过应用检查，数据库仍会拒绝重复的进行中记录。' },
      ] },
    ],
    related: ['mybatis', 'redis', 'canal'],
  },
  {
    id: 'mybatis',
    name: 'MyBatis',
    group: '数据与缓存',
    summary: '从 Mapper 接口到参数绑定，理解 SQL 怎样映射成 Java 数据。',
    sections: [
      { id: 'mapping', title: 'Mapper 负责什么', paragraphs: ['MyBatis 将 Mapper 方法映射为 SQL。输入参数经过绑定，查询结果按列和属性映射为 Java 对象。复杂查询可以保留清晰的 SQL，便于用数据库工具单独分析。'] },
      { id: 'binding', title: '参数绑定和动态查询', paragraphs: ['将用户输入作为绑定参数传给预编译语句。排序列等标识符不能作为普通参数绑定，应由服务端从允许列表中选取，再交给已定义的查询。'] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['项目使用 Mapper 读写题库与工作区成员。更新用户题目时，将题目 ID 和所有者 ID 都放进 WHERE 条件，直接在写操作时落实归属约束。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: '事务中有多个 Mapper 操作，中途失败会怎样？', answer: '多个操作加入同一个 Spring 管理的事务，而且异常符合回滚规则时，数据库一起回滚。吞掉异常或使用独立事务传播策略会改变结果。' },
      ] },
    ],
    related: ['mysql', 'spring-mvc'],
  },
  {
    id: 'redis',
    name: 'Redis',
    group: '数据与缓存',
    summary: '理解缓存命中、失效与回源，并判断何时需要本地缓存或分布式锁。',
    sections: [
      { id: 'patterns', title: '先读缓存，再回源', paragraphs: ['Cache Aside 在读取时先查缓存，缺失再读数据库并回填。更新业务数据时，先提交数据库，再使旧缓存失效。TTL 是过期保障，业务一致性还取决于失效时机和并发回填。'] },
      { id: 'failures', title: '三种常见回源压力', terms: [
        { name: '穿透', description: '反复请求不存在的数据。可以缓存短时空结果，并做参数校验和限流。' },
        { name: '击穿', description: '单个热点键失效，触发大量并发回源。可以合并同一键的并发加载。' },
        { name: '雪崩', description: '大量键集中失效，或整个缓存层不可用。可用错峰过期、流量保护和降级限制回源。' },
      ] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['题库使用 Caffeine 本地缓存，可按部署环境增加 Redis 第二级缓存。部署关闭 Redis 时，核心持久化仍使用 MySQL。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: '为什么同时使用本地缓存和 Redis？', answer: '本地缓存减少网络往返，Redis 可让多个应用进程共享缓存。多一层缓存也带来更多的失效协调，需要说明容忍的陈旧时间以及如何回源。' },
      ] },
    ],
    related: ['caffeine', 'redisson', 'mysql'],
  },
  {
    id: 'spring-security',
    name: 'Spring Security',
    group: '认证与权限',
    summary: '从身份认证走到资源授权，区分平台管理员与工作区成员的权限。',
    sections: [
      { id: 'identity', title: '认证和授权各自负责什么', paragraphs: ['认证负责识别调用者，授权负责判断这个人能执行哪些操作。Spring Security 的过滤器在请求进入 Controller 前建立认证上下文，方法和服务层可继续检查操作权限及资源归属。'] },
      { id: 'roles', title: 'RBAC 与资源归属', terms: [
        { name: '平台角色', description: '例如 USER 和 ADMIN，决定是否能执行平台题库审核等操作。' },
        { name: '工作区成员关系', description: '决定某人能否查看或编辑指定工作区。权限必须针对请求中的 workspaceId 校验。' },
      ] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['后端从已验证的登录令牌取得用户身份。普通用户的导航隐藏管理入口，后端独立限制题目审核接口，并在工作区服务内检查成员身份。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: '用户登录后，知道另一个工作区 ID 就能访问吗？', answer: '每个工作区请求都需要验证该用户的成员关系，并按操作检查相应权限。ID 是资源定位信息，不能代替权限判断。' },
        { prompt: '401 和 403 谁处理？', answer: '401 表示缺少可接受的认证。403 表示服务器理解请求，但当前身份没有执行该操作的权限。' },
      ] },
    ],
    related: ['jwt', 'spring-mvc'],
  },
  {
    id: 'kafka',
    name: 'Apache Kafka',
    group: '事件与搜索',
    summary: '理解分区顺序、消费位点，以及业务事务如何可靠地传递事件。',
    sections: [
      { id: 'delivery', title: '消息怎样存储和消费', paragraphs: ['Topic 按分区写入。消费者通过位点记录进度。需要按某个业务对象保持顺序时，应让它的消息使用稳定的分区键。Kafka 的顺序保证以分区为单位。'] },
      { id: 'outbox', title: '为什么使用 Outbox', paragraphs: ['业务数据和待发送事件写在同一个数据库事务内。中继从 Outbox 读取已提交的事件，发送成功后更新状态。遇到发送成功但状态更新失败的情况，中继重试可能产生重复消息。'] },
      { id: 'project', title: 'Interview Craft 里的用法', paragraphs: ['项目支持可选 Kafka 中继。题目变更可记录为 Outbox 事件，启用中继后异步发送。未启用 Kafka 的部署也能完成题库操作。'] },
      { id: 'interview', title: '面试题与追问', questions: [
        { prompt: '消费重复消息时，怎样避免重复执行副作用？', answer: '给事件稳定的 ID。业务处理和消费去重记录应在可协调的事务边界内落库，提交后再确认进度。外部接口也可使用其支持的幂等键。' },
      ] },
    ],
    related: ['canal', 'elasticsearch', 'mysql'],
  },
]
