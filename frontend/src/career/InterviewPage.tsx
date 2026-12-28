import { useEffect, useMemo, useState } from 'react'
import { ArrowLeft, CheckCircle2, Clock3, Lightbulb, LoaderCircle, MessageSquareText, RotateCcw } from 'lucide-react'
import { answerCareerInterview, fetchCareerInterview, finishCareerInterview, reviewCareerInterview } from './api'
import { Citations, ErrorNotice, errorMessage, formatDate, Loading, useAlive } from './shared'
import type { CareerInterview, InterviewTurn } from './types'
import type { Workspace } from '../api'

function currentTurn(interview: CareerInterview) {
  return interview.turns?.find(turn => turn.sequenceNo === interview.currentIndex + 1)
}

function turnScore(turn: InterviewTurn) {
  return turn.score == null ? '未评分' : `${Math.round(turn.score)} 分`
}

export function InterviewPage({ workspace, interviewId, onBack, onReview }: { workspace: Workspace; interviewId: number; onBack: () => void; onReview: () => void }) {
  const [interview, setInterview] = useState<CareerInterview | null>(null)
  const [answer, setAnswer] = useState('')
  const [busy, setBusy] = useState('load')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [confirmFinish, setConfirmFinish] = useState(false)
  const [now, setNow] = useState(() => Date.now())
  const alive = useAlive()

  const load = async (preserveDraft = true) => {
    setBusy('load')
    setError('')
    try {
      const next = await fetchCareerInterview(workspace.id, interviewId)
      if (!alive.current) return
      setInterview(next)
      if (!preserveDraft || interview?.currentIndex !== next.currentIndex || next.status !== 'IN_PROGRESS') setAnswer('')
    }
    catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) setBusy('') }
  }
  useEffect(() => { void load(false) }, [workspace.id, interviewId])
  useEffect(() => {
    if (interview?.status !== 'IN_PROGRESS') return
    setNow(Date.now())
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [interview?.status, interview?.currentIndex])

  const turn = interview ? currentTurn(interview) : undefined
  const remaining = useMemo(() => {
    if (!turn?.openedAt || !turn.answerDeadlineSeconds || turn.answer != null || interview?.status !== 'IN_PROGRESS') return null
    const end = new Date(turn.openedAt).getTime() + turn.answerDeadlineSeconds * 1000
    return Number.isFinite(end) ? Math.max(0, Math.ceil((end - now) / 1000)) : null
  }, [turn, interview?.status, now])

  const submit = async () => {
    if (!interview || !turn || busy || !answer.trim()) return
    setBusy('answer'); setError(''); setNotice('')
    try { const next = await answerCareerInterview(workspace.id, interview.id, interview.currentIndex, answer.trim()); if (alive.current) { setInterview(next); setAnswer(''); setNotice(next.status === 'COMPLETED' ? '练习已完成。' : '回答已保存，进入下一题。') } }
    catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) setBusy('') }
  }
  const finish = async () => {
    if (!interview || busy) return
    setBusy('finish'); setError('')
    try { const next = await finishCareerInterview(workspace.id, interview.id); if (alive.current) { setInterview(next); setConfirmFinish(false); setNotice('已结束练习，规则反馈已保存。') } }
    catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) setBusy('') }
  }
  if (busy === 'load' && !interview) return <Loading>正在打开练习…</Loading>
  if (!interview) return <><ErrorNotice message={error} onRetry={() => void load()} /></>
  const completed = interview.status !== 'IN_PROGRESS'
  return <div className="career-interview-page"><button className="career-text-button career-back-button" onClick={onBack}><ArrowLeft size={15} />返回练习记录</button><div className="career-page-head"><div><p className="career-eyebrow">岗位模拟面试 · {workspace.positionName || workspace.name}</p><h1>{completed ? '练习已结束' : `第 ${Math.min(interview.currentIndex + 1, interview.questionCount)} / ${interview.questionCount} 题`}</h1><p>开始于 {formatDate(interview.createdAt)}</p></div>{completed && <span className="career-tag">{interview.score == null ? '未评分' : `${Math.round(interview.score)} 分`}</span>}</div><ErrorNotice message={error} onRetry={() => void load()} />{notice && <p className="career-notice" role="status">{notice}</p>}
    {!completed && turn && <article className="career-panel career-practice-panel"><div className="career-practice-meta"><span>题目 {interview.currentIndex + 1}</span>{remaining != null && <span><Clock3 size={14} />剩余时间参考 {Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, '0')}</span>}</div><h2>{turn.questionSnapshot}</h2><label>你的回答<textarea autoFocus rows={8} value={answer} onChange={event => setAnswer(event.target.value)} placeholder="输入对当前题目的回答…" /></label><div className="career-actions"><button className="career-button career-primary" disabled={Boolean(busy) || !answer.trim() || confirmFinish} onClick={() => void submit()}>{busy === 'answer' ? '保存中…' : '提交回答'}</button><button className="career-button career-secondary" disabled={Boolean(busy) || confirmFinish} onClick={() => setConfirmFinish(true)}>提前结束</button>{remaining === 0 && <button className="career-text-button" disabled={Boolean(busy)} onClick={() => void load()}>同步练习状态</button>}</div>{confirmFinish && <div className="career-confirm" role="alertdialog" aria-label="提前结束确认"><p>结束后，已提交的答案会保留。确认结束练习？</p><div className="career-actions"><button className="career-button career-danger" disabled={Boolean(busy)} onClick={() => void finish()}>{busy === 'finish' ? '结束中…' : '确认结束'}</button><button className="career-button career-secondary" disabled={Boolean(busy)} onClick={() => setConfirmFinish(false)}>继续练习</button></div></div>}</article>}
    {!completed && !turn && <ErrorNotice message="未能读取当前题目。" onRetry={() => void load()} />}
    {completed && <article className="career-panel career-complete-panel"><CheckCircle2 size={28} /><div><h2>{interview.status === 'ABANDONED' ? '本场练习已放弃' : '本场练习已结束'}</h2>{interview.status === 'COMPLETED' && <><p>{interview.score == null ? '未评分 · 规则建议已保存' : `本场得分 ${Math.round(interview.score)} 分。`}</p><button className="career-button career-primary" onClick={onReview}>打开逐题复盘</button></>}</div></article>}
    {!completed && <p className="career-inline-note"><MessageSquareText size={14} />提交后将保存当前题目的答案，并读取下一题的服务端状态。</p>}</div>
}

