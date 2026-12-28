export type Difficulty = string
export type Question = {
  id: string
  title: string
  answer: string
  explanation: string
  tags: string[]
  difficulty: Difficulty
  source: string
  status?: string
  ownerId?: number | string
}
export type ReviewQuestion = Question & { reviewComment?: string }
export type Tech = {
  id: string
  name: string
  category: string
  summary: string
  beginnerContent?: string
  projectUsage?: string
  relatedSlugs?: string[]
  mastery: number
  accent: string
  lessons: string[]
}

export const techStack: Tech[] = [
  { id: 'spring', name: 'Spring Boot', category: '后端基础', summary: '快速构建 Java 服务，约定优于配置。', mastery: 72, accent: '#3aa982', lessons: ['启动流程与自动配置', '分层架构与依赖注入', 'Actuator 监控'] },
  { id: 'security', name: 'Spring Security / JWT', category: '安全认证', summary: '用 JWT 与 Redis 保护 API，并实现 RBAC。', mastery: 58, accent: '#d98550', lessons: ['认证与授权边界', 'JWT 与刷新令牌', 'RBAC 权限模型'] },
  { id: 'mysql', name: 'MySQL + MyBatis', category: '数据持久化', summary: '事务、索引和 Mapper 驱动核心业务数据。', mastery: 81, accent: '#4e8dc9', lessons: ['事务隔离级别', '索引与执行计划', 'MyBatis 映射'] },
  { id: 'redis', name: 'Redis / Redisson', category: '缓存与并发', summary: '缓存、计数、分布式锁与热点保护。', mastery: 44, accent: '#d95a5a', lessons: ['数据结构选型', 'Lua 原子操作', '分布式锁'] },
  { id: 'events', name: 'Kafka + Canal', category: '事件驱动', summary: '从 MySQL Binlog 到 Kafka，异步更新下游索引。', mastery: 39, accent: '#8d73bc', lessons: ['Topic 与分区', '消费语义', 'Outbox + Canal'] },
  { id: 'search', name: 'Elasticsearch + RAG', category: '搜索与 AI', summary: '关键词、向量检索与 Spring AI 组合知识问答。', mastery: 26, accent: '#d9a441', lessons: ['倒排索引', '向量检索', '检索增强生成'] },
  { id: 'oss', name: '阿里云 OSS', category: '基础设施', summary: '用预签名 URL 支持简历和媒体安全直传。', mastery: 63, accent: '#46a7a0', lessons: ['对象存储模型', '预签名上传', '生命周期管理'] },
]

const techAccents = ['#3aa982', '#d98550', '#4e8dc9', '#d95a5a', '#8d73bc', '#d9a441', '#46a7a0']

const techFromApi = (item: any, index: number): Tech => {
  const beginnerContent = String(item?.beginnerContent ?? '')
  const projectUsage = String(item?.projectUsage ?? '')
  const relatedSlugs = Array.isArray(item?.relatedSlugs) ? item.relatedSlugs.map(String) : []
  const id = String(item?.slug ?? item?.id ?? `knowledge-${index}`)
  return {
    id,
    name: String(item?.name ?? id),
    category: String(item?.category ?? '技术知识'),
    summary: String(item?.summary ?? beginnerContent.slice(0, 80)),
    beginnerContent,
    projectUsage,
    relatedSlugs,
    mastery: 0,
    accent: techAccents[index % techAccents.length],
    lessons: [beginnerContent, projectUsage].filter(Boolean),
  }
}

export async function fetchKnowledge(): Promise<Tech[]> {
  try {
    const response = await fetch(`${API_BASE}/knowledge`, { headers: { Accept: 'application/json' } })
    if (!response.ok) throw new Error(`API ${response.status}`)
    const data = await response.json() as any[]
    if (Array.isArray(data) && data.length) return data.map(techFromApi)
  } catch { /* local preset data keeps the study page usable offline */ }
  return techStack
}

