import { useEffect, useMemo, useRef, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { BookOpen, BrainCircuit, BriefcaseBusiness, Check, ChevronRight, CircleHelp, FileText, Flame, Gauge, Headphones, LayoutDashboard, Library, Menu, Mic, Play, Plus, Search, Settings, ShieldCheck, Sparkles, Upload, UserRound, X } from 'lucide-react'
import './styles.css'
import { answerInterviewApi, createWorkspace, createWorkspaceDocument, demoLogin, fetchInterviews, fetchJobProfile, fetchKnowledge, fetchLlmCredentials, fetchTenants, fetchWorkspaces, fetchPendingQuestions, fetchProgress, fetchQuestions, finishInterviewApi, generateWorkspaceQuestionSet, getCurrentUser, importMarkdown, login, logout, publishQuestion, register, resumeInterviewApi, reviewQuestion, saveJobProfile, saveLlmCredential, seedQuestions, startInterviewApi, streamAnswer, testLlmConfig, testLlmCredential, techStack, updateQuestion, uploadResume, type CurrentUser, type Difficulty, type LlmCredential, type Question, type ReviewQuestion, type Tech, type Tenant, type Workspace } from './api'
import { KnowledgeLibrary } from './knowledge/KnowledgeLibrary'

type View = 'overview' | 'learn' | 'bank' | 'interview' | 'history' | 'workspaces' | 'admin'
type InterviewState = { status: 'setup' | 'running' | 'done'; mode: string; difficulty: Difficulty; count: number; index: number; answer: string; feedback: string; apiId?: string | number; turns?: any[]; score?: number | null; scoreDimensions?: string; summary?: string }

const normalizeInterviewDifficulty = (value: unknown, fallback: Difficulty): Difficulty => {
  const normalized = String(value ?? '').toUpperCase()
  if (normalized.includes('BEGIN') || normalized === '初级') return '初级'
  if (normalized.includes('ADV') || normalized === '高级') return '高级'
  return normalized ? '中级' : fallback
}

const currentTurnIndex = (turns: any[] | undefined) => {
  if (!Array.isArray(turns)) return 0
  const index = turns.findIndex((turn) => turn?.answer == null && turn?.answerText == null)
  return index < 0 ? turns.length : index
}
const nav: { id: View; label: string; icon: typeof LayoutDashboard }[] = [
  { id: 'overview', label: '总览', icon: LayoutDashboard }, { id: 'workspaces', label: '岗位工作区', icon: BriefcaseBusiness }, { id: 'learn', label: '技术知识', icon: BookOpen }, { id: 'bank', label: '我的题库', icon: Library }, { id: 'interview', label: '模拟面试', icon: BrainCircuit }, { id: 'history', label: '面试复盘', icon: FileText }, { id: 'admin', label: '管理后台', icon: ShieldCheck },
]

function App() {
  const [view, setView] = useState<View>('overview'); const [mobileNav, setMobileNav] = useState(false)
  const [currentUser, setCurrentUser] = useState<CurrentUser | null>(() => getCurrentUser())
  const [questions, setQuestions] = useState<Question[]>(seedQuestions); const [notice, setNotice] = useState('')
  const [tech, setTech] = useState<Tech[]>(techStack); const [search, setSearch] = useState('')
  const [selectedTech, setSelectedTech] = useState('maven')
  const [interviews, setInterviews] = useState<any[]>([])
  const [progress, setProgress] = useState<any[]>([])
  const [interview, setInterview] = useState<InterviewState>({ status: 'setup', mode: '综合面试', difficulty: '中级', count: 10, index: 0, answer: '', feedback: '' })
  const [importOpen, setImportOpen] = useState(false)
  const [authOpen, setAuthOpen] = useState(false)
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [dark, setDark] = useState(() => window.localStorage.getItem('interview_theme') === 'dark')
  useEffect(() => { document.documentElement.dataset.theme = dark ? 'dark' : 'light'; window.localStorage.setItem('interview_theme', dark ? 'dark' : 'light') }, [dark])
  useEffect(() => {
    fetchQuestions().then((items) => { if (items.length) setQuestions(items) })
    fetchKnowledge().then(setTech)
  }, [])
  useEffect(() => { if (currentUser) { fetchInterviews().then((list) => setInterviews(Array.isArray(list) ? list : [])).catch(() => { /* not logged in */ }); fetchProgress().then((list) => setProgress(Array.isArray(list) ? list : [])).catch(() => { /* not logged in */ }) } }, [currentUser?.userId])
  const filteredQuestions = useMemo(() => questions.filter((q) => `${q.title} ${q.tags.join(' ')}`.toLowerCase().includes(search.toLowerCase())), [questions, search])
  const toast = (message: string) => { setNotice(message); window.setTimeout(() => setNotice(''), 2600) }
  const handleDemoLogin = async () => { const user = await demoLogin(); setCurrentUser(user); toast('已进入演示账号：admin@example.com') }
  const handleLogout = () => { logout(); setCurrentUser(null); toast('已退出登录') }
  const startInterview = async () => {
    let apiId: string | number | undefined
    try {
      const created = await startInterviewApi(interview.mode, interview.difficulty, 10)
      apiId = created?.id
      if (created?.turns) {
        setInterview((s) => ({ ...s, status: created.status === 'COMPLETED' ? 'done' : 'running', mode: created.mode ?? s.mode, difficulty: normalizeInterviewDifficulty(created.difficulty, s.difficulty), count: created.questionCount ?? 10, index: created.currentIndex ?? currentTurnIndex(created.turns), answer: '', feedback: '', apiId, turns: created.turns }))
        return
      }
    } catch { /* fallback to local demo mode */ }
    setInterview((s) => ({ ...s, status: 'running', index: 0, answer: '', feedback: '', apiId }))
  }
  const submitAnswer = async () => {
    const current = interview
    if (current.apiId !== undefined) {
      try {
        const updated = await answerInterviewApi(current.apiId, current.index, current.answer)
        if (updated?.status === 'COMPLETED') {
          setInterview((s) => ({ ...s, status: 'done', score: updated.score ?? s.score, scoreDimensions: updated.scoreDimensions ?? s.scoreDimensions, summary: updated.summary ?? s.summary, turns: updated.turns ?? s.turns, count: updated.questionCount ?? s.count, index: updated.currentIndex ?? s.count, answer: '', feedback: '' }))
          toast('全部完成，面试已结束')
          return
        }
        if (updated && (Array.isArray(updated.turns) || updated.currentIndex != null || updated.status)) {
          // Sync the authoritative server state: server timeouts advance the
          // index with a blank answer, and the last question completes here.
          const turns = updated.turns ?? current.turns
          const nextIndex = updated.currentIndex != null ? updated.currentIndex : currentTurnIndex(turns)
          setInterview((s) => ({ ...s, turns, index: nextIndex, answer: '', feedback: '' }))
          toast('回答已保存，继续下一题')
          return
        }
      } catch { /* keep local progress */ }
    }
    setInterview((s) => ({ ...s, index: Math.min(s.count, s.index + 1), answer: '', feedback: '' })); toast('回答已保存，继续下一题')
  }
  const finishInterview = async () => {
    const current = interview
    if (current.apiId !== undefined) {
      try {
        if (current.answer.trim()) {
          const answered = await answerInterviewApi(current.apiId, current.index, current.answer)
          if (answered?.status === 'COMPLETED') {
            setInterview((s) => ({ ...s, status: 'done', score: answered.score ?? s.score, turns: answered.turns ?? s.turns, index: answered.currentIndex ?? s.count, answer: '', feedback: '' }))
            toast('面试完成，正在生成复盘')
            return
          }
        }
        const finished = await finishInterviewApi(current.apiId)
        setInterview((s) => ({ ...s, status: 'done', score: finished?.score ?? s.score, scoreDimensions: finished?.scoreDimensions ?? s.scoreDimensions, summary: finished?.summary ?? s.summary, turns: finished?.turns ?? s.turns, count: finished?.questionCount ?? s.count, index: finished?.currentIndex ?? currentTurnIndex(finished?.turns ?? s.turns), answer: '', feedback: '' }))
        toast('面试完成，正在生成复盘')
        return
      } catch { /* local completion fallback */ }
    }
    setInterview((s) => ({ ...s, status: 'done' })); toast('面试完成，正在生成复盘')
  }
  const resumeInterview = async () => {
    try {
      const interviews = await fetchInterviews()
      const active = interviews.find((item) => item?.status === 'IN_PROGRESS')
      if (!active?.id) return false
      const restored = await resumeInterviewApi(active.id)
      setInterview((s) => ({ ...s, status: restored.status === 'COMPLETED' ? 'done' : 'running', mode: restored.mode ?? s.mode, difficulty: normalizeInterviewDifficulty(restored.difficulty, s.difficulty), count: restored.questionCount ?? 10, index: restored.currentIndex ?? currentTurnIndex(restored.turns), answer: '', feedback: '', apiId: restored.id, turns: restored.turns, score: restored.score ?? s.score, scoreDimensions: restored.scoreDimensions ?? s.scoreDimensions, summary: restored.summary ?? s.summary }))
      setView('interview')
      toast('已恢复未完成面试')
      return true
    } catch { return false }
  }
  useEffect(() => { if (currentUser && !currentUser.demo) { void resumeInterview() } }, [currentUser?.userId])
  const updateQuestionInList = (updated: Question) => setQuestions((list) => list.map((item) => item.id === updated.id ? updated : item))
  const streakDays = progress.reduce((max: number, item: any) => Math.max(max, item?.streakDays ?? 0), 0)
  const visibleNav = nav.filter((item) => item.id !== 'admin' || currentUser?.role === 'ADMIN')
  const knowledgeMode = view === 'learn'
  const navigate = (next: View) => {
    setView(next)
    setMobileNav(false)
  }
  const menuButton = <button className="icon-btn menu-btn" aria-label="应用菜单"
    aria-expanded={mobileNav} aria-controls="app-sidebar" onClick={() => setMobileNav(!mobileNav)}>
    <Menu size={20} />
  </button>
  const themeButton = <button className="icon-btn" title="切换主题" aria-label="切换主题"
    onClick={() => setDark(!dark)}>{dark ? '☼' : '◐'}</button>
  const authButton = currentUser
    ? <button className="outline-btn" onClick={handleLogout}>退出</button>
    : <button className="outline-btn real-login-btn" onClick={() => setAuthOpen(true)}><UserRound size={15} />登录</button>
  return <div className={knowledgeMode ? 'app-shell knowledge-mode' : 'app-shell'}>
    <aside id="app-sidebar" className={`sidebar ${mobileNav ? 'open' : ''}`}>
      <div className="brand"><div className="brand-mark"><Sparkles size={16} /></div><span>INTERVIEW CRAFT</span></div>
      <div className="profile-mini"><div className="avatar">{currentUser?.login?.slice(0, 1).toUpperCase() ?? '林'}</div><div><strong>{currentUser?.login ?? '未登录用户'}</strong><span>{currentUser?.demo ? '演示管理员' : currentUser ? `${currentUser.role} · 已登录` : '请登录保存学习记录'}</span></div></div>
      <nav>{visibleNav.map(({ id, label, icon: Icon }) => <button key={id} className={view === id ? 'active' : ''} onClick={() => navigate(id)}><Icon size={18} /><span>{label}</span>{id === 'admin' && <em>NEW</em>}</button>)}</nav>
      <div className="sidebar-bottom">{streakDays > 0 && <div className="streak"><Flame size={17} /><div><b>{streakDays} 天</b><span>连续学习</span></div><ChevronRight size={15} /></div>}<button className="settings" onClick={() => setSettingsOpen(true)}><Settings size={17} />设置</button></div>
    </aside>
    <main className="main-content">
      {knowledgeMode ? <header className="knowledge-topbar">
        {menuButton}
        <button className="knowledge-brand" onClick={() => navigate('overview')}>
          <span className="knowledge-brand-mark"><Sparkles size={16} /></span>InterviewCraft
        </button>
        <nav className="knowledge-product-nav" aria-label="应用导航">
          {visibleNav.map(({ id, label }) => <button key={id} aria-current={view === id ? 'page' : undefined}
            onClick={() => navigate(id)}>{label}</button>)}
        </nav>
        <div className="knowledge-account-actions">
          {themeButton}
          <button className="icon-btn" title="设置" aria-label="设置" onClick={() => setSettingsOpen(true)}><Settings size={17} /></button>
          {authButton}
        </div>
      </header> : <header className="topbar">
        {menuButton}
        <div className="breadcrumb"><span>工作台</span><ChevronRight size={14} /><strong>{nav.find((n) => n.id === view)?.label}</strong></div>
        <div className="top-actions">
          <div className="ai-status"><span className="status-dot" />{currentUser?.demo ? '演示账号' : currentUser ? `${currentUser.role} · 已登录` : '未登录'}</div>
          <button className="icon-btn" title="帮助"><CircleHelp size={19} /></button>
          {themeButton}
          {authButton}
          <div className="avatar avatar-sm">{currentUser?.login?.slice(0, 1).toUpperCase() ?? '林'}</div>
        </div>
      </header>}
      {notice && <div className="toast"><Check size={15} />{notice}</div>}
      {knowledgeMode ? <KnowledgeLibrary topics={tech} selected={selectedTech} onSelect={setSelectedTech}
        onOpenQuestion={(title) => { setSearch(title); navigate('bank') }} />
        : <div className="page-wrap">
          {view === 'overview' && <Overview onNavigate={navigate} tech={tech} interviews={interviews} progress={progress} currentUser={currentUser} />}
          {view === 'workspaces' && <Workspaces currentUser={currentUser} onToast={toast} />}
          {view === 'bank' && <Bank questions={filteredQuestions} search={search} setSearch={setSearch} onImport={() => setImportOpen(true)} onToast={toast} currentUser={currentUser} onQuestionChanged={updateQuestionInList} />}
          {view === 'interview' && <Interview state={interview} setState={setInterview} start={startInterview} submit={submitAnswer} finish={finishInterview} />}
          {view === 'history' && <History setInterview={setInterview} setView={setView} />}
          {view === 'admin' && currentUser?.role === 'ADMIN' && <Admin isAdmin onToast={toast} />}
        </div>}
    </main>
    {importOpen && <ImportModal onClose={() => setImportOpen(false)} onImported={(items) => { setQuestions((q) => [...items, ...q]); setImportOpen(false); toast(`已导入 ${items.length} 道题目`) }} />}
    {authOpen && <AuthModal onClose={() => setAuthOpen(false)} onAuthenticated={(user, message) => { setCurrentUser(user); setAuthOpen(false); toast(message) }} />}
    {settingsOpen && <SettingsModal onClose={() => setSettingsOpen(false)} dark={dark} setDark={setDark} currentUser={currentUser} onToast={toast} />}
  </div>
}

function Workspaces({ currentUser, onToast }: { currentUser: CurrentUser | null; onToast: (message: string) => void }) {
  const [tenants, setTenants] = useState<Tenant[]>([])
  const [tenantId, setTenantId] = useState<number | string | null>(null)
  const [workspaces, setWorkspaces] = useState<Workspace[]>([])
  const [name, setName] = useState('')
  const [companyName, setCompanyName] = useState('')
  const [positionName, setPositionName] = useState('')
  const [selectedWorkspace, setSelectedWorkspace] = useState<Workspace | null>(null)
  const [jdText, setJdText] = useState('')
  const [savingProfile, setSavingProfile] = useState(false)
  const [generating, setGenerating] = useState(false)
  const [generated, setGenerated] = useState<any[]>([])
  const [loading, setLoading] = useState(false)
  const [creating, setCreating] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!currentUser || currentUser.demo) return
    setLoading(true)
    fetchTenants()
      .then((items) => {
        setTenants(items)
        setTenantId(items[0]?.id ?? null)
      })
      .catch(() => setError('无法读取租户信息，请重新登录后重试。'))
      .finally(() => setLoading(false))
  }, [currentUser?.userId])

  useEffect(() => {
    if (tenantId == null) return
    fetchWorkspaces(tenantId).then(setWorkspaces).catch(() => setError('无法读取岗位工作区。'))
  }, [tenantId])

  useEffect(() => {
    if (!selectedWorkspace) return
    fetchJobProfile(selectedWorkspace.id).then((profile) => setJdText(profile?.jd_text ?? profile?.jdText ?? '')).catch(() => setJdText(''))
  }, [selectedWorkspace?.id])

  const create = async (event: React.FormEvent) => {
    event.preventDefault()
    if (tenantId == null || !name.trim()) return
    setCreating(true)
    setError('')
    try {
      const created = await createWorkspace(tenantId, { name: name.trim(), companyName: companyName.trim(), positionName: positionName.trim() })
      setWorkspaces((items) => [created, ...items])
      setName(''); setCompanyName(''); setPositionName('')
      onToast(created.status === 'READY' ? '岗位工作区已创建' : '工作区已创建，数据库正在准备中')
    } catch { setError('创建工作区失败，请确认租户和数据库配置。') } finally { setCreating(false) }
  }

  const saveProfile = async () => {
    if (!selectedWorkspace || !jdText.trim()) { setError('请先填写岗位 JD。'); return }
    setSavingProfile(true); setError('')
    try { await saveJobProfile(selectedWorkspace.id, { companyName: selectedWorkspace.companyName, positionName: selectedWorkspace.positionName, jdText }); onToast('岗位 JD 已保存') }
    catch { setError('岗位 JD 保存失败，请确认工作区数据库已就绪。') }
    finally { setSavingProfile(false) }
  }

  const generate = async () => {
    if (!selectedWorkspace) return
    setGenerating(true); setError('')
    try { const result = await generateWorkspaceQuestionSet(selectedWorkspace.id, 10); setGenerated(Array.isArray(result?.questions) ? result.questions : []); onToast(`已生成 ${result?.count ?? 0} 道岗位题目`) }
    catch { setError('题目生成失败，请先保存 JD 并配置自己的 LLM Token。') }
    finally { setGenerating(false) }
  }

  if (!currentUser) return <div className="empty-state"><BriefcaseBusiness size={28} /><h2>请先登录</h2><p>登录后可以创建自己的岗位工作区。</p></div>
  if (currentUser.demo) return <div className="empty-state"><BriefcaseBusiness size={28} /><h2>演示账号不支持工作区</h2><p>请使用真实账号登录后创建岗位工作区。</p></div>
  return <>
    <div className="page-title"><div><p className="eyebrow">JOB WORKSPACES</p><h1>岗位工作区</h1><p>每个岗位拥有独立资料、题库和模拟面试。</p></div><div className="workspace-count">{workspaces.length} 个岗位</div></div>
    {tenants.length > 1 && <label className="workspace-select"><span>当前租户</span><select value={String(tenantId ?? '')} onChange={(event) => setTenantId(event.target.value)}>{tenants.map((tenant) => <option key={String(tenant.id)} value={String(tenant.id)}>{tenant.name}</option>)}</select></label>}
    <div className="workspace-layout">
      <form className="workspace-create" onSubmit={create}><div className="aside-label"><Plus size={15} />新建岗位</div><label className="auth-field"><span>工作区名称</span><input value={name} onChange={(event) => setName(event.target.value)} placeholder="例如：腾讯 Java 后端" required /></label><label className="auth-field"><span>公司</span><input value={companyName} onChange={(event) => setCompanyName(event.target.value)} placeholder="可选" /></label><label className="auth-field"><span>岗位</span><input value={positionName} onChange={(event) => setPositionName(event.target.value)} placeholder="可选" /></label><button className="primary-btn" disabled={creating}>{creating ? '创建中...' : '创建工作区'}<ChevronRight size={16} /></button></form>
      <div className="workspace-list">{loading ? <p className="loading-note">正在读取工作区...</p> : workspaces.length === 0 ? <div className="empty-state compact"><BriefcaseBusiness size={25} /><h2>还没有岗位工作区</h2><p>创建一个岗位后上传 JD、简历和面经。</p></div> : workspaces.map((workspace) => <article className={`workspace-card ${selectedWorkspace?.id === workspace.id ? 'selected' : ''}`} key={workspace.id} onClick={() => setSelectedWorkspace(workspace)}><div className="workspace-card-mark"><BriefcaseBusiness size={18} /></div><div><b>{workspace.name}</b><span>{[workspace.companyName, workspace.positionName].filter(Boolean).join(' · ') || '尚未填写岗位信息'}</span><small>{workspace.status === 'READY' ? '独立数据库已就绪' : workspace.status === 'FAILED' ? '数据库初始化失败' : '数据库准备中'}</small></div><span className="done-tag">{workspace.status}</span></article>)}</div>
    </div>
    {selectedWorkspace && <section className="workspace-detail"><div className="section-heading"><div><p className="eyebrow">WORKSPACE CONTEXT</p><h2>{selectedWorkspace.name}</h2><p>保存 JD 后，模型会根据当前岗位生成专属题目。</p></div><span className="pill">{selectedWorkspace.status}</span></div><label className="auth-field"><span>岗位 JD</span><textarea value={jdText} onChange={(event) => setJdText(event.target.value)} placeholder="粘贴岗位描述、技术要求和职责..." /></label><div className="workspace-detail-actions"><button className="outline-btn" onClick={() => void saveProfile()} disabled={savingProfile}>{savingProfile ? '保存中...' : '保存 JD'}</button><button className="primary-btn" onClick={() => void generate()} disabled={generating || selectedWorkspace.status !== 'READY'}>{generating ? '生成中...' : '生成岗位题目'}<Sparkles size={15} /></button></div>{generated.length > 0 && <div className="generated-list">{generated.map((item, index) => <article key={`${item.id ?? index}`}><b>{index + 1}. {item.title}</b><p>{item.reference_answer ?? item.referenceAnswer ?? ''}</p></article>)}</div>}</section>}
    {error && <p className="auth-error">{error}</p>}
  </>
}

