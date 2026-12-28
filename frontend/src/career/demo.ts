import type { CareerDocument, CareerInterview, QuestionSet } from './types'

export const demoJob = { companyName: '星桥科技', positionName: 'Java 后端开发' }

export const demoDocuments: CareerDocument[] = [
  { id: 'demo-jd', documentType: 'JD', fileName: '岗位 JD', sourceUrl: '', sourcePlatform: '', content: '负责 Java 服务开发与维护，熟悉 Spring Boot、MySQL 和 Redis。能根据线上指标定位服务性能问题，并参与高并发系统的稳定性建设。' },
  { id: 'demo-resume', documentType: 'RESUME', fileName: '示例简历摘要', sourceUrl: '', sourcePlatform: '', content: '在面试题库项目中负责搜索和缓存。为热门题目设计 Redis 缓存，以 MySQL 保存权威数据。参与缓存命中率、接口延迟和数据库回源量的监控。' },
  { id: 'demo-experience', documentType: 'INTERVIEW_EXPERIENCE', fileName: '示例面经', sourceUrl: '', sourcePlatform: '示例', content: '面试围绕热点缓存失效、数据库回源和降级策略展开追问。项目题需要讲清选型依据、故障边界和效果验证方法。' },
]

export const demoSet: QuestionSet = {
  id: 1, name: '岗位基础题集', status: 'READY', questionCount: 3,
  questions: [
    { id: 1, title: '热点缓存突然失效，怎样保护 MySQL？', questionType: '岗位技术题', difficulty: 'INTERMEDIATE', referenceAnswer: '为热点键做请求合并，限定同一时刻的回源请求数。设置等待上限和降级策略，并用回源量、命中率与 P95 延迟验证效果。', followUps: ['回源加锁超时后，调用方应该怎样降级？'], sourceCitations: [{ fileName: '岗位 JD', excerpt: '熟悉 MySQL 和 Redis，参与高并发系统稳定性建设。' }, { fileName: '示例简历摘要', excerpt: '为热门题目设计 Redis 缓存。' }] },
    { id: 2, title: '如何判断一个 SQL 是否需要新增索引？', questionType: '岗位技术题', difficulty: 'INTERMEDIATE', referenceAnswer: '先用慢查询和执行计划确认访问路径，估算扫描行数。再比较新增索引前后的读写开销与查询延迟。', followUps: ['怎样评估复合索引中字段的顺序？'], sourceCitations: [{ fileName: '岗位 JD', excerpt: '能根据线上指标定位服务性能问题。' }] },
    { id: 3, title: '为什么在事务提交后再发布题库更新事件？', questionType: '项目深挖题', difficulty: 'INTERMEDIATE', referenceAnswer: '将业务结果和事件记录写入同一个本地事务。事务提交后异步发送事件，消费端通过稳定的事件标识保证幂等，并用重试和监控处理发送失败。', followUps: ['事件发送成功后，进程在更新发送状态前退出，如何处理？'], sourceCitations: [{ fileName: '示例简历摘要', excerpt: '以 MySQL 保存权威数据。' }] },
  ],
}

export const demoReview: CareerInterview = {
  id: 1, workspaceId: 'demo', questionSetId: 1, mode: '岗位模拟面试', difficulty: 'INTERMEDIATE', status: 'COMPLETED', currentIndex: 3, questionCount: 3, score: null, reviewStatus: 'RULES',
  summary: '示例建议围绕方案边界、异常处理和验证指标展开。',
  turns: demoSet.questions!.map((question, index) => ({
    id: index + 1, questionId: question.id, sequenceNo: index + 1, questionSnapshot: question.title, referenceAnswerSnapshot: question.referenceAnswer, followUps: question.followUps, sourceCitations: question.sourceCitations,
    answer: ['可以用互斥锁，让第一个请求查数据库，并将结果重新写入缓存。', '我会先看慢 SQL 日志，再通过 EXPLAIN 看有没有走索引。', '避免事务回滚后，其他服务却已经收到了更新事件。'][index],
    feedback: ['补充锁粒度、等待上限和降级行为，并说明会观察哪些指标。', '结合扫描行数与查询耗时，补充索引对写入和存储的成本。', '补充事件记录、可靠重试与消费幂等，说明各环节失败后的恢复方式。'][index], score: null,
  })),
}