export const seedQuestions: Question[] = [
  { id: 'q1', title: 'Redis 缓存穿透、击穿、雪崩分别是什么？如何治理？', answer: '穿透是查询不存在数据，击穿是热点 key 失效，雪崩是大量 key 同时失效。可用布隆过滤器、互斥锁、随机过期和限流治理。', explanation: '把三种问题想成三个不同入口：根本不存在、所有人挤在一个热点上、很多热点同时失效。', tags: ['Redis', '缓存'], difficulty: '中级', source: '预置', status: '已通过' },
  { id: 'q2', title: '为什么项目使用 Kafka + Canal，而不是业务代码直接发消息？', answer: 'Canal 订阅 Binlog，保证事务提交后再产生事件；Outbox 与 Kafka 解耦业务写入和异步消费者。', explanation: '业务事务只负责写 MySQL，Canal 负责把已提交变更可靠地放大为事件。', tags: ['Kafka', 'Canal'], difficulty: '高级', source: '预置', status: '已通过' },
  { id: 'q3', title: 'Spring Security 中认证和授权的区别？', answer: '认证回答你是谁，授权回答你能做什么。JWT 携带身份声明，RBAC 决定角色可访问资源。', explanation: '登录成功只证明身份可信，接口权限还需要单独校验。', tags: ['Security', 'JWT'], difficulty: '初级', source: '预置', status: '已通过' },
  { id: 'q4', title: 'RAG 为什么要先检索再让大模型回答？', answer: '检索把问题限制在可验证知识范围，减少幻觉并支持私有资料；模型负责组织语言和引用上下文。', explanation: '先从自己的题库找证据，再让模型作答，就像开卷考试。', tags: ['RAG', 'Elasticsearch'], difficulty: '中级', source: '预置', status: '已通过' },
]

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))
const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '/api').replace(/\/$/, '')
const ACCESS_TOKEN_KEY = 'interview_access_token'
const LEGACY_ACCESS_TOKEN_KEY = 'interview_token'
const REFRESH_TOKEN_KEY = 'interview_refresh_token'
const USER_KEY = 'interview_user'

type AuthTokenResponse = {
  accessToken: string
  refreshToken?: string
  userId: number
  role: string
  login?: string
}

let refreshInFlight: Promise<boolean> | null = null

function accessToken() {
  return window.localStorage.getItem(ACCESS_TOKEN_KEY) ?? window.localStorage.getItem(LEGACY_ACCESS_TOKEN_KEY)
}

function refreshToken() {
  return window.localStorage.getItem(REFRESH_TOKEN_KEY)
}

function isDemoToken(token: string | null) {
  return token === 'demo-token'
}

function clearStoredSession() {
  window.localStorage.removeItem(ACCESS_TOKEN_KEY)
  window.localStorage.removeItem(LEGACY_ACCESS_TOKEN_KEY)
  window.localStorage.removeItem(REFRESH_TOKEN_KEY)
  window.localStorage.removeItem(USER_KEY)
}

function storeSession(result: AuthTokenResponse) {
  window.localStorage.setItem(ACCESS_TOKEN_KEY, result.accessToken)
  if (result.refreshToken) window.localStorage.setItem(REFRESH_TOKEN_KEY, result.refreshToken)
  else window.localStorage.removeItem(REFRESH_TOKEN_KEY)
  window.localStorage.setItem(USER_KEY, JSON.stringify({ userId: result.userId, role: result.role, login: result.login }))
}

