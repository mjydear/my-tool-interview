import { useEffect, useRef, useState } from 'react'
import { ArrowRight, BookOpen, BriefcaseBusiness, Check, ChevronRight, CirclePlus, ClipboardCheck, FileText, History, LogOut, Play, Settings2, Sparkles, UserRound, X } from 'lucide-react'
import { createWorkspace, fetchLlmCredentials, fetchTenants, fetchWorkspaces, type CurrentUser, type Tenant, type Workspace } from '../api'
import { fetchCareerInterview, fetchWorkspaceBundle, startCareerInterview } from './api'
import { demoDocuments, demoJob, demoReview, demoSet } from './demo'
import { InterviewPage, ReviewPage } from './InterviewPage'
import { QuestionSets } from './QuestionSets'
import { Records } from './Records'
import { ErrorNotice, errorMessage, Loading, useAlive } from './shared'
import { WorkspaceDocuments } from './WorkspaceDocuments'
import type { CareerInterview, CareerRoute, QuestionSet, WorkspaceBundle, WorkspaceTab } from './types'
import './career.css'

export type CareerAppProps = {
  currentUser: CurrentUser | null
  onLogin: () => void
  onOpenKnowledge: () => void
  onOpenBank: () => void
  onOpenHistory: () => void
  onOpenPractice: () => void
  onOpenAdmin?: () => void
  onConfigureModel: () => void
  onLogout: () => void
  modelRevision: number
}

const demoWorkspace: Workspace = { id: 'demo', tenantId: 'demo', name: demoJob.positionName, companyName: demoJob.companyName, positionName: demoJob.positionName, status: 'ACTIVE' }
const demoBundle: WorkspaceBundle = { profile: { ...demoJob, jdText: demoDocuments[0].content }, documents: demoDocuments, sets: [demoSet], records: [demoReview] }

