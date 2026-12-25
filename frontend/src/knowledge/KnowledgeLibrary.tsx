import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { ChevronDown, ChevronRight, List, Search, Terminal, X } from 'lucide-react'
import { searchAll, type Tech } from '../api'
import { knowledgeArticles, type KnowledgeArticle, type KnowledgeSection } from './articles'
import './knowledge.css'

const groups = {
  '后端基础': ['后端基础', '后端框架', 'Web 接口'],
  '工程化': ['工程化', '运维', '前端辅助'],
  '数据与缓存': ['数据库', '数据访问', '数据持久化', '缓存', '缓存与并发', '分布式工具', '本地缓存'],
  '认证与权限': ['安全', '安全认证'],
  '事件与搜索': ['消息队列', '数据订阅', '事件驱动', '搜索', '搜索与 AI'],
  'AI 与外部服务': ['人工智能', '大模型', '对象存储', '通知', '基础设施'],
}

const topicAliases: Record<string, string> = {
  spring: 'spring-boot',
  security: 'spring-security',
  events: 'kafka',
  search: 'elasticsearch',
  rag: 'spring-ai-rag',
  oss: 'aliyun-oss',
}

function topicId(slug: string) {
  return topicAliases[slug] ?? slug
}

function buildCatalog(topics: Tech[]) {
  const catalog = new Map(knowledgeArticles.map((article) => [article.id, article]))
  for (const topic of topics) {
    const id = topicId(topic.id)
    const curated = catalog.get(id)
    const related = topic.relatedSlugs?.map(topicId)
    if (curated) {
      catalog.set(id, { ...curated, related: [...new Set([...(curated.related ?? []), ...(related ?? [])])] })
      continue
    }

    const sections: KnowledgeSection[] = []
    const introduction = topic.beginnerContent || topic.lessons[0]
    if (introduction && introduction !== topic.summary) {
      sections.push({ id: 'basics', title: '核心概念', paragraphs: [introduction] })
    }
    if (topic.projectUsage) {
      sections.push({ id: 'project', title: '项目实践', paragraphs: [topic.projectUsage] })
    } else if (topic.lessons.length > 1) {
      sections.push({ id: 'topics', title: '学习要点', paragraphs: topic.lessons.slice(1) })
    }
    catalog.set(id, {
      id,
      name: topic.name,
      group: Object.entries(groups).find(([, categories]) => categories.includes(topic.category))?.[0] ?? topic.category,
      summary: topic.summary,
      sections,
      related,
    })
  }
  return catalog
}

function articleMatches(article: KnowledgeArticle, query: string) {
  const keyword = query.toLowerCase()
  const terms = article.sections.flatMap((section) => [
    section.title,
    ...(section.paragraphs ?? []),
    ...(section.terms ?? []).map((term) => term.name + ' ' + term.description),
    ...(section.questions ?? []).flatMap((question) => [question.prompt, question.answer]),
  ])
  return [article.name, article.group, article.summary, ...terms]
    .some((value) => value.toLowerCase().includes(keyword))
}