async function refreshSession(): Promise<boolean> {
  const token = refreshToken()
  if (!token || refreshInFlight) return refreshInFlight ?? false

  refreshInFlight = (async () => {
    try {
      const response = await fetch(`${API_BASE}/auth/refresh`, {
        method: 'POST',
        headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken: token }),
      })
      if (!response.ok) {
        // A rejected rotation means the stored session cannot be used again.
        if (response.status >= 400 && response.status < 500) clearStoredSession()
        return false
      }
      const result = await response.json() as AuthTokenResponse
      if (!result.accessToken || !result.refreshToken) {
        clearStoredSession()
        return false
      }
      storeSession(result)
      return true
    } catch {
      // Keep credentials for transient network failures so the user can retry.
      return false
    } finally {
      refreshInFlight = null
    }
  })()
  return refreshInFlight
}

function requestHeaders(init: RequestInit, accept: string) {
  const headers = new Headers(init.headers)
  if (!headers.has('Accept')) headers.set('Accept', accept)
  // FormData must keep its own multipart Content-Type; only plain JSON bodies get the header.
  if (init.body !== undefined && init.body !== null && !(init.body instanceof FormData) && !headers.has('Content-Type')) headers.set('Content-Type', 'application/json')
  const token = accessToken()
  if (token) headers.set('Authorization', `Bearer ${token}`)
  return headers
}

async function authenticatedFetch(path: string, init: RequestInit = {}, accept = 'application/json', allowRefresh = !path.startsWith('/auth/')) {
  const tokenBeforeRequest = accessToken()
  const send = () => fetch(`${API_BASE}${path}`, { ...init, headers: requestHeaders(init, accept) })
  const response = await send()
  if (response.status !== 401 || !allowRefresh || !tokenBeforeRequest || isDemoToken(tokenBeforeRequest)) return response

  // Another failed request may already have completed rotation while this one
  // was in flight. In that case retry once with its replacement access token.
  const tokenChanged = accessToken() !== tokenBeforeRequest
  const refreshed = tokenChanged || await refreshSession()
  if (!refreshed) {
    if (!refreshToken()) clearStoredSession()
    return response
  }

  const retryResponse = await send()
  if (retryResponse.status === 401) clearStoredSession()
  return retryResponse
}