function parseRoute(hash: string): CareerRoute {
  const parts = hash.replace(/^#\/?/, '').split('/').filter(Boolean)
  if (parts[0] !== 'career') return { kind: 'home' }
  if (parts[1] === 'demo') {
    const tab = parts[2] === 'review' ? 'review' : parts[2] === 'question-sets' ? 'question-sets' : parts[2] === 'records' ? 'records' : 'documents'
    return { kind: 'demo', tab }
  }
  if (parts[1] === 'workspaces' && parts[2]) {
    if (parts[3] === 'interviews' && parts[4]) return { kind: 'interview', workspaceId: parts[2], interviewId: Number(parts[4]), review: parts[5] === 'review' }
    const tab = parts[3] === 'question-sets' ? 'question-sets' : parts[3] === 'records' ? 'records' : 'documents'
    const setId = parts[4] ? Number(parts[4]) : undefined
    return { kind: 'workspace', workspaceId: parts[2], tab, setId }
  }
  return { kind: 'home' }
}

function navigate(hash: string) {
  if (window.location.hash === hash) window.dispatchEvent(new HashChangeEvent('hashchange'))
  else window.location.hash = hash
}

function workspaceName(workspace: Workspace) {
  return `${workspace.companyName || '未填写公司'} · ${workspace.positionName || workspace.name}`
}

function GuestLanding({ onLogin, onOpenKnowledge }: Pick<CareerAppProps, 'onLogin' | 'onOpenKnowledge'>) {
  return <section className="career-landing"><div className="career-landing-copy"><p className="career-eyebrow"><Sparkles size={14} />INTERVIEW CRAFT · 岗位准备工作台</p><h1>把一份岗位，准备成一场有把握的面试。</h1><p>收集岗位资料，生成针对性的题集，再按题目逐题练习和复盘。先浏览一个公开示例，不需要登录。</p><div className="career-actions"><button className="career-button career-primary" onClick={() => navigate('#/career/demo/question-sets')}>查看岗位演示<ArrowRight size={15} /></button><button className="career-button career-secondary" onClick={onOpenKnowledge}><BookOpen size={15} />浏览技术知识</button><button className="career-text-button career-login-button" onClick={onLogin}><UserRound size={14} />登录 / 注册</button></div></div><div className="career-landing-card"><div className="career-demo-window"><div className="career-demo-window-head"><span className="career-mini-icon"><BriefcaseBusiness size={16} /></span><div><strong>Java 后端开发</strong><small>星桥科技 · 示例岗位</small></div><span className="career-tag">示例</span></div><ol><li><Check size={15} /><span>岗位资料</span><small>3 份</small></li><li><Check size={15} /><span>岗位题集</span><small>3 道</small></li><li><span className="career-dot-active" /><span>逐题复盘</span><small>可查看</small></li></ol><button className="career-text-button" onClick={() => navigate('#/career/demo/review')}>查看示例复盘<ArrowRight size={14} /></button></div></div><div className="career-landing-strip"><div><FileText size={18} /><span><strong>资料</strong><small>JD、简历、面经</small></span></div><div><Sparkles size={18} /><span><strong>题集</strong><small>参考答案与追问</small></span></div><div><History size={18} /><span><strong>复盘</strong><small>保留每题回答</small></span></div></div></section>
}

function ModelButton({ onConfigureModel, ready = false }: { onConfigureModel: () => void; ready?: boolean }) {
  return <button className="career-button career-secondary career-model-button" onClick={onConfigureModel}><Settings2 size={15} />{ready ? '个人模型已连接' : '配置个人模型'}</button>
}

function CreateWorkspace({ tenantId, onCreated }: { tenantId: number | string; onCreated: (workspace: Workspace) => void }) {
  const [open, setOpen] = useState(false)
  const [name, setName] = useState('')
  const [company, setCompany] = useState('')
  const [position, setPosition] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const alive = useAlive()
  if (!open) return <button className="career-text-button" onClick={() => setOpen(true)}><CirclePlus size={15} />创建岗位</button>
  const submit = async (event: React.FormEvent) => {
    event.preventDefault(); if (!name.trim() || busy) return
    setBusy(true); setError('')
    try {
      const workspace = await createWorkspace(tenantId, { name: name.trim(), companyName: company.trim(), positionName: position.trim() })
      if (alive.current) { onCreated(workspace); setOpen(false) }
    } catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) setBusy(false) }
  }
  return <form className="career-create-form" onSubmit={event => void submit(event)}>
    <div className="career-panel-heading"><strong>创建岗位</strong><button type="button" className="career-icon-button" aria-label="收起创建岗位" disabled={busy} onClick={() => setOpen(false)}><X size={16} /></button></div>
    <label>工作区名称<input required maxLength={120} value={name} onChange={event => setName(event.target.value)} placeholder="例如：Java 后端开发" /></label>
    <label>公司名称（选填）<input maxLength={120} value={company} onChange={event => setCompany(event.target.value)} /></label>
    <label>岗位名称（选填）<input maxLength={120} value={position} onChange={event => setPosition(event.target.value)} /></label>
    <ErrorNotice message={error} />
    <button className="career-button career-primary" disabled={busy || !name.trim()}>{busy ? '创建中…' : '创建岗位'}</button>
  </form>
}

export function CareerApp(props: CareerAppProps) {
  const userKey = props.currentUser ? `${props.currentUser.userId}:${props.currentUser.login || ''}:${Boolean(props.currentUser.demo)}` : 'guest'
  return <CareerSession key={userKey} {...props} />
}

