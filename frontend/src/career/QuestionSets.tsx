import { useEffect, useState } from 'react'
import { CircleHelp, Play, Settings2, Sparkles } from 'lucide-react'
import { generateWorkspaceQuestionSet, fetchCareerQuestionSet } from './api'
import { ErrorNotice, errorMessage, formatDate, Loading, QuestionDetails, useAlive } from './shared'
import type { QuestionSet, WorkspaceBundle } from './types'
import type { Workspace } from '../api'

export function QuestionSets({ workspace, bundle, onChanged, onConfigureModel, onStartPractice, isGuest = false }: { workspace: Workspace; bundle: WorkspaceBundle; onChanged: () => void; onConfigureModel: () => void; onStartPractice: (set: QuestionSet, questionIds?: number[]) => void; isGuest?: boolean }) {
  const [selectedId, setSelectedId] = useState<number | null>(bundle.sets[0]?.id ?? null)
  const [detail, setDetail] = useState<QuestionSet | null>(null)
  const [loading, setLoading] = useState(false)
  const [generating, setGenerating] = useState(false)
  const [loadError, setLoadError] = useState('')
  const [generateError, setGenerateError] = useState('')
  const [revision, setRevision] = useState(0)
  const alive = useAlive()

  useEffect(() => {
    if (!selectedId) { setDetail(null); return }
    if (isGuest) { setDetail(bundle.sets.find(set => Number(set.id) === selectedId) || null); return }
    const controller = new AbortController()
    setLoading(true)
    setDetail(null)
    setLoadError('')
    fetchCareerQuestionSet(workspace.id, selectedId, controller.signal).then(next => { if (!controller.signal.aborted) setDetail(next) }).catch(cause => { if (!controller.signal.aborted) setLoadError(errorMessage(cause)) }).finally(() => { if (!controller.signal.aborted) setLoading(false) })
    return () => { controller.abort() }
  }, [workspace.id, selectedId, bundle.sets, isGuest, revision])

  useEffect(() => {
    if (selectedId == null && bundle.sets[0]) setSelectedId(Number(bundle.sets[0].id))
  }, [bundle.sets, selectedId])

  const generate = async () => {
    if (isGuest || generating) return
    setGenerating(true)
    setGenerateError('')
    try {
      const result = await generateWorkspaceQuestionSet(workspace.id, 10)
      if (!alive.current) return
      if (result.questionSetId) setSelectedId(Number(result.questionSetId))
      onChanged()
    } catch (cause) { if (alive.current) setGenerateError(errorMessage(cause)) }
    finally { if (alive.current) setGenerating(false) }
  }

  const sets = bundle.sets
  return <article className="career-panel career-sets-panel">
    <div className="career-panel-heading"><div><h2>岗位题集</h2><p>{isGuest ? '示例题集 · 3 道' : '每次生成的题集都会保存。'}</p></div>{!isGuest && <div className="career-actions"><button className="career-text-button" onClick={onConfigureModel}><Settings2 size={14} />配置个人模型</button><button className="career-button career-secondary" disabled={generating || Boolean(generateError)} onClick={() => void generate()}><Sparkles size={15} />{generating ? '生成中…' : '生成题集'}</button></div>}</div>
    <ErrorNotice message={generateError} onRetry={() => void generate()} />
    <ErrorNotice message={loadError} onRetry={() => setRevision(value => value + 1)} />
    {generating && <Loading>正在根据岗位资料生成题集…</Loading>}
    {!isGuest && !generating && sets.length === 0 && <div className="career-empty"><CircleHelp size={20} /><div><strong>还没有岗位题集</strong><p>先保存岗位 JD，再使用个人模型生成第一套题。</p></div></div>}
    {sets.length > 0 && <div className={isGuest ? '' : 'career-set-layout'}>
      {!isGuest && <aside className="career-set-history" aria-label="题集历史"><h3>历史题集</h3>{sets.map(set => <button key={set.id} aria-current={Number(set.id) === selectedId ? 'true' : undefined} onClick={() => setSelectedId(Number(set.id))}><span>{set.name || `岗位题集 ${set.id}`}</span><small>{set.questionCount} 道 · {formatDate(set.createdAt)}</small></button>)}</aside>}
      <section className="career-set-detail">
        {loading && <Loading>正在读取题集…</Loading>}
        {!loading && detail && Number(detail.id) === selectedId && <>
          <div className="career-set-title">
            <div><h3>{detail.name || '岗位题集'}</h3><p>{detail.questions?.length ?? detail.questionCount} 道题{detail.createdAt && ` · ${formatDate(detail.createdAt)}`}</p></div>
            {!!detail.questions?.length && <button className="career-button career-primary" onClick={() => onStartPractice(detail)}><Play size={15} />{isGuest ? '查看示例复盘' : `开始练习（${detail.questions.length} 道）`}</button>}
          </div>
          {detail.questions?.length ? <div className="career-question-list">{detail.questions.map(question => <QuestionDetails key={question.id} question={question} />)}</div> : <p className="career-empty">这套题集没有题目。</p>}
        </>}
      </section>
    </div>}
  </article>
}