export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await authenticatedFetch(path, init)
  if (!response.ok) {
    const body = await response.json().catch(() => null) as { error?: string; message?: string } | null
    const message = body?.error || body?.message || '请求失败'
    throw new Error(`${message}（HTTP ${response.status}）`)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

const difficultyFromApi = (value: string): Difficulty => {
  const normalized = String(value ?? '').toUpperCase()
  if (normalized.includes('BEGIN') || normalized.includes('EASY') || value === '初级') return '初级'
  if (normalized.includes('ADV') || normalized.includes('HARD') || value === '高级') return '高级'
  return '中级'
}

export const questionFromApi = (item: any): Question => {
  const tags = Array.isArray(item?.tags) ? item.tags : String(item?.tags ?? '').split(/[,，\n/]/).map((v: string) => v.trim()).filter(Boolean)
  const published = Boolean(item?.published)
  const status = item?.reviewStatus === 'PENDING' ? '待审核' : item?.reviewStatus === 'REJECTED' ? '已退回' : item?.reviewStatus === 'DRAFT' ? '草稿' : '已通过'
  return { id: String(item?.id ?? `api-${Date.now()}`), title: item?.title ?? '', answer: item?.answer ?? '', explanation: item?.explanation ?? '', tags, difficulty: difficultyFromApi(item?.difficulty), source: published ? '公共题库' : '我的题库', status, ownerId: item?.ownerId == null ? undefined : item.ownerId }
}

const reviewQuestionFromApi = (item: any): ReviewQuestion => ({
  ...questionFromApi(item),
  reviewComment: typeof item?.reviewComment === 'string' ? item.reviewComment : undefined,
})

export async function fetchQuestions(): Promise<Question[]> {
  try {
    const data = await apiRequest<any[]>('/questions')
    return Array.isArray(data) ? data.map(questionFromApi) : seedQuestions
  } catch { return seedQuestions }
}

export async function login(login: string, password: string, remember = false) {
  const result = await apiRequest<AuthTokenResponse>('/auth/login', { method: 'POST', body: JSON.stringify({ login, password, remember }) })
  storeSession(result)
  return result
}

export async function register(payload: { email?: string; phone?: string; password: string }) {
  const result = await apiRequest<AuthTokenResponse>('/auth/register', { method: 'POST', body: JSON.stringify(payload) })
  storeSession(result)
  return result
}

export async function importMarkdown(markdown: string): Promise<Question[]> {
  try {
    const data = await apiRequest<any>('/questions/import', { method: 'POST', headers: { 'Content-Type': 'text/plain' }, body: markdown })
    const items = Array.isArray(data) ? data : [data]
    if (items.length && items.some(Boolean)) return items.filter(Boolean).map(questionFromApi)
  } catch { /* demo fallback */ }
  await wait(250)
  const blocks = markdown.split(/\n(?=#+\s)/).map((b) => b.trim()).filter(Boolean)
  return blocks.map((block, index) => {
    const heading = block.match(/^#+\s+(.+)/)?.[1] ?? block.split('\n')[0]
    const tags = [...heading.matchAll(/#([\w\u4e00-\u9fff-]+)/g)].map((m) => m[1])
    return { id: `import-${Date.now()}-${index}`, title: heading.replace(/#[\w\u4e00-\u9fff-]+/g, '').trim(), answer: 'AI 会根据你的技术栈生成参考答案。', explanation: '导入后可以继续编辑讲解；接入 DeepSeek 后使用流式接口。', tags: tags.length ? tags : ['待整理'], difficulty: '中级', source: '我的题库', status: '已通过' }
  })
}

export async function fetchPendingQuestions(): Promise<ReviewQuestion[]> {
  const data = await apiRequest<any[]>('/questions/pending')
  return Array.isArray(data) ? data.map(reviewQuestionFromApi) : []
}

/** Original authors edit their own questions; any edit returns the question to a private DRAFT. */
export async function updateQuestion(id: string | number, payload: { title: string; answer: string; explanation: string; tags: string; difficulty: string }): Promise<Question> {
  const data = await apiRequest<any>(`/questions/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
  return questionFromApi(data)
}

/** Submits the author's draft (or corrected rejection) to the admin review queue. */
export async function publishQuestion(id: string | number): Promise<Question> {
  const data = await apiRequest<any>(`/questions/${id}/publish`, { method: 'POST' })
  return questionFromApi(data)
}

export async function reviewQuestion(id: string | number, status: 'APPROVED' | 'REJECTED', comment = ''): Promise<ReviewQuestion> {
  const data = await apiRequest<any>(`/questions/${id}/review`, {
    method: 'POST',
    body: JSON.stringify({ status, comment }),
  })
  return reviewQuestionFromApi(data)
}

export async function startInterviewApi(mode: string, difficulty: Difficulty, questionCount: number) { return apiRequest<any>('/interviews', { method: 'POST', body: JSON.stringify({ mode, difficulty, questionCount }) }) }
export async function answerInterviewApi(interviewId: string | number, turnIndex: number, answer: string) { return apiRequest<any>(`/interviews/${interviewId}/answers`, { method: 'POST', body: JSON.stringify({ turnIndex, answer }) }) }
export async function finishInterviewApi(interviewId: string | number) { return apiRequest<any>(`/interviews/${interviewId}/finish`, { method: 'POST' }) }
export async function fetchInterviews() { return apiRequest<any[]>('/interviews') }
export async function resumeInterviewApi(interviewId: string | number) { return apiRequest<any>(`/interviews/${interviewId}`) }
export async function fetchProgress() { try { return await apiRequest<any[]>('/progress') } catch { return [] } }

export type SearchResults = { questions: any[]; knowledge: Tech[] }

/** Full-text search: approved public questions (Elasticsearch) + technology knowledge (MySQL). */
export async function searchAll(q: string): Promise<SearchResults> {
  try {
    const data = await apiRequest<any>(`/search?q=${encodeURIComponent(q)}`)
    return {
      questions: Array.isArray(data?.questions) ? data.questions.map((item: any) => ({ ...item, difficulty: difficultyFromApi(item?.difficulty) })) : [],
      knowledge: Array.isArray(data?.knowledge) ? data.knowledge.map(techFromApi) : [],
    }
  } catch { return { questions: [], knowledge: [] } }
}

export type ResumeUpload = { id: number | string; fileName: string; text: string }

/** Uploads a text PDF resume. The backend extracts its text (OSS upload optional). */
export async function uploadResume(file: File): Promise<ResumeUpload> {
  const form = new FormData()
  form.append('file', file)
  return apiRequest<ResumeUpload>('/resumes', { method: 'POST', body: form })
}

export type StreamAnswerOptions = { signal?: AbortSignal }

/** Stream the backend SSE answer, falling back to deterministic demo output. */
export async function streamAnswer(
  promptOrOnToken: string | ((token: string) => void),
  onTokenOrOptions?: ((token: string) => void) | StreamAnswerOptions,
  options: StreamAnswerOptions = {},
): Promise<'deepseek' | 'demo'> {
  const prompt = typeof promptOrOnToken === 'string' ? promptOrOnToken : '请给出一条面试题的通俗讲解'
  const onToken = typeof promptOrOnToken === 'function'
    ? promptOrOnToken
    : (typeof onTokenOrOptions === 'function' ? onTokenOrOptions : undefined)
  if (!onToken) throw new Error('streamAnswer requires an onToken callback')
  const requestOptions = typeof onTokenOrOptions === 'object' ? onTokenOrOptions : options

  try {
    const response = await authenticatedFetch('/ai/stream', {
      method: 'POST',
      headers: { Accept: 'text/event-stream', 'Content-Type': 'application/json' },
      body: JSON.stringify({ prompt }),
      signal: requestOptions.signal,
    }, 'text/event-stream')
    if (!response.ok || !response.body) throw new Error(`AI stream API ${response.status}`)
    const reader = response.body.getReader()
    const decoder = new TextDecoder()
    let buffer = ''
    let done = false
    const consume = (frame: string) => {
      const data = frame.split(/\r?\n/).filter((line) => line.startsWith('data:'))
        .map((line) => line.slice(5).trimStart()).join('\n')
      if (!data || data === '[DONE]') return
      try {
        const parsed = JSON.parse(data)
        if (typeof parsed === 'string') onToken(parsed)
        else if (parsed?.token) onToken(String(parsed.token))
        else if (parsed?.content) onToken(String(parsed.content))
        else onToken(data)
      } catch { onToken(data) }
    }
    while (!done) {
      const part = await reader.read()
      done = part.done
      buffer += decoder.decode(part.value ?? new Uint8Array(), { stream: !done })
      const frames = buffer.split(/\r?\n\r?\n/)
      buffer = frames.pop() ?? ''
      frames.forEach(consume)
    }
    if (buffer.trim()) consume(buffer)
    return 'deepseek'
  } catch (error) {
    if (requestOptions.signal?.aborted) throw error
    const demo = '这是本地演示模式的回答。接入 DeepSeek 后，后端将通过 SSE 持续推送模型输出。'
    for (const token of demo) { await wait(18); onToken(token) }
    return 'demo'
  }
}

export type CurrentUser = { userId: number | string; role: string; login?: string; demo?: boolean }

export type Tenant = { id: number | string; tenantType?: string; name: string; ownerUserId?: number | string; status?: string; planCode?: string }
export type Workspace = { id: string; tenantId: number | string; ownerUserId?: number | string; name: string; companyName?: string; positionName?: string; status: string; isolationMode?: string; createdAt?: string; updatedAt?: string }
export type LlmCredential = { id: number | string; provider: string; baseUrl: string; modelName: string; tokenLast4?: string; status: string; lastTestedAt?: string; lastError?: string }

export async function fetchTenants(): Promise<Tenant[]> {
  const data = await apiRequest<any[]>('/tenants')
  return Array.isArray(data) ? data : []
}

export async function fetchWorkspaces(tenantId: number | string): Promise<Workspace[]> {
  const data = await apiRequest<any[]>(`/tenants/${tenantId}/workspaces`)
  return Array.isArray(data) ? data : []
}

export async function createWorkspace(tenantId: number | string, payload: { name: string; companyName?: string; positionName?: string }): Promise<Workspace> {
  return apiRequest<Workspace>(`/tenants/${tenantId}/workspaces`, { method: 'POST', body: JSON.stringify(payload) })
}

export async function fetchJobProfile(workspaceId: string): Promise<any> {
  return apiRequest<any>(`/workspaces/${workspaceId}/job-profile`)
}

export async function saveJobProfile(workspaceId: string, payload: { companyName?: string; positionName?: string; jdText: string }): Promise<any> {
  return apiRequest<any>(`/workspaces/${workspaceId}/job-profile`, { method: 'PUT', body: JSON.stringify(payload) })
}

export async function createWorkspaceDocument(workspaceId: string, payload: { documentType: string; fileName?: string; sourceUrl?: string; sourcePlatform?: string; content: string }): Promise<any> {
  return apiRequest<any>(`/workspaces/${workspaceId}/documents`, { method: 'POST', body: JSON.stringify(payload) })
}

export async function generateWorkspaceQuestionSet(workspaceId: string, count = 10): Promise<any> {
  return apiRequest<any>(`/workspaces/${workspaceId}/question-sets`, { method: 'POST', body: JSON.stringify({ count }) })
}

export async function fetchLlmCredentials(): Promise<LlmCredential[]> {
  const data = await apiRequest<any[]>('/me/llm-credentials')
  return Array.isArray(data) ? data : []
}

export async function saveLlmCredential(payload: { provider: string; baseUrl: string; modelName: string; token: string }): Promise<LlmCredential> {
  return apiRequest<LlmCredential>('/me/llm-credentials', { method: 'PUT', body: JSON.stringify(payload) })
}

export async function testLlmConfig(payload: { provider: string; baseUrl: string; modelName: string; token: string }): Promise<{ success?: boolean; message?: string }> {
  return apiRequest<{ success?: boolean; message?: string }>('/me/llm-credentials/test', { method: 'POST', body: JSON.stringify(payload) })
}

export async function testLlmCredential(id: number | string): Promise<{ success?: boolean; message?: string; status?: string }> {
  return apiRequest<{ success?: boolean; message?: string; status?: string }>(`/me/llm-credentials/${id}/test`, { method: 'POST' })
}

export async function deleteLlmCredential(id: number | string): Promise<void> {
  await apiRequest<void>(`/me/llm-credentials/${id}`, { method: 'DELETE' })
}

export function getCurrentUser(): CurrentUser | null {
  const raw = window.localStorage.getItem('interview_user')
  if (!raw) return null
  try { return JSON.parse(raw) as CurrentUser } catch { return null }
}
export function logout() {
  const token = refreshToken()
  clearStoredSession()
  if (!token || isDemoToken(token)) return
  void fetch(`${API_BASE}/auth/logout`, {
    method: 'POST',
    headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
    body: JSON.stringify({ refreshToken: token }),
    keepalive: true,
  }).catch(() => undefined)
}
/** Sign in with the bundled admin account when the backend is not running. */
export async function demoLogin(): Promise<CurrentUser> {
  const user: CurrentUser = { userId: 'demo-admin', role: 'ADMIN', login: 'admin@example.com', demo: true }
  clearStoredSession()
  window.localStorage.setItem(ACCESS_TOKEN_KEY, 'demo-token')
  window.localStorage.setItem(USER_KEY, JSON.stringify(user))
  return user
}
