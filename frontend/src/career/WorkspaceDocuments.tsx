import { useRef, useState, type FormEvent } from 'react'
import { ArrowRight, ExternalLink, FileText, FileUser, MessageSquareText, Plus, Trash2, Upload, X } from 'lucide-react'
import { saveJobProfile, type Workspace } from '../api'
import { deleteCareerDocument, fetchCareerDocument, saveCareerDocument, uploadCareerResume } from './api'
import { ErrorNotice, errorMessage, formatDate, safeUrl, useAlive } from './shared'
import type { CareerDocument, DocumentType, WorkspaceBundle } from './types'

const documentLabels: Record<DocumentType, string> = { JD: '岗位 JD', RESUME: '简历', INTERVIEW_EXPERIENCE: '面经' }
type Editor = { id?: number | string; documentType: DocumentType; fileName: string; sourceUrl: string; sourcePlatform: string; content: string }

export function WorkspaceDocuments({ workspace, bundle, onChanged, onOpenSets, isGuest = false }: { workspace: Workspace; bundle: WorkspaceBundle; onChanged: () => void; onOpenSets: () => void; isGuest?: boolean }) {
  const [editor, setEditor] = useState<Editor | null>(null)
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [deleteId, setDeleteId] = useState<number | string | null>(null)
  const fileInput = useRef<HTMLInputElement>(null)
  const alive = useAlive()
  const editorRequest = useRef(0)
  const company = bundle.profile.companyName || workspace.companyName || ''
  const position = bundle.profile.positionName || workspace.positionName || workspace.name
  const query = encodeURIComponent(`${company} ${position} 面经`.trim())

  const openEditor = async (documentType: DocumentType, document?: CareerDocument) => {
    if (isGuest) return
    const request = ++editorRequest.current
    setError('')
    setNotice('')
    if (documentType === 'JD') {
      setEditor({ documentType, fileName: '岗位 JD', sourceUrl: '', sourcePlatform: '', content: bundle.profile.jdText || document?.content || '' })
      return
    }
    if (!document) {
      setEditor({ documentType, fileName: '', sourceUrl: '', sourcePlatform: '', content: '' })
      return
    }
    setBusy(`open-${document.id}`)
    try {
      const detail = await fetchCareerDocument(workspace.id, document.id)
      if (!alive.current || request !== editorRequest.current) return
      setEditor({ id: detail.id, documentType, fileName: detail.fileName, sourceUrl: detail.sourceUrl, sourcePlatform: detail.sourcePlatform, content: detail.content || '' })
    } catch (cause) { if (alive.current && request === editorRequest.current) setError(errorMessage(cause)) }
    finally { if (alive.current && request === editorRequest.current) setBusy('') }
  }

  const save = async (event: FormEvent) => {
    event.preventDefault()
    if (!editor || !editor.content.trim() || busy) return
    setBusy('save')
    setError('')
    try {
      if (editor.documentType === 'JD') {
        await saveJobProfile(workspace.id, { companyName: company, positionName: position, jdText: editor.content.trim() })
      } else {
        await saveCareerDocument(workspace.id, { documentType: editor.documentType, fileName: editor.fileName.trim() || documentLabels[editor.documentType], sourceUrl: editor.sourceUrl.trim(), sourcePlatform: editor.sourcePlatform.trim(), content: editor.content.trim() }, editor.id)
      }
      if (!alive.current) return
      setEditor(null)
      setNotice('资料已保存。')
      onChanged()
    } catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) setBusy('') }
  }

  const upload = async (file?: File) => {
    if (!file || busy) return
    setError('')
    setNotice('')
    if (!file.name.toLowerCase().endsWith('.pdf') || file.size > 5 * 1024 * 1024) {
      setError('请选择 5 MB 以内的文字版 PDF 简历。')
      if (fileInput.current) fileInput.current.value = ''
      return
    }
    setBusy('upload')
    try {
      await uploadCareerResume(workspace.id, file)
      if (!alive.current) return
      setNotice('简历已上传并保存。')
      onChanged()
    } catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) { setBusy(''); if (fileInput.current) fileInput.current.value = '' } }
  }

  const remove = async () => {
    if (deleteId == null || busy) return
    setBusy('delete')
    setError('')
    try {
      await deleteCareerDocument(workspace.id, deleteId)
      if (!alive.current) return
      if (String(editor?.id) === String(deleteId)) setEditor(null)
      setDeleteId(null)
      setNotice('资料已删除。')
      onChanged()
    } catch (cause) { if (alive.current) setError(errorMessage(cause)) }
    finally { if (alive.current) setBusy('') }
  }

  return <>
    <article className="career-panel">
      <div className="career-panel-heading"><div><h2>岗位资料</h2><p>生成题集时会参考已保存的正文。</p></div><span className="career-tag">{bundle.documents.length} 份资料</span></div>
      <ErrorNotice message={error} />
      {notice && <p role="status" className="career-notice">{notice}</p>}
      {(['JD', 'RESUME', 'INTERVIEW_EXPERIENCE'] as DocumentType[]).map((type) => {
        const documents = bundle.documents.filter(document => document.documentType === type)
        const Icon = type === 'JD' ? FileText : type === 'RESUME' ? FileUser : MessageSquareText
        const hasJd = type === 'JD' && Boolean(bundle.profile.jdText?.trim())
        return <section className="career-document-group" key={type}>
          <div className="career-document-heading"><span className="career-mini-icon"><Icon size={18} /></span><div><h3>{documentLabels[type]}</h3><p>{type === 'JD' ? (hasJd ? '职责与技术要求已保存' : '添加目标岗位的职责与技术要求') : type === 'RESUME' ? '项目经历与技术栈，支持文字版 PDF' : '手动粘贴正文，可附上来源链接'}</p></div>{!isGuest && <div className="career-actions"><button className="career-button career-secondary" disabled={Boolean(busy)} onClick={() => void openEditor(type)}>{type === 'JD' ? (hasJd ? '编辑' : '添加') : <><Plus size={14} />添加</>}</button>{type === 'RESUME' && <button className="career-text-button" disabled={Boolean(busy)} onClick={() => fileInput.current?.click()}><Upload size={14} />{busy === 'upload' ? '解析中…' : '上传 PDF'}</button>}</div>}</div>
          {isGuest ? documents.map(document => <details className="career-demo-document" key={document.id}><summary>查看示例{documentLabels[type]}</summary><p className="career-prose">{document.content}</p></details>) : type !== 'JD' && documents.map(document => <div className="career-document-row" key={document.id}><div><strong>{document.fileName || documentLabels[type]}</strong><small>{formatDate(document.updatedAt || document.createdAt)}{document.sourcePlatform && ` · ${document.sourcePlatform}`}</small>{safeUrl(document.sourceUrl) && <a href={safeUrl(document.sourceUrl)} target="_blank" rel="noopener noreferrer">来源链接<ExternalLink size={12} /></a>}</div><button className="career-text-button" disabled={Boolean(busy)} onClick={() => void openEditor(type, document)}>{busy === `open-${document.id}` ? '读取中…' : '编辑'}</button><button className="career-icon-button" aria-label={`删除${document.fileName || documentLabels[type]}`} disabled={Boolean(busy)} onClick={() => setDeleteId(document.id)}><Trash2 size={15} /></button></div>)}
        </section>
      })}
      <input ref={fileInput} className="career-visually-hidden" type="file" accept=".pdf,application/pdf" aria-label="上传 PDF 简历" onChange={event => void upload(event.target.files?.[0])} />
      {deleteId != null && <div className="career-confirm" role="alertdialog" aria-label="删除资料确认"><p>删除这份资料？已生成的题集和练习会保留当时的内容。</p><div className="career-actions"><button className="career-button career-danger" onClick={() => void remove()} disabled={Boolean(busy)}>{busy === 'delete' ? '删除中…' : '确认删除'}</button><button className="career-button career-secondary" disabled={Boolean(busy)} onClick={() => setDeleteId(null)}>取消</button></div></div>}
      {editor && <form className="career-editor" onSubmit={event => void save(event)}>
        <div className="career-panel-heading"><h3>{editor.id != null || (editor.documentType === 'JD' && bundle.profile.jdText) ? '编辑' : '添加'}{documentLabels[editor.documentType]}</h3><button className="career-icon-button" type="button" aria-label="收起资料编辑" disabled={Boolean(busy)} onClick={() => { ++editorRequest.current; setEditor(null) }}><X size={17} /></button></div>
        {editor.documentType !== 'JD' && <label>资料名称<input value={editor.fileName} maxLength={255} placeholder={documentLabels[editor.documentType]} onChange={event => setEditor({ ...editor, fileName: event.target.value })} /></label>}
        <label>正文<textarea autoFocus rows={9} required maxLength={100000} value={editor.content} onChange={event => setEditor({ ...editor, content: event.target.value })} placeholder="粘贴岗位要求、项目经历或面经正文…" /></label>
        {editor.documentType !== 'JD' && <div className="career-form-grid"><label>来源链接（选填）<input type="url" value={editor.sourceUrl} maxLength={2000} placeholder="https://" onChange={event => setEditor({ ...editor, sourceUrl: event.target.value })} /></label><label>来源平台（选填）<select value={editor.sourcePlatform} onChange={event => setEditor({ ...editor, sourcePlatform: event.target.value })}><option value="">自行整理</option><option value="小红书">小红书</option><option value="牛客">牛客</option>{editor.sourcePlatform && !['小红书', '牛客'].includes(editor.sourcePlatform) && <option value={editor.sourcePlatform}>{editor.sourcePlatform}</option>}</select></label></div>}
        {editor.documentType === 'INTERVIEW_EXPERIENCE' && <div className="career-source-search"><p>搜索后，将需要参考的面经正文粘贴到上方。</p><a href={`https://www.xiaohongshu.com/search_result?keyword=${query}`} target="_blank" rel="noopener noreferrer">去小红书搜索<ExternalLink size={12} /></a><a href={`https://www.nowcoder.com/search/all?query=${query}`} target="_blank" rel="noopener noreferrer">去牛客搜索<ExternalLink size={12} /></a></div>}
        <div className="career-actions"><button className="career-button career-primary" disabled={Boolean(busy) || !editor.content.trim()}>{busy === 'save' ? '保存中…' : '保存资料'}</button><button className="career-button career-secondary" type="button" disabled={Boolean(busy)} onClick={() => setEditor(null)}>取消</button></div>
      </form>}
    </article>
    <div className="career-footer-action"><button className="career-button career-primary" onClick={onOpenSets}>查看岗位题集<ArrowRight size={15} /></button></div>
  </>
}
