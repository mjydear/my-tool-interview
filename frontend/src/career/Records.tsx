import { ArrowRight, ClipboardCheck, RotateCcw } from 'lucide-react'
import { formatDate } from './shared'
import type { CareerInterview, QuestionSet, WorkspaceBundle } from './types'
import type { Workspace } from '../api'

function statusLabel(status: string) {
  if (status === 'IN_PROGRESS') return '进行中'
  if (status === 'COMPLETED') return '已完成'
  if (status === 'ABANDONED') return '已放弃'
  return status || '未知状态'
}

export function Records({ workspace, bundle, onOpenInterview, onRetry, onOpenPractice }: { workspace: Workspace; bundle: WorkspaceBundle; onOpenInterview: (interview: CareerInterview) => void; onRetry: (interview: CareerInterview, questionIds?: number[]) => void; onOpenPractice: () => void }) {
  const records = bundle.records
  return <article className="career-panel">
    <div className="career-panel-heading"><div><h2>练习记录</h2><p>保留每场练习的逐题作答、反馈和资料引用。</p></div><span className="career-tag">{records.length} 场</span></div>
    {records.length === 0 && <div className="career-empty"><ClipboardCheck size={20} /><div><strong>还没有练习记录</strong><p>从岗位题集开始一场练习。</p></div><button className="career-button career-secondary" onClick={onOpenPractice}>开始模拟面试<ArrowRight size={14} /></button></div>}
    {records.length > 0 && <div className="career-record-list">{records.map(record => {
      const turns = record.turns || []
      const weakIds = turns.filter(turn => !turn.answer?.trim() || (turn.score != null && turn.score < 60)).map(turn => turn.questionId)
      const score = record.score == null ? '未评分' : `${Math.round(record.score)} 分`
      return <div className="career-record-card" key={record.id}><div className="career-record-main"><span className="career-mini-icon"><ClipboardCheck size={17} /></span><div><strong>{record.mode || '岗位模拟面试'} · {record.questionCount} 题</strong><small>{statusLabel(record.status)} · {formatDate(record.createdAt)} · {score}</small></div><button className="career-button career-secondary" onClick={() => onOpenInterview(record)}>{record.status === 'IN_PROGRESS' ? '继续练习' : '打开复盘'}<ArrowRight size={14} /></button></div>{record.status === 'COMPLETED' && (weakIds.length > 0 || !record.turns) && <div className="career-record-actions"><span>{weakIds.length > 0 ? `${weakIds.length} 道未作答或低分题` : '可根据逐题结果选择重练范围'}</span><button className="career-text-button" onClick={() => onRetry(record, weakIds.length ? weakIds : undefined)}><RotateCcw size={14} />{weakIds.length ? '重练薄弱题' : '重练本套题'}</button></div>}</div>
    })}</div>}
  </article>
}