export function KnowledgeLibrary({
  topics,
  selected,
  onSelect,
  onOpenQuestion,
}: {
  topics: Tech[]
  selected: string
  onSelect: (id: string) => void
  onOpenQuestion: (title: string) => void
}) {
  const catalog = useMemo(() => buildCatalog(topics), [topics])
  const grouped = useMemo(() => {
    const result = new Map(Object.keys(groups).map((name) => [name, [] as KnowledgeArticle[]]))
    for (const item of catalog.values()) {
      const entries = result.get(item.group) ?? []
      entries.push(item)
      result.set(item.group, entries)
    }
    return [...result].filter(([, entries]) => entries.length > 0)
  }, [catalog])

  const article = catalog.get(topicId(selected)) ?? knowledgeArticles[0]
  const [navOpen, setNavOpen] = useState(false)
  const [openGroups, setOpenGroups] = useState(() => new Set([article.group]))
  const [section, setSection] = useState({ articleId: '', id: '' })
  const [draft, setDraft] = useState('')
  const [query, setQuery] = useState('')
  const [questionResults, setQuestionResults] = useState<{ id: string; title: string }[]>([])
  const [searching, setSearching] = useState(false)
  const searchRequest = useRef(0)
  const focusArticle = useRef(false)
  const articleTitle = useRef<HTMLHeadingElement>(null)

  useEffect(() => {
    if (!focusArticle.current) return
    focusArticle.current = false
    articleTitle.current?.focus({ preventScroll: true })
    articleTitle.current?.scrollIntoView({ block: 'nearest' })
  }, [article.id, query])

  const matchingArticles = query ? [...catalog.values()].filter((item) => articleMatches(item, query)) : []
  const related = (article.related ?? [])
    .map((slug) => catalog.get(slug))
    .filter((item): item is KnowledgeArticle => item != null && item.id !== article.id)
  const activeSection = section.articleId === article.id ? section.id : article.sections[0]?.id

  function toggleGroup(name: string) {
    setOpenGroups((current) => {
      const updated = new Set(current)
      if (updated.has(name)) updated.delete(name)
      else updated.add(name)
      return updated
    })
  }

  function clearSearch() {
    searchRequest.current += 1
    setDraft('')
    setQuery('')
    setQuestionResults([])
    setSearching(false)
  }

  function openArticle(item: KnowledgeArticle) {
    const sameArticle = article.id === item.id && !query
    focusArticle.current = !sameArticle
    setNavOpen(false)
    setOpenGroups((current) => new Set([...current, item.group]))
    setSection({ articleId: item.id, id: item.sections[0]?.id ?? '' })
    clearSearch()
    onSelect(item.id)
    if (sameArticle) {
      articleTitle.current?.focus({ preventScroll: true })
      articleTitle.current?.scrollIntoView({ block: 'nearest' })
    }
  }

  function submitSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const requested = draft.trim()
    if (!requested) {
      clearSearch()
      return
    }
    const request = ++searchRequest.current
    setNavOpen(false)
    setQuery(requested)
    setQuestionResults([])
    setSearching(true)
    void searchAll(requested).then(({ questions }) => {
      if (searchRequest.current !== request) return
      setQuestionResults(questions.flatMap((question) =>
        typeof question?.title === 'string' ? [{ id: String(question.id ?? question.title), title: question.title }] : []))
      setSearching(false)
    })
  }

  return <div className="knowledge-library">
    <aside className="knowledge-catalog" aria-label="知识目录">
      <h2 className="knowledge-catalog-heading">知识目录</h2>
      <button className="knowledge-catalog-toggle" type="button" aria-controls="knowledge-categories"
        aria-expanded={navOpen} onClick={() => setNavOpen(!navOpen)}>
        <List size={17} />知识目录 <ChevronDown size={15} />
      </button>
      <div id="knowledge-categories" className={navOpen ? 'knowledge-categories expanded' : 'knowledge-categories'}>
        {grouped.map(([name, entries], index) => <div key={name} className="knowledge-group">
          <h3><button type="button" aria-expanded={openGroups.has(name)} aria-controls={`knowledge-group-${index}`}
            onClick={() => toggleGroup(name)}>
            <ChevronRight size={14} aria-hidden="true" />{name}
          </button></h3>
          <ul id={`knowledge-group-${index}`} hidden={!openGroups.has(name)}>
            {entries.map((item) => <li key={item.id}>
              <button type="button" aria-current={item.id === article.id && !query ? 'page' : undefined}
                onClick={() => openArticle(item)}>{item.name}</button>
            </li>)}
          </ul>
        </div>)}
      </div>
    </aside>

    <div className="knowledge-main">
      <div className="knowledge-toolbar">
        <div className="knowledge-breadcrumb">
          <span>技术知识</span>
          <ChevronRight size={14} aria-hidden="true" />
          <span>{query ? '搜索结果' : article.group}</span>
        </div>
        <form className="knowledge-search" role="search" onSubmit={submitSearch}>
          <label htmlFor="knowledge-search-input" className="visually-hidden">搜索知识或题目</label>
          <input id="knowledge-search-input" value={draft} onChange={(event) => setDraft(event.target.value)}
            placeholder="搜索知识或题目" type="search" />
          <button type="submit" aria-label="搜索"><Search size={16} /></button>
        </form>
      </div>

      {query ? <section className="knowledge-results" aria-label="搜索结果" aria-busy={searching}>
        <div className="knowledge-results-header">
          <h1>搜索结果</h1>
          <button className="knowledge-plain-button" type="button" onClick={clearSearch}><X size={15} />清除搜索</button>
        </div>
        <p className="knowledge-search-status" role="status">
          “{query}” · {matchingArticles.length} 篇知识文章{searching ? '，正在匹配题库…' : `，${questionResults.length} 道公共题目`}
        </p>
        {matchingArticles.length > 0 && <div className="knowledge-result-group">
          <h2>知识文章</h2>
          <ul>{matchingArticles.map((item) => <li key={item.id}>
            <button type="button" onClick={() => openArticle(item)}>
              <span><strong>{item.name}</strong><small>{item.summary}</small></span><ChevronRight size={16} />
            </button>
          </li>)}</ul>
        </div>}
        {questionResults.length > 0 && <div className="knowledge-result-group">
          <h2>公共题库</h2>
          <ul>{questionResults.map((question) => <li key={question.id}>
            <button type="button" onClick={() => onOpenQuestion(question.title)}>{question.title}<ChevronRight size={16} /></button>
          </li>)}</ul>
        </div>}
        {!searching && matchingArticles.length === 0 && questionResults.length === 0 &&
          <p className="knowledge-search-status">试试技术名称或更短的关键词。</p>}
      </section> : <div className="knowledge-reader">
        <header className="knowledge-article-header">
          <h1 ref={articleTitle} tabIndex={-1} id="knowledge-article-title">{article.name}</h1>
          <p>{article.summary}</p>
        </header>

        {article.sections.length > 0 && <nav className="knowledge-outline" aria-label="本页目录">
          <h2>本页目录</h2>
          <ul>
            {article.sections.map((item) => <li key={item.id}>
              <a href={`#knowledge-section-${item.id}`} aria-current={activeSection === item.id ? 'location' : undefined}
                onClick={(event) => {
                  event.preventDefault()
                  setSection({ articleId: article.id, id: item.id })
                  const target = document.getElementById(`knowledge-section-${item.id}`)
                  target?.focus({ preventScroll: true })
                  target?.scrollIntoView({ block: 'start' })
                }}>{item.title}</a>
            </li>)}
          </ul>
        </nav>}

        <article className="knowledge-article" key={article.id} aria-labelledby="knowledge-article-title">
          {article.sections.map((item) => <ArticleSection key={item.id} section={item} />)}
          {related.length > 0 && <section className="knowledge-related">
            <h2>继续阅读</h2>
            <ul>{related.map((item) => <li key={item.id}>
              <button className="knowledge-plain-button" type="button" onClick={() => openArticle(item)}>
                {item.name}<ChevronRight size={14} />
              </button>
            </li>)}</ul>
          </section>}
        </article>
      </div>}
    </div>
  </div>
}

function ArticleSection({ section }: { section: KnowledgeSection }) {
  const heading = `knowledge-section-${section.id}`
  return <section className="knowledge-section" aria-labelledby={heading}>
    <h2 id={heading} tabIndex={-1}>{section.title}</h2>
    {section.terms && <dl className="knowledge-terms">
      {section.terms.map((term) => <div key={term.name}><dt>{term.name}</dt><dd><InlineText text={term.description} /></dd></div>)}
    </dl>}
    {section.example && <div className="knowledge-code">
      <div><Terminal size={14} aria-hidden="true" />{section.example.label}</div>
      <pre><code>{section.example.code}</code></pre>
    </div>}
    {section.paragraphs?.map((paragraph) => <p key={paragraph}><InlineText text={paragraph} /></p>)}
    {section.questions?.map((question) => <details key={question.prompt} className="knowledge-question">
      <summary>{question.prompt}</summary>
      <p><InlineText text={question.answer} /></p>
    </details>)}
  </section>
}

function InlineText({ text }: { text: string }) {
  return <>{text.split(/(`[^`]+`)/).map((part, index) =>
    part.startsWith('`') && part.endsWith('`') && part.length > 2 ? <code key={index}>{part.slice(1, -1)}</code> : part)}</>
}
