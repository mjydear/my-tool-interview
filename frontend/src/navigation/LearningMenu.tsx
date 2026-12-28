import { useEffect, useState } from 'react'
import { BookOpen, BrainCircuit, ChevronDown, FileText, Library } from 'lucide-react'

export type LearningDestination = 'learn' | 'bank' | 'interview' | 'history'

const destinations: { id: LearningDestination; label: string; icon: typeof BookOpen }[] = [
  { id: 'learn', label: '技术知识', icon: BookOpen },
  { id: 'bank', label: '我的题库', icon: Library },
  { id: 'interview', label: '通用练习', icon: BrainCircuit },
  { id: 'history', label: '通用面试记录', icon: FileText },
]

export function LearningMenu({
  variant,
  current,
  includeHistory,
  onNavigate,
}: {
  variant: 'sidebar' | 'topbar' | 'career'
  current?: LearningDestination
  includeHistory: boolean
  onNavigate: (destination: LearningDestination) => void
}) {
  const [open, setOpen] = useState(variant === 'sidebar' && Boolean(current))
  const items = includeHistory ? destinations : destinations.filter(item => item.id !== 'history')

  useEffect(() => {
    if (variant === 'sidebar' && current) setOpen(true)
  }, [current, variant])

  const navigate = (destination: LearningDestination) => {
    setOpen(false)
    onNavigate(destination)
  }

  return <details open={open} onToggle={event => setOpen(event.currentTarget.open)} className={`learning-menu learning-menu-${variant}${current ? ' has-current' : ''}`}>
    <summary><BookOpen size={17} /><span>学习与练习</span><ChevronDown className="learning-menu-chevron" size={14} /></summary>
    <div className="learning-menu-panel" aria-label="学习与练习">
      {items.map(({ id, label, icon: Icon }) => <button key={id} type="button" aria-current={current === id ? 'page' : undefined} onClick={() => navigate(id)}>
        <Icon size={16} /><span>{label}</span>
      </button>)}
    </div>
  </details>
}
