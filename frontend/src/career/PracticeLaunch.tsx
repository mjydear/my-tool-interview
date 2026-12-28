import { ArrowRight, CircleHelp, Play, RotateCcw, Sparkles } from 'lucide-react'
import { formatDate } from './shared'
import type { CareerInterview, QuestionSet, WorkspaceBundle } from './types'
import type { Workspace } from '../api'

export function PracticeLaunch({
  workspace,
  bundle,
  onStartPractice,
  onOpenInterview,
  isGuest = false,
  busy = false,
}: {
  workspace: Workspace
  bundle: WorkspaceBundle
  onStartPractice: (set: QuestionSet) => void
  onOpenInterview: (interview: CareerInterview) => void
  isGuest?: boolean
  busy?: boolean
}) {
  const active = bundle.records.find(record => record.status === 'IN_PROGRESS')
  const sets = bundle.sets.filter(set => set.questionCount > 0)

  return <section className="career-practice-launch">
    <div className="career-practice-intro">
      <p className="career-eyebrow">{isGuest ? '示例练习' : '岗位模拟面试'}</p>
      <h2>把准备内容练成清晰回答</h2>
      <p>{workspace.companyName || '当前公司'} · {workspace.positionName || workspace.name}。每次只处理当前题目，结束后可以逐题复盘。</p>
    </div>
    {active && <article className="career-practice-resume">
      <span className="career-practice-resume-icon"><Play size={17} /></span>
      <div><strong>继续进行中的练习</strong><small>{active.questionCount} 道题 · 已完成 {active.currentIndex} 道</small></div>
      <button className="career-button career-primary" disabled={busy} onClick={() => onOpenInterview(active)}>继续练习<ArrowRight size={14} /></button>
    </article>}
    {!active && sets.length === 0 && <div className="career-empty">
      <CircleHelp size={20} />
      <div><strong>还没有可练习的题集</strong><p>先整理岗位资料并生成一套题。</p></div>
    </div>}
    {sets.length > 0 && <div className="career-practice-set-list">
      {sets.map(set => <article className="career-practice-set" key={set.id}>
        <span className="career-mini-icon"><Sparkles size={16} /></span>
        <div><strong>{set.name || '岗位题集'}</strong><small>{set.questionCount} 道题{set.createdAt ? ` · ${formatDate(set.createdAt)}` : ''}</small></div>
        {isGuest && <span className="career-tag">示例</span>}
        <button className="career-button career-secondary" disabled={busy} onClick={() => onStartPractice(set)}>{isGuest ? '查看示例复盘' : active ? '开始新练习' : '开始模拟面试'}<ArrowRight size={14} /></button>
      </article>)}
    </div>}
    {bundle.records.some(record => record.status === 'COMPLETED') && <div className="career-practice-history-note"><RotateCcw size={14} /><span>已有完成记录，练习后可打开逐题复盘或重练薄弱题。</span></div>}
  </section>
}
