import { useQuery } from '@tanstack/react-query'
import { Inbox } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import type { Dashboard, Engineer, Page, Status, TicketSummary } from '../api/types'
import { TicketTable } from '../components/ticket'
import { Avatar, Card, Empty, PageHeader, QueryView, Stat, Table } from '../components/ui'
import { useUser } from '../lib/auth'
import { label } from '../lib/format'

const ACTIVE: Status[] = ['OPEN', 'TRIAGED', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_USER', 'REOPENED']

function TicketList({ title, params, link, empty, showRequester }: {
  title: string; params: object; link: string; empty: ReactNode; showRequester?: boolean
}) {
  const query = useQuery({ queryKey: ['tickets', 'dashboard', params], queryFn: () => api.get<Page<TicketSummary>>('/tickets', { size: 6, ...params }) })
  return (
    <Card title={title} flush action={<Link to={link} className="font-medium text-accent-text hover:underline">View all</Link>}>
      <QueryView query={query}>
        {(page) => page.items.length ? <TicketTable tickets={page.items} showRequester={showRequester} /> : <Empty icon={Inbox} title="Nothing here">{empty}</Empty>}
      </QueryView>
    </Card>
  )
}

const Stats = ({ children }: { children: ReactNode }) => <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">{children}</div>

function AdminDashboard({ data }: { data: Dashboard }) {
  const engineers = useQuery({ queryKey: ['engineers'], queryFn: () => api.get<Engineer[]>('/users/engineers') })
  return (
    <>
      <Stats>
        <Stat label="Open tickets" value={data.open} />
        <Stat label="Unassigned" value={data.unassigned} tone={data.unassigned ? 'warn' : undefined} />
        <Stat label="Critical" value={data.critical} tone={data.critical ? 'bad' : undefined} />
        <Stat label="Overdue" value={data.overdue} tone={data.overdue ? 'bad' : undefined} />
      </Stats>
      <TicketList title="Overdue" params={{ overdue: true, sort: 'due,asc' }} link="/tickets?overdue=true" empty="Every ticket is within its target." />
      <TicketList title="Waiting for an engineer" params={{ scope: 'UNASSIGNED', status: ACTIVE, sort: 'priority,desc' }} link="/tickets?scope=UNASSIGNED" empty="All tickets are assigned." />
      <Card title="Workload" flush>
        <QueryView query={engineers} rows={2}>
          {(list) => (
            <Table head={['Engineer', 'Team', 'Active tickets']}>
              {list.map((e) => (
                <tr key={e.id}>
                  <td className="flex items-center gap-2"><Avatar name={e.fullName} />{e.fullName}</td>
                  <td className="text-muted">{label(e.supportTeam)}</td>
                  <td className="tabular-nums">{e.activeTickets}</td>
                </tr>
              ))}
            </Table>
          )}
        </QueryView>
      </Card>
    </>
  )
}

const EngineerDashboard = ({ data }: { data: Dashboard }) => (
  <>
    <Stats>
      <Stat label="Assigned to me" value={data.open} />
      <Stat label="Waiting for user" value={data.waitingForUser} />
      <Stat label="Overdue" value={data.overdue} tone={data.overdue ? 'bad' : undefined} />
      <Stat label="Resolved in 30 days" value={data.resolvedLast30Days} />
    </Stats>
    <TicketList title="My work, most urgent first" params={{ scope: 'ASSIGNED_TO_ME', status: ACTIVE, sort: 'due,asc' }} link="/tickets?scope=ASSIGNED_TO_ME" empty="Pick a ticket from the queue below." />
    <TicketList title={`Queue (${data.unassigned} unassigned)`} params={{ scope: 'UNASSIGNED', status: ACTIVE, sort: 'priority,desc' }} link="/tickets?scope=UNASSIGNED" empty="The queue is empty." />
  </>
)

const EmployeeDashboard = ({ data }: { data: Dashboard }) => (
  <>
    <Stats>
      <Stat label="Open tickets" value={data.open} />
      <Stat label="Being worked on" value={data.inProgress} />
      <Stat label="Waiting for your reply" value={data.waitingForUser} tone={data.waitingForUser ? 'warn' : undefined} />
      <Stat label="Resolved in 30 days" value={data.resolvedLast30Days} />
    </Stats>
    <TicketList title="My recent tickets" params={{ sort: 'updatedAt,desc' }} link="/tickets" showRequester={false}
      empty={<>Is something not working? <Link to="/tickets/new" className="text-accent-text hover:underline">Create a ticket</Link> or <Link to="/assistant" className="text-accent-text hover:underline">ask the assistant</Link>.</>} />
  </>
)

export function DashboardPage() {
  const user = useUser()
  const query = useQuery({ queryKey: ['dashboard'], queryFn: () => api.get<Dashboard>('/dashboard'), refetchInterval: 60_000 })
  const View = { ADMIN: AdminDashboard, SUPPORT_ENGINEER: EngineerDashboard, EMPLOYEE: EmployeeDashboard }[user.role]
  return (
    <>
      <PageHeader title={`Hello, ${user.fullName.split(' ')[0]}`} />
      <QueryView query={query}>{(data) => <div className="space-y-6"><View data={data} /></div>}</QueryView>
    </>
  )
}
