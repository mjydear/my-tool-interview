import { apiRequest, fetchJobProfile } from '../api'
import type { CareerDocument, CareerInterview, DocumentType, QuestionSet, WorkspaceBundle } from './types'

type DocumentPayload = {
  documentType: DocumentType
  fileName?: string
  sourceUrl?: string
  sourcePlatform?: string
  content: string
}

function documentFromApi(item: Record<string, unknown>): CareerDocument {
  return {
    id: String(item.id),
    documentType: String(item.documentType ?? item.document_type ?? 'INTERVIEW_EXPERIENCE') as DocumentType,
    fileName: String(item.fileName ?? item.file_name ?? ''),
    sourceUrl: String(item.sourceUrl ?? item.source_url ?? ''),
    sourcePlatform: String(item.sourcePlatform ?? item.source_platform ?? ''),
    content: typeof item.content === 'string' ? item.content : undefined,
    createdAt: String(item.createdAt ?? item.created_at ?? ''),
    updatedAt: String(item.updatedAt ?? item.updated_at ?? ''),
  }
}

export async function fetchWorkspaceBundle(workspaceId: string, signal?: AbortSignal): Promise<WorkspaceBundle> {
  const base = `/workspaces/${encodeURIComponent(workspaceId)}`
  const [profile, documents, sets, records] = await Promise.all([
    fetchJobProfile(workspaceId),
    apiRequest<Record<string, unknown>[]>(`${base}/documents`, { signal }),
    apiRequest<QuestionSet[]>(`${base}/question-sets`, { signal }),
    apiRequest<CareerInterview[]>(`${base}/interviews`, { signal }),
  ])
  return {
    profile: profile ?? {},
    documents: Array.isArray(documents) ? documents.map(documentFromApi) : [],
    sets: Array.isArray(sets) ? sets : [],
    records: Array.isArray(records) ? records : [],
  }
}

export async function fetchCareerDocument(workspaceId: string, documentId: number | string) {
  const document = await apiRequest<Record<string, unknown>>(`/workspaces/${encodeURIComponent(workspaceId)}/documents/${documentId}`)
  return documentFromApi(document)
}

export function saveCareerDocument(workspaceId: string, payload: DocumentPayload, documentId?: number | string) {
  const suffix = documentId == null ? '' : `/${documentId}`
  return apiRequest<CareerDocument>(`/workspaces/${encodeURIComponent(workspaceId)}/documents${suffix}`, {
    method: documentId == null ? 'POST' : 'PUT',
    body: JSON.stringify(payload),
  })
}

export function deleteCareerDocument(workspaceId: string, documentId: number | string) {
  return apiRequest<void>(`/workspaces/${encodeURIComponent(workspaceId)}/documents/${documentId}`, { method: 'DELETE' })
}

export function uploadCareerResume(workspaceId: string, file: File) {
  const body = new FormData()
  body.append('file', file)
  body.append('documentType', 'RESUME')
  return apiRequest<CareerDocument>(`/workspaces/${encodeURIComponent(workspaceId)}/documents/upload`, { method: 'POST', body })
}

export function fetchCareerQuestionSet(workspaceId: string, setId: number, signal?: AbortSignal) {
  return apiRequest<QuestionSet>(`/workspaces/${encodeURIComponent(workspaceId)}/question-sets/${setId}`, { signal })
}

export function generateWorkspaceQuestionSet(workspaceId: string, count = 10) {
  return apiRequest<{ questionSetId?: number; count?: number; questions?: unknown[] }>(`/workspaces/${encodeURIComponent(workspaceId)}/question-sets`, { method: 'POST', body: JSON.stringify({ count }) })
}

export function fetchCareerInterview(workspaceId: string, interviewId: number, signal?: AbortSignal) {
  return apiRequest<CareerInterview>(`/workspaces/${encodeURIComponent(workspaceId)}/interviews/${interviewId}`, { signal })
}

export function startCareerInterview(workspaceId: string, payload: { questionSetId: number; questionIds?: number[]; retryOfInterviewId?: number; requestId: string; difficulty: string }) {
  return apiRequest<CareerInterview>(`/workspaces/${encodeURIComponent(workspaceId)}/interviews`, { method: 'POST', body: JSON.stringify(payload) })
}

export function answerCareerInterview(workspaceId: string, interviewId: number, turnIndex: number, answer: string) {
  return apiRequest<CareerInterview>(`/workspaces/${encodeURIComponent(workspaceId)}/interviews/${interviewId}/answers`, { method: 'POST', body: JSON.stringify({ turnIndex, answer }) })
}

export function finishCareerInterview(workspaceId: string, interviewId: number) {
  return apiRequest<CareerInterview>(`/workspaces/${encodeURIComponent(workspaceId)}/interviews/${interviewId}/finish`, { method: 'POST' })
}

export function reviewCareerInterview(workspaceId: string, interviewId: number) {
  return apiRequest<CareerInterview>(`/workspaces/${encodeURIComponent(workspaceId)}/interviews/${interviewId}/review`, { method: 'POST' })
}
