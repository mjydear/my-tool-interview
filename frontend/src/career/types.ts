export type DocumentType = 'JD' | 'RESUME' | 'INTERVIEW_EXPERIENCE'

export type CareerDocument = {
  id: number | string
  documentType: DocumentType
  fileName: string
  sourceUrl: string
  sourcePlatform: string
  content?: string
  createdAt?: string
  updatedAt?: string
}

export type JobProfile = {
  companyName?: string
  positionName?: string
  jdText?: string
}

export type Citation = {
  documentId?: number | string
  documentType?: string
  sourceUrl?: string
  sourcePlatform?: string
  fileName?: string
  title?: string
  excerpt?: string
  content?: string
  [key: string]: unknown
}

export type CareerQuestion = {
  id: number
  title: string
  questionType: string
  difficulty: string
  referenceAnswer: string
  followUps: string[]
  sourceCitations: Citation[]
}

export type QuestionSet = {
  id: number
  name: string
  status: string
  questionCount: number
  createdAt?: string
  createdBy?: number | string
  questions?: CareerQuestion[]
}

export type InterviewTurn = {
  id: number
  questionId: number
  sequenceNo: number
  questionSnapshot: string
  referenceAnswerSnapshot?: string
  followUps?: string[]
  sourceCitations?: Citation[]
  answer?: string | null
  feedback?: string | null
  score?: number | null
  openedAt?: string | null
  answerDeadlineSeconds?: number
  answeredAt?: string | null
}

export type CareerInterview = {
  id: number
  workspaceId: string
  userId?: number | string
  questionSetId: number
  retryOfInterviewId?: number | null
  mode: string
  difficulty: string
  status: string
  currentIndex: number
  questionCount: number
  createdAt?: string
  completedAt?: string | null
  score?: number | null
  summary?: string | null
  reviewStatus?: 'PENDING' | 'RULES' | 'RUNNING' | 'READY' | 'FAILED'
  reviewError?: string | null
  turns?: InterviewTurn[]
}

export type WorkspaceBundle = {
  profile: JobProfile
  documents: CareerDocument[]
  sets: QuestionSet[]
  records: CareerInterview[]
}

export type WorkspaceTab = 'documents' | 'question-sets' | 'practice' | 'records'

export type CareerRoute =
  | { kind: 'home' }
  | { kind: 'demo'; tab: WorkspaceTab | 'review' }
  | { kind: 'workspace'; workspaceId: string; tab: WorkspaceTab; setId?: number }
  | { kind: 'interview'; workspaceId: string; interviewId: number; review?: boolean }