function CareerSession({ currentUser, onLogin, onOpenKnowledge, onOpenBank, onOpenHistory, onOpenPractice, onOpenAdmin, onConfigureModel, onLogout, modelRevision }: CareerAppProps) {
  const account = currentUser?.demo ? null : currentUser
  const [route, setRoute] = useState<CareerRoute>(() => parseRoute(window.location.hash))
  const [tenants, setTenants] = useState<Tenant[]>([])
  const [workspaces, setWorkspaces] = useState<Workspace[]>([])
  const [bundle, setBundle] = useState<{ workspaceId: string; data: WorkspaceBundle } | null>(null)
  const [selectedWorkspaceId, setSelectedWorkspaceId] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [workspaceError, setWorkspaceError] = useState('')
  const [startError, setStartError] = useState('')
  const [existingInterviewId, setExistingInterviewId] = useState<number | null>(null)
  const [startBusy, setStartBusy] = useState(false)
  const [modelReady, setModelReady] = useState(false)
  const [bundleRevision, setBundleRevision] = useState(0)
  const startRequest = useRef<{ hash: string; key: string; requestId: string; pending: boolean } | null>(null)
  const alive = useAlive()
  const isGuest = !account || route.kind === 'demo'
  const currentWorkspaceId = route.kind === 'workspace' || route.kind === 'interview' ? route.workspaceId : selectedWorkspaceId
  const currentWorkspace = isGuest && route.kind === 'demo' ? demoWorkspace : workspaces.find(workspace => workspace.id === currentWorkspaceId)
  const currentBundle = isGuest && route.kind === 'demo' ? demoBundle : bundle?.workspaceId === currentWorkspaceId ? bundle.data : null

  useEffect(() => {
    const onHash = () => {
      const next = parseRoute(window.location.hash)
      setRoute(next)
      if (next.kind === 'workspace' || next.kind === 'interview') setSelectedWorkspaceId(next.workspaceId)
      setStartError('')
      setExistingInterviewId(null)
    }
    window.addEventListener('hashchange', onHash)
    return () => window.removeEventListener('hashchange', onHash)
  }, [])

  useEffect(() => {
    if (isGuest) return
    let stale = false
    setLoading(true)
    setWorkspaceError('')
    fetchTenants().then(async nextTenants => {
      if (stale) return
      const nextWorkspaces = (await Promise.all(nextTenants.map(tenant => fetchWorkspaces(tenant.id)))).flat()
      if (stale) return
      setTenants(nextTenants)
      setWorkspaces(nextWorkspaces)
      setSelectedWorkspaceId(previous => nextWorkspaces.some(item => item.id === previous) ? previous : nextWorkspaces[0]?.id || '')
    }).catch(cause => { if (!stale) setWorkspaceError(errorMessage(cause)) }).finally(() => { if (!stale) setLoading(false) })
    return () => { stale = true }
  }, [isGuest])

  useEffect(() => {
    if (isGuest) return
    let stale = false
    fetchLlmCredentials().then(credentials => { if (!stale) setModelReady(credentials.some(item => item.status === 'ACTIVE')) }).catch(() => { if (!stale) setModelReady(false) })
    return () => { stale = true }
  }, [isGuest, modelRevision])

  useEffect(() => {
    if (isGuest || !currentWorkspace) return
    if (route.kind === 'interview') return
    setError('')
    const controller = new AbortController()
    fetchWorkspaceBundle(currentWorkspace.id, controller.signal).then(data => { if (!controller.signal.aborted) setBundle({ workspaceId: currentWorkspace.id, data }) }).catch(cause => { if (!controller.signal.aborted) setError(errorMessage(cause)) })
    return () => { controller.abort() }
  }, [isGuest, currentWorkspace?.id, route.kind, bundleRevision])

  const refreshBundle = () => { if (currentWorkspace && currentUser) setBundleRevision(value => value + 1) }
  const openTab = (tab: WorkspaceTab) => {
    if (isGuest) navigate(`#/career/demo/${tab}`)
    else if (currentWorkspace) navigate(`#/career/workspaces/${currentWorkspace.id}/${tab}`)
  }
  const startPractice = async (set: Pick<QuestionSet, 'id'>, questionIds?: number[], retryOfInterviewId?: number) => {
    if (isGuest) { navigate('#/career/demo/review'); return }
    if (!currentWorkspace || startRequest.current?.pending) return
    const hash = window.location.hash
    const key = JSON.stringify([currentWorkspace.id, set.id, questionIds, retryOfInterviewId])
    const previous = startRequest.current
    const requestId = previous?.key === key ? previous.requestId : globalThis.crypto.randomUUID?.() || `${Date.now()}-${Math.random()}`
    startRequest.current = { hash, key, requestId, pending: true }
    setStartBusy(true); setStartError(''); setExistingInterviewId(null)
    try {
      const created = await startCareerInterview(currentWorkspace.id, { questionSetId: Number(set.id), questionIds, retryOfInterviewId, requestId, difficulty: 'INTERMEDIATE' })
      startRequest.current = null
      if (alive.current && window.location.hash === hash) navigate(`#/career/workspaces/${currentWorkspace.id}/interviews/${created.id}`)
    } catch (cause) {
      if (alive.current && window.location.hash === hash) {
        const activeId = String(cause).match(/existingInterviewId=(\d+)/)?.[1]
        setStartError(activeId ? '当前岗位已有进行中的练习。' : errorMessage(cause))
        if (activeId) setExistingInterviewId(Number(activeId))
        if (String(cause).includes('409')) refreshBundle()
      }
    }
    finally { if (startRequest.current?.requestId === requestId) startRequest.current.pending = false; if (alive.current) setStartBusy(false) }
  }

  const openInterview = (record: CareerInterview) => { if (currentWorkspace) navigate(`#/career/workspaces/${currentWorkspace.id}/interviews/${record.id}${record.status === 'COMPLETED' ? '/review' : ''}`) }
  const createRetry = async (record: CareerInterview, questionIds?: number[]) => {
    const hash = window.location.hash
    let ids = questionIds
    if (!ids?.length && !record.turns && currentWorkspace) {
      try {
        const detail = await fetchCareerInterview(currentWorkspace.id, record.id)
        ids = detail.turns?.filter(turn => !turn.answer?.trim() || (turn.score != null && turn.score < 60)).map(turn => turn.questionId)
      } catch (cause) { if (alive.current && window.location.hash === hash) setStartError(errorMessage(cause)); return }
    }
    if (alive.current && window.location.hash === hash) void startPractice({ id: record.questionSetId }, ids?.length ? ids : undefined, record.id)
  }
  const onCreated = (workspace: Workspace) => { setWorkspaces(current => [workspace, ...current]); setSelectedWorkspaceId(workspace.id); navigate(`#/career/workspaces/${workspace.id}/documents`) }

  const selectWorkspace = (id: string) => navigate(`#/career/workspaces/${id}/documents`)
  const continueExisting = () => {
    if (currentWorkspace && existingInterviewId != null) navigate(`#/career/workspaces/${currentWorkspace.id}/interviews/${existingInterviewId}`)
  }
  return <div className="career-shell">
    <header className="career-chrome">
      <button className="career-brand" onClick={() => navigate('#/career')}><span className="career-brand-icon"><Sparkles size={16} /></span><span>Interview Craft</span></button>
      <nav className="career-top-nav" aria-label="应用导航">
        <button aria-current={route.kind === 'home' ? 'page' : undefined} onClick={() => navigate('#/career')}>{account ? '工作台' : '体验首页'}</button>
        <button aria-current={route.kind !== 'home' ? 'page' : undefined} onClick={() => account && currentWorkspace ? selectWorkspace(currentWorkspace.id) : navigate('#/career/demo/documents')}>{account ? '岗位工作区' : '岗位演示'}</button>
        <button onClick={onOpenKnowledge}>技术知识</button>
        <button onClick={onOpenBank}>我的题库</button>
        <button onClick={onOpenPractice}>通用练习</button>
        {account && <button onClick={onOpenHistory}>通用面试记录</button>}
        {currentUser?.role === 'ADMIN' && onOpenAdmin && <button onClick={onOpenAdmin}>管理后台</button>}
      </nav>
      <div className="career-chrome-actions">
        {account && <ModelButton onConfigureModel={onConfigureModel} ready={modelReady} />}
        {currentUser ? <button className="career-icon-button career-logout" aria-label="退出登录" title="退出登录" onClick={onLogout}><LogOut size={16} /></button> : <button className="career-button career-header-login" onClick={onLogin}><UserRound size={14} />登录 / 注册</button>}
      </div>
    </header>
    <main className="career-main">
      {isGuest && route.kind !== 'demo' && <GuestLanding onLogin={onLogin} onOpenKnowledge={onOpenKnowledge} />}
      {route.kind === 'demo' && <DemoWorkspace route={route} />}
      {!isGuest && <>
        {loading && !currentWorkspace && <Loading>正在读取岗位…</Loading>}
        <ErrorNotice message={workspaceError} />
        <ErrorNotice message={error} onRetry={refreshBundle} />
        {existingInterviewId != null && <div className="career-actions"><ErrorNotice message={startError} /><button className="career-button career-primary" onClick={continueExisting}><Play size={15} />继续已有练习</button></div>}
        {!loading && !workspaceError && workspaces.length === 0 && <EmptyWorkbench tenant={tenants[0]} onCreated={onCreated} onConfigureModel={onConfigureModel} />}
        {!loading && workspaces.length > 0 && !currentWorkspace && <ErrorNotice message="找不到这个岗位。" onRetry={() => navigate('#/career')} />}
        {currentWorkspace && route.kind === 'home' && <section className="career-dashboard">
          <div className="career-page-head"><div><h1>工作台</h1><p>查看岗位准备进度与下一步。</p></div><button className="career-button career-secondary" onClick={() => openTab('records')}><History size={15} />练习记录</button></div>
          {currentBundle ? <PreparationSteps workspace={currentWorkspace} bundle={currentBundle} onOpenTab={openTab} onOpenInterview={openInterview} /> : !error && <Loading>正在读取准备进度…</Loading>}
          <div className="career-dashboard-jobs"><div className="career-panel-heading"><h2>我的岗位</h2>{tenants[0] && <CreateWorkspace tenantId={tenants[0].id} onCreated={onCreated} />}</div>
            {workspaces.map(item => <button key={item.id} className="career-dashboard-job" onClick={() => selectWorkspace(item.id)}><span className="career-mini-icon"><BriefcaseBusiness size={16} /></span><span><strong>{item.positionName || item.name}</strong><small>{item.companyName || '未填写公司'}</small></span><ChevronRight size={16} /></button>)}
          </div>
        </section>}
        {currentWorkspace && route.kind === 'workspace' && <MemberWorkspace key={currentWorkspace.id} workspace={currentWorkspace} workspaces={workspaces} bundle={currentBundle} route={route} onSelectWorkspace={selectWorkspace} onWorkspaceCreated={onCreated} onOpenTab={openTab} onChanged={refreshBundle} onConfigureModel={onConfigureModel} modelReady={modelReady} startError={existingInterviewId == null ? startError : ''} startBusy={startBusy} onStartPractice={startPractice} onOpenInterview={openInterview} onRetry={createRetry} />}
        {currentWorkspace && route.kind === 'interview' && <>
          {existingInterviewId == null && <ErrorNotice message={startError} />}
          {route.review ? <ReviewRoute key={route.interviewId} workspace={currentWorkspace} interviewId={route.interviewId} onBack={() => openTab('records')} onRetry={createRetry} /> : <InterviewPage key={route.interviewId} workspace={currentWorkspace} interviewId={route.interviewId} onBack={() => openTab('records')} onReview={() => navigate(`#/career/workspaces/${currentWorkspace.id}/interviews/${route.interviewId}/review`)} />}
        </>}
      </>}
    </main>
  </div>
}

