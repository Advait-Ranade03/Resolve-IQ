export type Role = 'ADMIN' | 'SUPPORT_ENGINEER' | 'EMPLOYEE'

export const STATUSES = ['OPEN', 'TRIAGED', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_USER', 'RESOLVED', 'CLOSED', 'REOPENED'] as const
export const PRIORITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'] as const
export const CATEGORIES = ['NETWORK', 'HARDWARE', 'SOFTWARE', 'DATABASE', 'SECURITY', 'ACCESS', 'DEPLOYMENT', 'OTHER'] as const
export const TEAMS = [
  'NETWORK_OPERATIONS', 'DESKTOP_SUPPORT', 'APPLICATION_SUPPORT', 'DATABASE_ADMINISTRATION',
  'SECURITY_OPERATIONS', 'IDENTITY_ACCESS', 'PLATFORM_ENGINEERING', 'SERVICE_DESK',
] as const

export type Status = (typeof STATUSES)[number]
export type Priority = (typeof PRIORITIES)[number]
export type Category = (typeof CATEGORIES)[number]
export type Team = (typeof TEAMS)[number]
export type SearchMode = 'SEMANTIC' | 'LEXICAL'

export interface Page<T> { items: T[]; page: number; size: number; totalItems: number; totalPages: number }
export interface Ref { id: string; name: string }
export interface UserRef { id: string; fullName: string; jobTitle: string | null }

export interface User {
  id: string; fullName: string; email: string; jobTitle: string | null; role: Role; supportTeam: Team | null
  department: Ref | null; active: boolean; lastLoginAt: string | null; createdAt: string
}
export interface AuthResponse { accessToken: string; expiresAt: string; user: User }
export interface Engineer { id: string; fullName: string; supportTeam: Team | null; activeTickets: number }
export interface Department { id: string; name: string; description: string | null; active: boolean; userCount: number; openTicketCount: number }

export type SlaState = 'ON_TRACK' | 'AT_RISK' | 'BREACHED' | 'PAUSED' | 'MET'
export interface Sla {
  state: SlaState; responseDueAt: string; resolutionDueAt: string; firstRespondedAt: string | null
  responseBreached: boolean; resolutionBreached: boolean; escalationLevel: number
}
export interface TicketSummary {
  id: string; reference: string; title: string; status: Status; priority: Priority; category: Category
  supportTeam: Team | null; requester: UserRef; assignee: UserRef | null; department: Ref | null
  createdAt: string; updatedAt: string; sla: Sla
}
export interface TicketRef { id: string; reference: string; title: string }
export interface TicketDetail {
  ticket: TicketSummary; description: string; resolutionNotes: string | null; resolvedAt: string | null; closedAt: string | null
  duplicateOf: TicketRef | null; version: number
  permissions: {
    canEdit: boolean; canTriage: boolean; canWork: boolean; canAssign: boolean; canClaim: boolean; staff: boolean
    transitions: Status[]
  }
}
export interface Comment { id: string; author: UserRef; fromSupport: boolean; body: string; internal: boolean; createdAt: string }
export interface Attachment { id: string; fileName: string; contentType: string; sizeBytes: number; uploadedBy: UserRef; createdAt: string }
export interface HistoryEntry { id: string; action: string; actor: string; oldValue: string | null; newValue: string | null; createdAt: string }

export interface Source { number: number; documentId: string; documentTitle: string; heading: string; excerpt: string; score: number }
export type Decision = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'EDITED'
export interface Recommendation {
  id: string; type: 'TRIAGE' | 'RESOLUTION'; status: 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FALLBACK' | 'FAILED'
  decision: Decision; category: Category | null; priority: Priority | null; severity: string | null; supportTeam: Team | null
  summary: string | null; recommendedResolution: string | null; reasoning: string | null; keywords: string[]
  possibleCauses: string[]; troubleshootingSteps: string[]; sources: Source[]; confidence: number | null
  provider: string | null; model: string | null; attempts: number; latencyMs: number | null; errorMessage: string | null
  createdAt: string
  feedback: { userName: string; decision: Decision; editedContent: string | null; comment: string | null; createdAt: string }[]
}
export interface AnalysisItem {
  ticket: TicketRef; ticketStatus: Status; currentCategory: Category; currentPriority: Priority; recommendation: Recommendation
}
export interface AiStatus {
  provider: string; chatModel: string; embeddingModel: string | null; chatAvailable: boolean; embeddingAvailable: boolean; message: string
}
export interface DuplicateCandidate {
  ticketId: string | null; reference: string; title: string | null; status: Status; priority: Priority; category: Category
  similarity: number; createdAt: string
}
export interface DuplicateResult { searchMode: SearchMode; threshold: number; candidates: DuplicateCandidate[] }
export interface DuplicatePairs {
  searchMode: SearchMode; threshold: number
  pairs: { first: DuplicateCandidate; second: DuplicateCandidate; similarity: number; linked: boolean }[]
}

export interface KnowledgeDoc {
  id: string; title: string; fileName: string; fileType: 'PDF' | 'TXT' | 'MARKDOWN'; category: Category
  audience: 'EVERYONE' | 'SUPPORT_ONLY'; status: 'PENDING' | 'PROCESSING' | 'INDEXED' | 'FAILED'; chunkCount: number
  sizeBytes: number; errorMessage: string | null; indexedAt: string | null; createdAt: string
}
export interface Answer {
  id: string; question: string; answer: string; grounded: boolean; topScore: number | null; sources: Source[]
  provider: string | null; searchMode: SearchMode; latencyMs: number; createdAt: string
}

export interface Notification {
  id: string; type: string; title: string; message: string; ticketId: string | null; read: boolean; createdAt: string
}
export interface Dashboard {
  open: number; inProgress: number; waitingForUser: number; resolvedLast30Days: number; critical: number; overdue: number; unassigned: number
}
export interface Count { key: string; count: number }
export interface Analytics {
  days: number
  totals: {
    total: number; resolved: number; open: number; criticalOpen: number; overdue: number; slaBreached: number
    avgResolutionMinutes: number | null; avgFirstResponseMinutes: number | null
  }
  byDepartment: Count[]; byCategory: Count[]; byPriority: Count[]; byStatus: Count[]
  volume: { day: string; created: number; resolved: number }[]
  aiQuality: { generated: number; fallback: number; accepted: number; edited: number; rejected: number; acceptanceRate: number | null; avgLatencyMs: number | null }
  recurring: { ticketId: string; reference: string; title: string; category: Category; occurrences: number }[]
}

export interface CategoryConfig { code: Category; displayName: string; description: string | null; defaultTeam: Team; active: boolean }
export interface SlaPolicy { priority: Priority; responseMinutes: number; resolutionMinutes: number }
export interface Setting { key: string; value: string; defaultValue: string; min: number; max: number }
export interface AuditLog {
  id: string; actorEmail: string | null; action: string; entityType: string | null; entityId: string | null; details: string | null; createdAt: string
}
