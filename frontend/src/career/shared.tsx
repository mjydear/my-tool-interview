import { useEffect, useRef } from 'react'
import { AlertCircle, ExternalLink, LoaderCircle, RotateCcw } from 'lucide-react'
import type { CareerQuestion, Citation } from './types'

export function useAlive() {
  const alive = useRef(true)
  useEffect(() => {
    alive.current = true
    return () => { alive.current = false }
  }, [])
  return alive
}

export function errorMessage(error: unknown) {
  const message = error instanceof Error ? error.message : String(error)
  if (message.includes('401')) return '登录状态已过期，请重新登录后重试。'
  if (message.includes('403')) return '当前账号无法访问这份岗位资料。'
  if (message.includes('404')) return '这条记录已不存在，请刷新列表。'
  if (message === 'API 409') return '记录状态已改变。请刷新后重试。'
  if (message === 'Failed to fetch') return '暂时无法连接服务，请检查网络后重试。'
  return message || '操作未完成，请重试。'
}

export function Loading({ children = '正在读取…' }: { children?: React.ReactNode }) {
  return <div className="career-loading" role="status"><LoaderCircle size={18} className="career-spin" />{children}</div>
}

export function ErrorNotice({ message, onRetry }: { message: string; onRetry?: () => void }) {
  if (!message) return null
  return <div className="career-error" role="alert"><AlertCircle size={17} /><span>{message}</span>{onRetry && <button className="career-text-button" onClick={onRetry}><RotateCcw size={14} />重试</button>}</div>
}

export function formatDate(value?: string | null) {
  if (!value) return '时间未记录'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

export function safeUrl(value: unknown) {
  if (typeof value !== 'string') return undefined
  try {
    const url = new URL(value)
    return ['http:', 'https:'].includes(url.protocol) ? url.href : undefined
  } catch { return undefined }
}

export function Citations({ citations }: { citations?: (Citation | string)[] }) {
  if (!citations?.length) return null
  return <details className="career-citations"><summary>资料来源 · {citations.length}</summary><ul>{citations.map((citation, index) => {
    if (typeof citation === 'string') return <li key={index}>{citation}</li>
    const url = safeUrl(citation.sourceUrl)
    const label = citation.fileName || citation.title || ({ JD: '岗位 JD', RESUME: '简历', INTERVIEW_EXPERIENCE: '面经' }[citation.documentType ?? '']) || (citation.documentId ? `资料 #${citation.documentId}` : `来源 ${index + 1}`)
    return <li key={index}><strong>{label}</strong>{(citation.excerpt || citation.content) && <p>{citation.excerpt || citation.content}</p>}{url && <a href={url} target="_blank" rel="noopener noreferrer">打开来源<ExternalLink size={12} /></a>}</li>
  })}</ul></details>
}

export function QuestionDetails({ question }: { question: CareerQuestion }) {
  return <details className="career-question"><summary><span>{question.title}</span><small>{question.questionType || '岗位题'}</small></summary><div className="career-question-body"><h3>参考答案</h3><p className="career-prose">{question.referenceAnswer || '该题未保存参考答案。'}</p>{question.followUps?.length > 0 && <><h3>可能的追问</h3><ul>{question.followUps.map((followUp, index) => <li key={index}>{followUp}</li>)}</ul></>}<Citations citations={question.sourceCitations} /></div></details>
}