function ReviewRoute({ workspace, interviewId, onBack, onRetry }: { workspace: Workspace; interviewId: number; onBack: () => void; onRetry: (record: CareerInterview, questionIds?: number[]) => void }) {
  const [interview, setInterview] = useState<CareerInterview | null>(null)
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    setError('')
    fetchCareerInterview(workspace.id, interviewId, controller.signal).then(next => { if (!controller.signal.aborted) setInterview(next) }).catch(cause => { if (!controller.signal.aborted) setError(errorMessage(cause)) })
    return () => { controller.abort() }
  }, [workspace.id, interviewId, revision])
  if (error) return <ErrorNotice message={error} onRetry={() => setRevision(value => value + 1)} />
  if (!interview) return <Loading>正在读取复盘…</Loading>
  if (interview.status !== 'COMPLETED') return <article className="career-panel"><h2>练习完成后可以查看复盘</h2><div className="career-actions"><button className="career-button career-secondary" onClick={onBack}>返回练习记录</button>{interview.status === 'IN_PROGRESS' && <button className="career-button career-primary" onClick={() => navigate(`#/career/workspaces/${workspace.id}/interviews/${interview.id}`)}>继续练习</button>}</div></article>
  return <ReviewPage workspace={workspace} interview={interview} onBack={onBack} onRetryQuestions={questionIds => onRetry(interview, questionIds)} />
}