function Overview({ onNavigate, tech, interviews, progress, currentUser }: { onNavigate: (v: View) => void; tech: Tech[]; interviews: any[]; progress: any[]; currentUser: CurrentUser | null }) { const completed = interviews.filter((item) => item?.status === 'COMPLETED'); const average = completed.length ? Math.round(completed.reduce((sum, item) => sum + (item.score ?? 0), 0) / completed.length) : null; const answered = interviews.reduce((sum, item) => sum + (Array.isArray(item?.turns) ? item.turns.filter((turn: any) => turn?.answer != null && turn.answer !== '').length : 0), 0); const masteryBySlug: Record<string, number> = {}; progress.forEach((item) => { if (item?.technology) masteryBySlug[String(item.technology)] = item.mastery ?? 0 }); const techWithMastery = tech.map((item) => ({ ...item, mastery: masteryBySlug[item.id] ?? 0 })); const overall = average ?? (techWithMastery.length ? Math.round(techWithMastery.reduce((sum, item) => sum + item.mastery, 0) / techWithMastery.length) : null); return <><section className="hero"><div><p className="eyebrow">WEDNESDAY · 12 AUG 2026</p><h1>把每一次回答，<br /><span>练成你的底气。</span></h1><p className="hero-copy">从理解技术，到说清楚项目。这里是你的全栈面试训练场。</p><button className="primary-btn" onClick={() => onNavigate('interview')}><Play size={16} fill="currentColor" />开始一次模拟面试</button></div><div className="hero-orbit"><div className="orbit-core"><Gauge size={26} /><b>{overall != null ? overall : '—'}</b><span>综合掌握度</span></div><div className="orbit-ring ring-one" /><div className="orbit-ring ring-two" /></div></section><section className="stats-grid"><Stat icon={BrainCircuit} label="模拟面试" value={String(interviews.length)} suffix="场" trend={average != null ? `平均 ${average} 分` : '暂无完成记录'} /><Stat icon={Check} label="已答题目" value={String(answered)} suffix="题" trend="基于面试记录统计" /><Stat icon={Gauge} label="平均得分" value={average != null ? String(average) : '—'} suffix="分" trend={completed.length ? `${completed.length} 场已完成` : '完成一场后显示'} /></section><div className="section-heading"><div><p className="eyebrow">YOUR PATH</p><h2>继续你的学习路径</h2></div><button className="text-btn" onClick={() => onNavigate('learn')}>查看全部 <ChevronRight size={15} /></button></div>{progress.length === 0 && <p className="mastery-hint">{currentUser ? '完成一场模拟面试后，这里会显示你的技术掌握度。' : '登录后开始练习。'}</p>}<div className="tech-grid">{techWithMastery.slice(0, 4).map((item) => <article className="tech-card" key={item.id} onClick={() => onNavigate('learn')}><div className="tech-card-top"><span className="tech-icon" style={{ background: `${item.accent}18`, color: item.accent }}>{item.name.split(/[ /+]/)[0].slice(0, 2)}</span><span className="percent">{item.mastery > 0 ? `${item.mastery}%` : '未练习'}</span></div><h3>{item.name}</h3><p>{item.summary}</p><div className="progress"><span style={{ width: `${item.mastery}%`, background: item.accent }} /></div><footer><span>{item.lessons.length} 个章节</span><span className="continue">继续学习 <ChevronRight size={14} /></span></footer></article>)}</div></> }
function Stat({ icon: Icon, label, value, suffix, trend }: { icon: typeof Flame; label: string; value: string; suffix: string; trend: string }) { return <div className="stat-card"><div className="stat-icon"><Icon size={17} /></div><div><span>{label}</span><strong>{value}<small>{suffix}</small></strong><em>{trend}</em></div></div> }

