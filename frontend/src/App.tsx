import { Compass } from 'lucide-react'
import { lazy, Suspense, type ReactNode } from 'react'
import { Link, Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { Toaster } from 'sonner'
import type { Role } from './api/types'
import { Layout } from './components/Layout'
import { Empty, Loading } from './components/ui'
import { useAuth } from './lib/auth'
import { AiAnalysisPage } from './pages/AiAnalysis'
import { AssistantPage } from './pages/Assistant'
import { LoginPage, RegisterPage } from './pages/Auth'
import { CreateTicketPage } from './pages/CreateTicket'
import { DashboardPage } from './pages/Dashboard'
import { DepartmentsPage } from './pages/Departments'
import { DuplicatesPage } from './pages/Duplicates'
import { KnowledgeDocumentPage, KnowledgePage } from './pages/Knowledge'
import { NotificationsPage } from './pages/Notifications'
import { SettingsPage } from './pages/Settings'
import { SlaPage } from './pages/Sla'
import { TicketDetailPage } from './pages/TicketDetail'
import { TicketsPage } from './pages/Tickets'
import { UsersPage } from './pages/Users'

// Charts are the largest dependency and only administrators need them.
const AnalyticsPage = lazy(() => import('./pages/Analytics'))

/** Convenience only: every rule is enforced again by the API. */
function Protected({ roles, children }: { roles?: Role[]; children: ReactNode }) {
  const { user, ready } = useAuth()
  const location = useLocation()
  if (!ready) return <Loading />
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />
  if (roles && !roles.includes(user.role)) return <Navigate to="/" replace />
  return children
}

const STAFF: Role[] = ['ADMIN', 'SUPPORT_ENGINEER']
const ADMIN: Role[] = ['ADMIN']

export function App() {
  return (
    <>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route element={<Protected><Layout /></Protected>}>
          <Route index element={<DashboardPage />} />
          <Route path="tickets" element={<TicketsPage />} />
          <Route path="tickets/new" element={<CreateTicketPage />} />
          <Route path="tickets/:id" element={<TicketDetailPage />} />
          <Route path="assistant" element={<AssistantPage />} />
          <Route path="knowledge" element={<KnowledgePage />} />
          <Route path="knowledge/:id" element={<KnowledgeDocumentPage />} />
          <Route path="duplicates" element={<DuplicatesPage />} />
          <Route path="notifications" element={<NotificationsPage />} />
          <Route path="settings" element={<SettingsPage />} />
          <Route path="ai-analysis" element={<Protected roles={STAFF}><AiAnalysisPage /></Protected>} />
          <Route path="sla" element={<Protected roles={STAFF}><SlaPage /></Protected>} />
          <Route path="analytics" element={<Protected roles={ADMIN}><Suspense fallback={<Loading />}><AnalyticsPage /></Suspense></Protected>} />
          <Route path="users" element={<Protected roles={ADMIN}><UsersPage /></Protected>} />
          <Route path="departments" element={<Protected roles={ADMIN}><DepartmentsPage /></Protected>} />
          <Route path="*" element={<Empty icon={Compass} title="This page does not exist"><Link to="/" className="text-accent-text hover:underline">Go to the dashboard</Link></Empty>} />
        </Route>
      </Routes>
      <Toaster position="bottom-right" toastOptions={{ style: { background: 'var(--surface)', color: 'var(--ink)', borderColor: 'var(--line)' } }} />
    </>
  )
}