function EmptyWorkbench({ tenant, onCreated, onConfigureModel }: { tenant?: Tenant; onCreated: (workspace: Workspace) => void; onConfigureModel: () => void }) {
  return <section className="career-empty-workbench"><h1>开始准备一个岗位</h1><p>为每家公司单独保存资料和题集，面试练习会自动关联到岗位。</p>{tenant ? <CreateWorkspace tenantId={tenant.id} onCreated={onCreated} /> : <p>当前账号还没有可用的工作区。</p>}<button className="career-text-button" onClick={onConfigureModel}><Settings2 size={14} />配置个人模型</button></section>
}

function DemoWorkspace({ route }: { route: Extract<CareerRoute, { kind: 'demo' }> }) {
  const tab = route.tab
  if (tab === 'review') return <ReviewPage workspace={demoWorkspace} interview={demoReview} onBack={() => navigate('#/career/demo/question-sets')} isGuest />
  return <MemberWorkspace workspace={demoWorkspace} bundle={demoBundle} route={{ kind: 'workspace', workspaceId: 'demo', tab }} onOpenTab={next => navigate(`#/career/demo/${next}`)} onChanged={() => undefined} onConfigureModel={() => undefined} startError="" startBusy={false} onStartPractice={() => navigate('#/career/demo/review')} onOpenInterview={() => navigate('#/career/demo/review')} onRetry={() => undefined} isGuest />
}