function Bank({ questions, search, setSearch, onImport, onToast, currentUser, onQuestionChanged }: { questions: Question[]; search: string; setSearch: (s: string) => void; onImport: () => void; onToast: (s: string) => void; currentUser: CurrentUser | null; onQuestionChanged: (q: Question) => void }) {
  const [editing, setEditing] = useState<Question | null>(null)
  const [favorites, setFavorites] = useState<Set<string>>(() => { try { const raw = window.localStorage.getItem('interview_favorites'); return raw ? new Set(JSON.parse(raw) as string[]) : new Set<string>() } catch { return new Set<string>() } })
  const toggleFavorite = (id: string) => { setFavorites((prev) => { const next = new Set(prev); if (next.has(id)) next.delete(id); else next.add(id); try { window.localStorage.setItem('interview_favorites', JSON.stringify([...next])) } catch { /* storage unavailable */ } return next }) }
  const isOwner = (q: Question) => q.ownerId != null && currentUser?.userId != null && String(q.ownerId) === String(currentUser.userId)
  const canSubmitForReview = (q: Question) => isOwner(q) && (q.status === '草稿' || q.status === '已退回')
  const submitForReview = async (q: Question) => {
    try {
      const updated = await publishQuestion(q.id)
      onQuestionChanged(updated)
      onToast('已提交审核，等待管理员处理')
    } catch { onToast('提交失败，请确认已登录且后端已启动') }
  }
  return <><div className="page-title"><div><p className="eyebrow">QUESTION LIBRARY</p><h1>我的题库</h1><p>导入你的 Markdown，AI 会帮你整理成可练习的题目。</p></div><button className="primary-btn" onClick={onImport}><Upload size={16} />导入 Markdown</button></div><div className="toolbar"><div className="search-box wide"><Search size={17} /><input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="搜索题目、标签..." /></div><div className="filter-group"><button className="filter active">全部 <span>{questions.length}</span></button><button className="filter">待复习 <span>3</span></button><button className="filter">公共题库</button></div></div><div className="question-list">{questions.map((q) => <article className="question-row" key={q.id}><div className="q-main"><div className="q-meta"><span className={`difficulty ${q.difficulty}`}>{q.difficulty}</span><span>{q.source}</span>{q.status && q.status !== '已通过' && <span className="reviewing">{q.status}</span>}</div><h3>{q.title}</h3><div className="tags">{q.tags.map((t) => <span key={t}>#{t}</span>)}</div></div><div className="q-actions"><button className={`icon-btn ${favorites.has(q.id) ? 'fav-active' : ''}`} title={favorites.has(q.id) ? '已加入练习' : '加入练习'} onClick={() => { toggleFavorite(q.id); onToast(favorites.has(q.id) ? '已从练习列表移除' : '已加入练习列表') }}>{favorites.has(q.id) ? <Check size={17} /> : <Plus size={17} />}</button>{canSubmitForReview(q) && <button className="outline-btn" onClick={() => void submitForReview(q)}>提交审核</button>}{isOwner(q) ? <button className="outline-btn" onClick={() => setEditing(q)}>编辑</button> : <button className="outline-btn" onClick={() => onToast('仅原作者可以编辑该题目')}>编辑</button>}<ChevronRight size={17} /></div></article>)}</div>{editing && <EditQuestionModal question={editing} onClose={() => setEditing(null)} onSaved={(updated) => { onQuestionChanged(updated); setEditing(null); onToast('已保存，题目回到草稿状态，重新提交审核通过后才能公开') }} />}</> }

function EditQuestionModal({ question, onClose, onSaved }: { question: Question; onClose: () => void; onSaved: (q: Question) => void }) {
  const [title, setTitle] = useState(question.title)
  const [answer, setAnswer] = useState(question.answer ?? '')
  const [explanation, setExplanation] = useState(question.explanation ?? '')
  const [tags, setTags] = useState(question.tags.join(', '))
  const [difficulty, setDifficulty] = useState<Difficulty>(question.difficulty)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => { if (event.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose])
  const submit = async () => {
    if (!title.trim()) { setError('题目不能为空。'); return }
    setSaving(true); setError('')
    try {
      const updated = await updateQuestion(question.id, { title: title.trim(), answer, explanation, tags, difficulty })
      onSaved(updated)
    } catch { setError('保存失败，请确认已登录且后端已启动。') }
    finally { setSaving(false) }
  }
  return <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose() }}><section className="modal edit-modal" role="dialog" aria-modal="true" aria-labelledby="edit-title"><div className="modal-head"><div><p className="eyebrow">EDIT QUESTION</p><h2 id="edit-title">编辑题目</h2></div><button className="icon-btn" type="button" title="关闭" onClick={onClose}><X size={19} /></button></div><p className="modal-copy">编辑后题目会回到私有草稿状态，重新提交审核通过后才能回到公共题库。</p><div className="auth-form"><label className="auth-field"><span>题目</span><input value={title} onChange={(event) => setTitle(event.target.value)} /></label><label className="auth-field"><span>参考答案</span><textarea value={answer} onChange={(event) => setAnswer(event.target.value)} /></label><label className="auth-field"><span>讲解</span><textarea value={explanation} onChange={(event) => setExplanation(event.target.value)} /></label><label className="auth-field"><span>标签（逗号分隔）</span><input value={tags} onChange={(event) => setTags(event.target.value)} /></label><label className="auth-field"><span>难度</span><div className="segmented">{(['初级', '中级', '高级'] as Difficulty[]).map((d) => <button type="button" className={difficulty === d ? 'selected' : ''} onClick={() => setDifficulty(d)} key={d}>{d}</button>)}</div></label>{error && <p className="auth-error" role="alert">{error}</p>}<button className="primary-btn auth-submit" type="button" disabled={saving} onClick={() => void submit()}>{saving ? '保存中...' : '保存'}<ChevronRight size={16} /></button></div></section></div>
}

function Interview({ state, setState, start, submit, finish }: { state: InterviewState; setState: React.Dispatch<React.SetStateAction<InterviewState>>; start: () => void; submit: () => void; finish: () => void }) { if (state.status === 'running') return <RunningInterview state={state} setState={setState} submit={submit} finish={finish} />; if (state.status === 'done') return <DoneInterview state={state} onAgain={() => setState((current) => ({ ...current, status: 'setup', index: 0, apiId: undefined, turns: undefined, score: undefined }))} />; return <SetupInterview state={state} setState={setState} start={start} /> }
function SetupInterview({ state, setState, start }: { state: InterviewState; setState: React.Dispatch<React.SetStateAction<InterviewState>>; start: () => void }) { const [resumeName, setResumeName] = useState(''); const [resumeText, setResumeText] = useState(''); const [uploading, setUploading] = useState(false); const resumeInputRef = useRef<HTMLInputElement>(null); const handleResumeFile = async (file: File | undefined) => { if (!file) return; if (file.type !== 'application/pdf' && !file.name.toLowerCase().endsWith('.pdf')) { window.alert('请选择 PDF 简历文件。'); return } if (file.size > 5 * 1024 * 1024) { window.alert('简历不能超过 5 MB。'); return } setUploading(true); try { const result = await uploadResume(file); setResumeName(result.fileName); setResumeText(result.text ?? '') } catch { window.alert('上传失败：请确认已登录且后端已启动。') } finally { setUploading(false) } }; return <><div className="page-title"><div><p className="eyebrow">MOCK INTERVIEW</p><h1>开始一次面试</h1><p>选择你的训练方式，AI 会在结束后给出完整复盘。</p></div><div className="ai-badge"><span className="status-dot" />DeepSeek · 演示模式</div></div><div className="setup-grid"><section className="setup-card"><h3>面试模式</h3><div className="mode-options">{['技术栈专项', '综合面试', '简历专项', '自定义混合'].map((m) => <button className={state.mode.startsWith(m.replace('面试', '')) ? 'selected' : ''} onClick={() => setState((current) => ({ ...current, mode: m }))} key={m}><span>{m === '技术栈专项' ? '⌘' : m === '综合面试' ? '◈' : m === '简历专项' ? '▤' : '✣'}</span><b>{m}</b><small>{m === '简历专项' ? '基于你的 PDF 简历' : '覆盖多个核心知识点'}</small></button>)}</div></section><section className="setup-card"><h3>难度</h3><div className="segmented">{(['初级', '中级', '高级'] as Difficulty[]).map((d) => <button className={state.difficulty === d ? 'selected' : ''} onClick={() => setState((current) => ({ ...current, difficulty: d }))} key={d}>{d}<small>{d === '初级' ? '2 分钟 / 题' : d === '中级' ? '3 分钟 / 题' : '5 分钟 / 题'}</small></button>)}</div><div className="fixed-question-count"><span>固定题数</span><strong>10</strong><small>道题</small></div><div className="setup-note"><Sparkles size={16} />本场固定 10 题；回答提交后可直接进入下一题，面试结束统一评分。</div><button className="primary-btn full" onClick={start}><Play size={17} fill="currentColor" />开始面试</button></section></div><section className="setup-card resume-card"><h3>简历 PDF（可选）</h3><p className="modal-copy">上传文本型 PDF 简历，之后可选择"简历专项"面试，AI 会围绕简历内容提问。</p><input ref={resumeInputRef} className="visually-hidden" type="file" accept="application/pdf,.pdf" onChange={(event) => { void handleResumeFile(event.target.files?.[0]); event.target.value = '' }} /><div className="import-file-row"><div><b>{resumeName || '尚未选择 PDF'}</b><span>{resumeName ? '已上传并解析成功' : '支持文本型 PDF，最大 5 MB'}</span></div><button type="button" className="outline-btn" onClick={() => resumeInputRef.current?.click()} disabled={uploading}><Upload size={15} />{uploading ? '上传中...' : '选择文件'}</button></div>{resumeText && <p className="resume-preview">{resumeText.length > 240 ? resumeText.slice(0, 240) + '…' : resumeText}</p>}</section></> }
function RunningInterview({ state, setState, submit, finish }: { state: InterviewState; setState: React.Dispatch<React.SetStateAction<InterviewState>>; submit: () => void; finish: () => void }) { const [time, setTime] = useState(state.difficulty === '初级' ? 120 : state.difficulty === '中级' ? 180 : 300); const [recording, setRecording] = useState(false); const [speechUnsupported, setSpeechUnsupported] = useState(false); const recognitionRef = useRef<any>(null); const speechSupported = !!((window as any).SpeechRecognition || (window as any).webkitSpeechRecognition); const toggleRecording = () => { if (!speechSupported) { setSpeechUnsupported(true); return } if (recording) { recognitionRef.current?.stop(); setRecording(false); return } const SpeechRecognitionCtor = (window as any).SpeechRecognition || (window as any).webkitSpeechRecognition; const recognition = new SpeechRecognitionCtor(); recognition.lang = 'zh-CN'; recognition.interimResults = true; recognition.continuous = true; recognition.onresult = (event: any) => { let interim = ''; let final = ''; for (let index = event.resultIndex; index < event.results.length; index++) { const transcript = event.results[index][0].transcript; if (event.results[index].isFinal) final += transcript; else interim += transcript } setState((current) => ({ ...current, answer: ((current.answer + ' ' + final).trim() + ' ' + interim).trim() })) }; recognition.onerror = () => setRecording(false); recognition.onend = () => setRecording(false); recognitionRef.current = recognition; recognition.start(); setRecording(true) }; useEffect(() => () => { recognitionRef.current?.stop() }, []); const question = state.turns?.[state.index]?.question ?? state.turns?.[state.index]?.questionSnapshot ?? seedQuestions[state.index % seedQuestions.length]?.title ?? '正在加载题目'; useEffect(() => { setTime(state.difficulty === '初级' ? 120 : state.difficulty === '中级' ? 180 : 300) }, [state.index, state.difficulty]); useEffect(() => { const timer = window.setInterval(() => setTime((t) => { if (t > 1) return t - 1; if (state.index + 1 >= state.count) { finish(); return 0 } submit(); return 0 }), 1000); return () => window.clearInterval(timer) }, [state.index, state.count, finish, submit]); const format = `${Math.floor(time / 60).toString().padStart(2, '0')}:${(time % 60).toString().padStart(2, '0')}`; return <div className="interview-room"><div className="room-top"><div><span className="pill">{state.mode}</span><span className="room-difficulty">{state.difficulty}</span></div><div className="room-counter">{Math.min(state.index + 1, state.count)} <span>/ {state.count}</span></div><div className="timer"><span className={time < 30 ? 'warning' : ''}>{format}</span><small>剩余时间</small></div></div><div className="room-body"><section className="question-stage"><div className="question-index">QUESTION {String(Math.min(state.index + 1, state.count)).padStart(2, '0')}</div><h1>{question}</h1><p className="question-hint">可以从概念、项目实践和取舍三个角度组织你的回答。</p><textarea autoFocus value={state.answer} onChange={(e) => setState((current) => ({ ...current, answer: e.target.value }))} placeholder="在这里输入你的回答..." /><div className="answer-tools"><button className={`voice-btn ${recording ? 'recording' : ''}`} onClick={toggleRecording}><Mic size={17} />{recording ? '停止并保存' : '语音输入'}</button><span>{recording ? '正在聆听，说出你的回答…' : speechUnsupported ? '当前浏览器不支持语音识别，请直接输入文字。' : '语音识别使用浏览器能力（可降级为文字输入）。'}</span><button className="submit-answer" onClick={state.index + 1 >= state.count ? finish : submit}>{state.index + 1 >= state.count ? '完成面试' : '提交并下一题'}<ChevronRight size={16} /></button></div></section><aside className="room-aside"><div className="aside-card"><div className="aside-label"><Sparkles size={15} />AI 面试官</div><p>保持真实面试节奏。每道题限时 {state.difficulty === '初级' ? '2' : state.difficulty === '中级' ? '3' : '5'} 分钟，超时会自动提交。</p></div><div className="aside-card progress-card"><div className="aside-label">本场进度</div><div className="mini-progress"><span style={{ width: `${(state.index / state.count) * 100}%` }} /></div><b>{state.index} / {state.count} 已完成</b><small>回答会自动保存，可随时刷新继续</small></div></aside></div></div> }
function DoneInterview({ state, onAgain }: { state: InterviewState; onAgain: () => void }) {
  const [feedback, setFeedback] = useState('')
  const [streaming, setStreaming] = useState(false)
  const dimensions = useMemo(() => {
    try {
      const parsed = JSON.parse(state.scoreDimensions ?? '[]')
      return Array.isArray(parsed) ? parsed : []
    } catch { return [] }
  }, [state.scoreDimensions])
  const generateFeedback = async () => {
    setFeedback(''); setStreaming(true)
    try {
      await streamAnswer('请根据本次面试表现，给出面向小白的总结、薄弱点和下一步建议。', (token) => setFeedback((current) => current + token))
    } finally { setStreaming(false) }
  }
  return <div className="done-panel"><div className="done-icon"><Check size={30} /></div><p className="eyebrow">INTERVIEW COMPLETE</p><h1>这场面试，完成得很好。</h1><p>AI 正在整理你的回答、评分维度和改进建议。</p><div className="score-preview"><div><strong>{state.score != null ? state.score : '—'}</strong><span>综合得分</span></div><div><strong>{dimensions.length || '—'}</strong><span>能力维度</span></div><div><strong>{dimensions.length ? '3' : '—'}</strong><span>重点建议</span></div></div>{dimensions.length > 0 && <div className="dimension-list">{dimensions.map((d) => <div className="dimension-row" key={d.dimension}><div><b>{d.dimension}</b><small>{d.comment}</small></div><strong>{d.score}</strong></div>)}</div>}{state.summary && <div className="ai-feedback"><div className="aside-label"><Sparkles size={15} />复盘总结</div><p>{state.summary}</p></div>}{feedback && <div className="ai-feedback"><div className="aside-label"><Sparkles size={15} />AI 复盘 {streaming ? '生成中…' : '已完成'}</div><p>{feedback}</p></div>}<div className="done-actions"><button className="primary-btn" onClick={generateFeedback} disabled={streaming}><Sparkles size={16} />{streaming ? '生成中…' : '生成 AI 复盘'}</button><button className="outline-btn" onClick={onAgain}><Play size={16} />再来一场</button></div></div>
}

function History({ setInterview, setView }: { setInterview: React.Dispatch<React.SetStateAction<InterviewState>>; setView: (v: View) => void }) {
  const [items, setItems] = useState<any[] | null>(null)
  const [error, setError] = useState('')
  useEffect(() => {
    fetchInterviews()
      .then((list) => setItems(Array.isArray(list) ? list : []))
      .catch(() => setError('无法读取面试记录，请确认已登录且后端已启动。'))
  }, [])
  const completed = (items ?? []).filter((item) => item?.status === 'COMPLETED')
  const average = completed.length ? Math.round(completed.reduce((sum, item) => sum + (item.score ?? 0), 0) / completed.length) : null
  const open = (item: any) => {
    setInterview((s) => ({ ...s, status: 'done', mode: item.mode ?? s.mode, difficulty: normalizeInterviewDifficulty(item.difficulty, s.difficulty), count: item.questionCount ?? 10, index: item.currentIndex ?? s.index, answer: '', feedback: '', apiId: item.id, turns: item.turns, score: item.score ?? null, scoreDimensions: item.scoreDimensions ?? undefined, summary: item.summary ?? undefined }))
    setView('interview')
  }
  const formatDate = (iso?: string) => {
    if (!iso) return ''
    try {
      const date = new Date(iso)
      return `${date.getFullYear()}/${String(date.getMonth() + 1).padStart(2, '0')}/${String(date.getDate()).padStart(2, '0')}`
    } catch { return '' }
  }
  const statusLabel = (status?: string) => status === 'COMPLETED' ? '完成' : status === 'ABANDONED' ? '已放弃' : '进行中'
  if (error) return <div className="empty-state"><FileText size={28} /><h2>无法读取面试记录</h2><p>{error}</p></div>
  return <><div className="page-title"><div><p className="eyebrow">REFLECTIONS</p><h1>面试复盘</h1><p>复盘不是找错，而是把下一次回答提前练好。</p></div>{average != null && <div className="history-summary"><strong>{average}</strong><span>平均得分</span></div>}</div>{items === null ? <p className="loading-note">正在读取面试记录...</p> : items.length === 0 ? <div className="empty-state"><FileText size={28} /><h2>还没有面试记录</h2><p>完成一次模拟面试后，复盘会出现在这里。</p></div> : <div className="history-list">{items.map((item) => <article className="history-row" key={item.id} onClick={() => open(item)}><div className="history-mark"><FileText size={18} /></div><div className="history-name"><b>{item.mode ?? '模拟面试'}</b><span>{formatDate(item.startedAt ?? item.createdAt)} · {item.questionCount ?? 10} 道题 · {item.difficulty ?? ''}</span></div><div className="history-score">{item.score != null ? <><strong>{item.score}</strong><span>分</span></> : <span>—</span>}</div><span className="done-tag"><Check size={13} />{statusLabel(item.status)}</span><ChevronRight size={17} /></article>)}</div>}</> }
function Admin({ isAdmin, onToast }: { isAdmin: boolean; onToast: (s: string) => void }) { const [pending, setPending] = useState<ReviewQuestion[]>([]); const [loading, setLoading] = useState(false); const [error, setError] = useState(''); const load = async () => { if (!isAdmin) return; setLoading(true); setError(''); try { setPending(await fetchPendingQuestions()) } catch { setError('无法读取待审核题目，请确认当前账号是管理员且后端已启动。') } finally { setLoading(false) } }; useEffect(() => { void load() }, [isAdmin]); const decide = async (question: ReviewQuestion, status: 'APPROVED' | 'REJECTED') => { const comment = status === 'REJECTED' ? window.prompt('请填写退回原因')?.trim() : ''; if (status === 'REJECTED' && !comment) return; try { await reviewQuestion(question.id, status, comment); setPending((items) => items.filter((item) => item.id !== question.id)); onToast(status === 'APPROVED' ? '已通过审核' : '已退回，等待作者修改') } catch { onToast('审核失败，请稍后重试') } }; if (!isAdmin) return <div className="empty-state"><ShieldCheck size={28} /><h2>管理员专属区域</h2><p>请使用具有 ADMIN 角色的账号登录后审核公共题目。</p></div>; return <><div className="page-title"><div><p className="eyebrow">ADMIN CONSOLE</p><h1>管理后台</h1><p>审核公共题目，维护平台的预置知识内容。</p></div><div className="admin-role"><ShieldCheck size={16} />管理员</div></div><div className="admin-tabs"><button className="active">题目审核 <span>{pending.length}</span></button><button>技术知识</button><button>用户管理</button></div>{loading ? <p className="loading-note">正在读取待审核题目...</p> : error ? <p className="auth-error">{error}</p> : pending.length === 0 ? <div className="empty-state compact"><Check size={25} /><h2>没有待审核题目</h2><p>新提交的公共题目会出现在这里。</p></div> : <div className="review-list">{pending.map((q) => <article className="review-row" key={q.id}><div className="review-avatar">{q.title.slice(0, 1)}</div><div className="review-content"><div><b>{q.title}</b><span>{q.reviewComment ? `作者说明：${q.reviewComment}` : '等待管理员审核'}</span></div><div className="tags">{q.tags.map((t) => <span key={t}>#{t}</span>)}</div></div><span className="review-status">待审核</span><button className="icon-btn" title="通过" onClick={() => void decide(q, 'APPROVED')}><Check size={17} /></button><button className="icon-btn danger" title="退回" onClick={() => void decide(q, 'REJECTED')}><X size={17} /></button></article>)}</div>}</> }

function AuthModal({ onClose, onAuthenticated }: { onClose: () => void; onAuthenticated: (user: CurrentUser, message: string) => void }) {
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [identity, setIdentity] = useState('')
  const [password, setPassword] = useState('')
  const [remember, setRemember] = useState(true)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => { if (event.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  const changeMode = (nextMode: 'login' | 'register') => {
    setMode(nextMode)
    setError('')
  }

  const submit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const account = identity.trim()
    const phone = account.replace(/[\s-]/g, '')
    const isEmail = account.includes('@')
    const isPhone = /^\+?\d{6,20}$/.test(phone)
    if (!account) { setError('请输入邮箱或手机号。'); return }
    if (mode === 'register' && !isEmail && !isPhone) { setError('注册时请使用有效的邮箱或手机号。'); return }
    if (password.length < 6) { setError('密码至少需要 6 位。'); return }

    setSubmitting(true)
    setError('')
    try {
      const result = mode === 'login'
        ? await login(account, password, remember)
        : await register(isEmail ? { email: account, password } : { phone, password })
      onAuthenticated({ userId: result.userId, role: result.role, login: result.login ?? account }, mode === 'login' ? '登录成功，已同步你的学习记录。' : '注册成功，欢迎开始面试训练。')
    } catch (reason) {
      const message = reason instanceof Error ? reason.message : ''
      if (message.includes('401')) setError('账号或密码不正确。')
      else if (mode === 'register') setError('注册失败，该邮箱或手机号可能已被使用。')
      else setError('登录失败，请检查后端服务是否已启动。')
    } finally {
      setSubmitting(false)
    }
  }

  return <div className="modal-backdrop auth-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose() }}><section className="modal auth-modal" role="dialog" aria-modal="true" aria-labelledby="auth-title"><div className="modal-head"><div><p className="eyebrow">ACCOUNT</p><h2 id="auth-title">{mode === 'login' ? '登录你的账号' : '创建新账号'}</h2></div><button className="icon-btn" type="button" title="关闭" onClick={onClose}><X size={19} /></button></div><div className="auth-tabs" role="tablist" aria-label="账号操作"><button className={mode === 'login' ? 'active' : ''} type="button" onClick={() => changeMode('login')}>登录</button><button className={mode === 'register' ? 'active' : ''} type="button" onClick={() => changeMode('register')}>注册</button></div><form className="auth-form" onSubmit={submit}><label className="auth-field"><span>邮箱或手机号</span><input autoFocus autoComplete={mode === 'login' ? 'username' : 'email'} inputMode="email" value={identity} onChange={(event) => setIdentity(event.target.value)} placeholder="name@example.com / 13800138000" disabled={submitting} /></label><label className="auth-field"><span>密码</span><input type="password" autoComplete={mode === 'login' ? 'current-password' : 'new-password'} value={password} onChange={(event) => setPassword(event.target.value)} placeholder="至少 6 位" disabled={submitting} /></label>{mode === 'login' && <label className="remember-row"><input type="checkbox" checked={remember} onChange={(event) => setRemember(event.target.checked)} disabled={submitting} /><span>记住登录状态</span></label>}{error && <p className="auth-error" role="alert">{error}</p>}<button className="primary-btn auth-submit" disabled={submitting} type="submit">{submitting ? '正在处理...' : mode === 'login' ? '登录并进入' : '注册并进入'}<ChevronRight size={16} /></button></form></section></div>
}

function LlmSettings({ currentUser, onToast }: { currentUser: CurrentUser | null; onToast: (message: string) => void }) {
  const [credentials, setCredentials] = useState<LlmCredential[]>([])
  const [provider, setProvider] = useState('DEEPSEEK')
  const [baseUrl, setBaseUrl] = useState('https://api.deepseek.com')
  const [modelName, setModelName] = useState('deepseek-chat')
  const [token, setToken] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!currentUser || currentUser.demo) return
    fetchLlmCredentials().then((items) => {
      setCredentials(items)
      const current = items[0]
      if (current) { setProvider(current.provider); setBaseUrl(current.baseUrl); setModelName(current.modelName) }
    }).catch(() => setError('无法读取 LLM 配置。'))
  }, [currentUser?.userId])

  const payload = { provider, baseUrl, modelName, token }
  const test = async () => {
    if (!token.trim()) { setError('请先填写 Token。'); return }
    setBusy(true); setError('')
    try {
      const result = await testLlmConfig(payload)
      if (result.success) onToast('LLM 连接测试成功')
      else setError(result.message ?? 'LLM 连接失败')
    } catch { setError('LLM 连接失败，请检查地址、模型和 Token。') } finally { setBusy(false) }
  }
  const save = async () => {
    if (!token.trim()) { setError('保存时需要重新填写 Token。'); return }
    setBusy(true); setError('')
    try {
      const saved = await saveLlmCredential(payload)
      setCredentials([saved]); setToken(''); onToast('LLM 配置已保存')
    } catch { setError('保存失败，请检查配置。') } finally { setBusy(false) }
  }
  const testSaved = async (id: number | string) => {
    setBusy(true); setError('')
    try {
      const result = await testLlmCredential(id)
      if (result.success) { onToast('已使用已保存 Token 测试成功'); setCredentials((items) => items.map((item) => item.id === id ? { ...item, status: 'ACTIVE', lastError: undefined } : item)) }
      else setError(result.message ?? 'LLM 连接失败')
    } catch { setError('保存的 LLM 配置测试失败。') } finally { setBusy(false) }
  }
  if (!currentUser) return <div className="settings-block"><div className="settings-label"><b>LLM 配置</b><span>登录后填写自己的模型 Token</span></div></div>
  if (currentUser.demo) return <div className="settings-block"><div className="settings-label"><b>LLM 配置</b><span>演示账号不保存真实 Token，请使用注册账号</span></div></div>
  return <div className="settings-block"><div className="settings-label"><b>我的 LLM</b><span>Token 仅绑定当前账号，页面只显示连接状态</span></div><div className="llm-form"><label className="auth-field"><span>提供商</span><select value={provider} onChange={(event) => { const value = event.target.value; setProvider(value); if (value === 'DEEPSEEK') { setBaseUrl('https://api.deepseek.com'); setModelName('deepseek-chat') } }}><option value="DEEPSEEK">DeepSeek</option><option value="OPENAI_COMPATIBLE">OpenAI 兼容接口</option></select></label><label className="auth-field"><span>Base URL</span><input value={baseUrl} onChange={(event) => setBaseUrl(event.target.value)} placeholder="https://api.deepseek.com" /></label><label className="auth-field"><span>模型</span><input value={modelName} onChange={(event) => setModelName(event.target.value)} placeholder="deepseek-chat" /></label><label className="auth-field"><span>Token</span><input type="password" value={token} onChange={(event) => setToken(event.target.value)} placeholder={credentials[0]?.tokenLast4 ? `已保存 Token ····${credentials[0].tokenLast4}` : 'sk-...'} /></label><div className="llm-actions"><button type="button" className="outline-btn" onClick={() => void test()} disabled={busy}>{busy ? '测试中...' : '测试连接'}</button><button type="button" className="primary-btn" onClick={() => void save()} disabled={busy}>保存配置</button>{credentials[0] && <button type="button" className="text-btn" onClick={() => void testSaved(credentials[0].id)} disabled={busy}>测试已保存配置</button>}</div>{credentials[0] && <p className="llm-status">状态：{credentials[0].status === 'ACTIVE' ? '已连接' : credentials[0].status === 'FAILED' ? '连接失败' : '未测试'}{credentials[0].tokenLast4 ? ` · Token 尾号 ${credentials[0].tokenLast4}` : ''}</p>}{error && <p className="auth-error">{error}</p>}</div></div>
}

function SettingsModal({ onClose, dark, setDark, currentUser, onToast }: { onClose: () => void; dark: boolean; setDark: (dark: boolean) => void; currentUser: CurrentUser | null; onToast: (message: string) => void }) {
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => { if (event.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose])
  return <div className="modal-backdrop auth-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose() }}><section className="modal settings-modal" role="dialog" aria-modal="true" aria-labelledby="settings-title"><div className="modal-head"><div><p className="eyebrow">SETTINGS</p><h2 id="settings-title">设置</h2></div><button className="icon-btn" type="button" title="关闭" onClick={onClose}><X size={19} /></button></div><div className="settings-block"><div className="settings-label"><b>主题</b><span>选择工作台外观，偏好保存在本地</span></div><div className="segmented settings-theme"><button type="button" className={!dark ? 'selected' : ''} onClick={() => setDark(false)}>亮色</button><button type="button" className={dark ? 'selected' : ''} onClick={() => setDark(true)}>暗色</button></div></div><div className="settings-block"><div className="settings-label"><b>账号</b><span>{currentUser ? `${currentUser.login ?? `用户 ${currentUser.userId}`} · ${currentUser.role}${currentUser.demo ? '（演示账号）' : ''}` : '请登录'}</span></div></div><LlmSettings currentUser={currentUser} onToast={onToast} /><div className="settings-block"><div className="settings-label"><b>关于</b><span>INTERVIEW CRAFT · 版本 0.1.0</span></div><p className="settings-about">面试助手工作台：登录、题库、模拟面试、复盘与管理。</p></div></section></div>
}

function ImportModal({ onClose, onImported }: { onClose: () => void; onImported: (q: Question[]) => void }) {
  const [text, setText] = useState('## 什么是 Redis 的缓存穿透？\n\n## Spring Security 中认证和授权有什么区别？')
  const [fileName, setFileName] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const inputRef = useRef<HTMLInputElement>(null)

  const readFile = async (file: File | undefined) => {
    if (!file) return
    if (!/\.md(?:own)?$/i.test(file.name) && file.type !== 'text/markdown' && file.type !== 'text/plain') {
      setError('请选择 Markdown 或纯文本文件。')
      return
    }
    if (file.size > 2 * 1024 * 1024) {
      setError('文件不能超过 2 MB。')
      return
    }
    try {
      setText(await file.text())
      setFileName(file.name)
      setError('')
    } catch {
      setError('文件读取失败，请改用粘贴内容。')
    }
  }

  const handle = async () => {
    if (!text.trim()) { setError('请先粘贴内容或选择一个 Markdown 文件。'); return }
    setLoading(true)
    setError('')
    try {
      onImported(await importMarkdown(text))
    } catch {
      setError('解析失败，请稍后重试。')
    } finally {
      setLoading(false)
    }
  }

  return <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose() }}><section className="modal import-modal" role="dialog" aria-modal="true" aria-labelledby="import-title"><div className="modal-head"><div><p className="eyebrow">IMPORT MARKDOWN</p><h2 id="import-title">导入你的面试题</h2></div><button className="icon-btn" type="button" title="关闭" onClick={onClose}><X size={19} /></button></div><p className="modal-copy">选择本地 Markdown 文件，或直接粘贴内容。没有答案时，AI 会基于你的技术栈补充参考答案和小白讲解。</p><input ref={inputRef} className="visually-hidden" type="file" accept=".md,.markdown,text/markdown,text/plain" onChange={(event) => { void readFile(event.target.files?.[0]); event.target.value = '' }} /><div className="import-file-row"><div><b>{fileName || '尚未选择文件'}</b><span>{fileName ? '文件内容已载入，下方仍可继续编辑。' : '支持 .md、.markdown 或纯文本，最大 2 MB。'}</span></div><button type="button" className="outline-btn" onClick={() => inputRef.current?.click()}><Upload size={15} />选择文件</button></div><textarea value={text} onChange={(event) => { setText(event.target.value); setFileName(''); setError('') }} aria-label="Markdown 内容" />{error && <p className="auth-error" role="alert">{error}</p>}<div className="modal-foot"><span><Sparkles size={14} />自动解析 · 可直接编辑</span><button className="primary-btn" onClick={handle} disabled={loading}>{loading ? '解析中...' : '开始解析'}<ChevronRight size={16} /></button></div></section></div>
}

const rootElement = document.getElementById('root')
if (!rootElement) throw new Error('Application root element is missing')

createRoot(rootElement).render(<App />)

export default App