export function ReviewPage({ workspace, interview, onBack, onRetryQuestions, isGuest = false }: { workspace: Workspace; interview: CareerInterview; onBack: () => void; onRetryQuestions?: (questionIds: number[]) => void; isGuest?: boolean }) {
  const [data, setData] = useState(interview)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const alive = useAlive()
  const generate = async () => {
    if (busy) return
    setBusy(true); setError('')
    try {
      const next = data.reviewStatus === 'RUNNING' ? await fetchCareerInterview(workspace.id, interview.id) : await reviewCareerInterview(workspace.id, interview.id)
      if (alive.current) setData(next)
    }
    catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) setBusy(false) }
  }
  const turns = data.turns || []
  const weakIds = [...new Set(turns.filter(turn => !turn.answer?.trim() || (turn.score != null && turn.score < 60)).map(turn => turn.questionId).filter(id => id > 0))]
  const canReview = !isGuest && data.status === 'COMPLETED'
  const reviewLabel = { READY: 'AI 复盘已完成', RUNNING: 'AI 复盘生成中', FAILED: 'AI 复盘失败', RULES: '规则建议', PENDING: '待复盘' }[data.reviewStatus || 'RULES']
  return <div className="career-review-page">
    <button className="career-text-button career-back-button" onClick={onBack}><ArrowLeft size={15} />{isGuest ? '返回示例题集' : '返回练习记录'}</button>
    <div className="career-page-head"><div><h1>逐题复盘</h1><p>{workspace.positionName || workspace.name}{!isGuest && ` · ${formatDate(data.completedAt || data.createdAt)}`}</p></div><span className="career-tag">{isGuest ? '示例复盘' : data.score == null ? '未评分' : `总分 ${Math.round(data.score)} 分`}</span></div>
    <ErrorNotice message={error || data.reviewError || ''} />
    <article className="career-panel">
      <div className="career-panel-heading"><div><h2>本场总结</h2><p>{isGuest ? '示例规则建议' : reviewLabel}</p></div>{canReview && data.reviewStatus !== 'READY' && <button className="career-button career-primary" disabled={busy} onClick={() => void generate()}>{busy ? <><LoaderCircle size={15} className="career-spin" />处理中…</> : data.reviewStatus === 'RUNNING' ? <><RotateCcw size={15} />刷新复盘状态</> : <><Lightbulb size={15} />{data.reviewStatus === 'FAILED' ? '重试 AI 复盘' : '生成 AI 复盘'}</>}</button>}</div>
      {data.summary && <p className="career-prose">{data.summary}</p>}
    </article>
    <article className="career-panel">
      <div className="career-panel-heading"><h2>逐题结果</h2>{canReview && onRetryQuestions && weakIds.length > 0 && <button className="career-button career-secondary" onClick={() => onRetryQuestions(weakIds)}><RotateCcw size={14} />重练薄弱题（{weakIds.length} 道）</button>}</div>
      {turns.map((turn, index) => <details className="career-review-turn" key={turn.id} open={index === 0}>
        <summary><span>{turn.sequenceNo}. {turn.questionSnapshot}</span><strong>{turnScore(turn)}</strong></summary>
        <div className="career-review-body">
          <div className="career-review-grid"><section><h3>{isGuest ? '示例作答' : '你的回答'}</h3><p className="career-prose">{turn.answer?.trim() || '未作答'}</p></section><section><h3>参考答案</h3><p className="career-prose">{turn.referenceAnswerSnapshot || '暂无参考答案'}</p></section></div>
          {turn.feedback && <div className="career-feedback"><h3>{data.reviewStatus === 'READY' ? 'AI 反馈' : '规则建议'}</h3><p className="career-prose">{turn.feedback}</p></div>}
          {!!turn.followUps?.length && <><h3>可能的追问</h3><ul>{turn.followUps.map((followUp, followIndex) => <li key={followIndex}>{followUp}</li>)}</ul></>}
          <Citations citations={turn.sourceCitations} />
          {canReview && onRetryQuestions && turn.questionId > 0 && <button className="career-text-button" onClick={() => onRetryQuestions([turn.questionId])}><RotateCcw size={14} />重练这题</button>}
        </div>
      </details>)}
    </article>
  </div>
}