type WorkspaceProps = {
  workspace: Workspace
  workspaces?: Workspace[]
  bundle: WorkspaceBundle | null
  route: Extract<CareerRoute, { kind: 'workspace' }>
  onSelectWorkspace?: (id: string) => void
  onWorkspaceCreated?: (workspace: Workspace) => void
  onOpenTab: (tab: WorkspaceTab) => void
  onChanged: () => void
  onConfigureModel: () => void
  modelReady?: boolean
  startError: string
  startBusy: boolean
  onStartPractice: (set: QuestionSet) => void
  onOpenInterview: (record: CareerInterview) => void
  onRetry: (record: CareerInterview, questionIds?: number[]) => void
  isGuest?: boolean
}

function MemberWorkspace({ workspace, workspaces = [], bundle, route, onSelectWorkspace, onWorkspaceCreated, onOpenTab, onChanged, onConfigureModel, modelReady = false, startError, startBusy, onStartPractice, onOpenInterview, onRetry, isGuest = false }: WorkspaceProps) {
  const tabs: { id: WorkspaceTab; label: string }[] = [{ id: 'documents', label: '资料' }, { id: 'question-sets', label: '题集' }, { id: 'records', label: '练习记录' }]
  const activeInterview = bundle?.records.find(record => record.status === 'IN_PROGRESS')
  return <section className={`career-workbench${isGuest ? ' career-demo-workbench' : ''}`}>
    {!isGuest && <aside className="career-workspace-rail">
      <h2>岗位工作区</h2>
      <div className="career-rail-jobs">{workspaces.map(item => <button key={item.id} aria-current={item.id === workspace.id ? 'page' : undefined} onClick={() => onSelectWorkspace?.(item.id)}><BriefcaseBusiness size={16} /><span><strong>{item.positionName || item.name}</strong><small>{item.companyName || '未填写公司'}</small></span></button>)}</div>
      <label className="career-job-select">切换岗位<select value={workspace.id} onChange={event => onSelectWorkspace?.(event.target.value)}>{workspaces.map(item => <option key={item.id} value={item.id}>{workspaceName(item)}</option>)}</select></label>
      {onWorkspaceCreated && <CreateWorkspace tenantId={workspace.tenantId} onCreated={onWorkspaceCreated} />}
    </aside>}
    <div className="career-workbench-content">
      <div className="career-page-head career-workbench-head">
        <div><p className="career-eyebrow">{isGuest ? '示例岗位 · 只读浏览' : '岗位工作区'}</p><h1>{bundle?.profile.positionName || workspace.positionName || workspace.name}</h1><p>{bundle?.profile.companyName || workspace.companyName || '未填写公司'}</p></div>
        {!isGuest && <ModelButton onConfigureModel={onConfigureModel} ready={modelReady} />}
      </div>
      <nav className="career-workspace-tabs" aria-label="岗位详情">{tabs.map(tab => <button key={tab.id} aria-current={route.tab === tab.id ? 'page' : undefined} onClick={() => onOpenTab(tab.id)}>{tab.label}</button>)}</nav>
      <ErrorNotice message={startError} />
      {startError && activeInterview && <button className="career-button career-primary" onClick={() => onOpenInterview(activeInterview)}><Play size={15} />继续已有练习</button>}
      {startBusy && <Loading>正在创建面试…</Loading>}
      {!bundle && <Loading>正在读取岗位资料…</Loading>}
      {bundle && route.tab === 'documents' && <WorkspaceDocuments workspace={workspace} bundle={bundle} onChanged={onChanged} onOpenSets={() => onOpenTab('question-sets')} isGuest={isGuest} />}
      {bundle && route.tab === 'question-sets' && <QuestionSets workspace={workspace} bundle={bundle} onChanged={onChanged} onConfigureModel={onConfigureModel} onStartPractice={onStartPractice} isGuest={isGuest} />}
      {bundle && route.tab === 'records' && <Records workspace={workspace} bundle={bundle} onOpenInterview={onOpenInterview} onRetry={onRetry} onOpenSets={() => onOpenTab('question-sets')} />}
    </div>
  </section>
}

function PreparationSteps({ workspace, bundle, onOpenTab, onOpenInterview }: { workspace: Workspace; bundle: WorkspaceBundle; onOpenTab: (tab: WorkspaceTab) => void; onOpenInterview: (record: CareerInterview) => void }) {
  const hasJd = Boolean(bundle.profile.jdText?.trim() || bundle.documents.some(document => document.documentType === 'JD'))
  const latestSet = bundle.sets.find(set => set.questionCount > 0)
  const active = bundle.records.find(record => record.status === 'IN_PROGRESS')
  const completed = bundle.records.find(record => record.status === 'COMPLETED')
  const current = active ? 2 : !hasJd ? 0 : !latestSet ? 1 : !completed ? 2 : 3
  const steps = [
    { title: '整理岗位资料', detail: hasJd ? `${bundle.documents.length || 1} 份资料已保存` : '添加岗位 JD、简历或面经', action: hasJd ? '看资料' : '添加资料', done: hasJd, open: () => onOpenTab('documents'), icon: FileText },
    { title: '生成岗位题集', detail: latestSet ? `${latestSet.name || '岗位题集'} · ${latestSet.questionCount} 道` : '保存资料后生成题集', action: latestSet ? '看题集' : '准备题集', done: Boolean(latestSet), open: () => onOpenTab('question-sets'), icon: Sparkles },
    { title: '模拟面试', detail: active ? '有一场练习待继续' : completed ? '已有完成的练习' : '选择一套题开始练习', action: active ? '继续面试' : '选择题集', done: Boolean(completed) && !active, open: () => active ? onOpenInterview(active) : onOpenTab('question-sets'), icon: Play },
    { title: '逐题复盘', detail: completed ? '回看已完成练习的作答和反馈' : '练习完成后回看作答', action: completed ? '打开复盘' : '看记录', done: Boolean(completed), open: () => completed ? onOpenInterview(completed) : onOpenTab('records'), icon: ClipboardCheck },
  ]
  return <article className="career-panel career-steps-panel">
    <div className="career-panel-heading"><div><h2>{bundle.profile.positionName || workspace.positionName || workspace.name}</h2><p>{bundle.profile.companyName || workspace.companyName || '未填写公司'} · 准备步骤</p></div></div>
    <ol className="career-steps">{steps.map((step, index) => <li className={index === current ? 'active' : step.done ? 'complete' : ''} key={step.title}>
      <span className="career-step-icon">{step.done ? <Check size={15} /> : <step.icon size={15} />}</span>
      <div><strong>{step.title}</strong><small>{step.detail}</small></div>
      <button className={index === current ? 'career-button career-primary' : 'career-text-button'} onClick={step.open}>{step.action}{index === current && <ArrowRight size={15} />}</button>
    </li>)}</ol>
  </article>
}
