import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Repeat } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import { PRIORITIES, type Analytics } from '../api/types'
import { CountBars, VolumeChart } from '../components/charts'
import { Card, Empty, PageHeader, QueryView, Select, Stat, Table } from '../components/ui'
import { formatMinutes, label, percent } from '../lib/format'

export default function AnalyticsPage() {
  const [days, setDays] = useState(30)
  const query = useQuery({ queryKey: ['analytics', days], queryFn: () => api.get<Analytics>('/analytics/overview', { days }), placeholderData: keepPreviousData })
  return (
    <>
      <PageHeader title="Analytics">
        <Select aria-label="Period" className="w-auto!" value={days} onChange={(e) => setDays(Number(e.target.value))}>
          <option value={7}>Last 7 days</option><option value={30}>Last 30 days</option><option value={90}>Last 90 days</option><option value={365}>Last year</option>
        </Select>
      </PageHeader>
      <QueryView query={query} rows={10}>
        {({ totals: t, aiQuality: ai, ...data }) => (
          <div className="space-y-6">
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <Stat label="Tickets created" value={t.total} hint={`Last ${data.days} days`} />
              <Stat label="Of these resolved" value={t.resolved} hint={t.total ? `${percent(t.resolved / t.total)} of created` : undefined} />
              <Stat label="Average first response" value={formatMinutes(t.avgFirstResponseMinutes)} />
              <Stat label="Average resolution" value={formatMinutes(t.avgResolutionMinutes)} />
              <Stat label="Open now" value={t.open} />
              <Stat label="Critical now" value={t.criticalOpen} tone={t.criticalOpen ? 'bad' : undefined} />
              <Stat label="Overdue now" value={t.overdue} tone={t.overdue ? 'bad' : undefined} />
              <Stat label="Missed a target" value={t.slaBreached} hint={`Last ${data.days} days`} />
            </div>
            <Card title="Tickets per day"><VolumeChart data={data.volume} /></Card>
            <div className="grid gap-6 lg:grid-cols-2">
              <Card title="By category"><CountBars data={data.byCategory} /></Card>
              <Card title="By status"><CountBars data={data.byStatus} /></Card>
              <Card title="By priority"><CountBars data={data.byPriority} order={PRIORITIES} /></Card>
              <Card title="By department"><CountBars data={data.byDepartment} raw /></Card>
              <Card title="AI suggestions">
                <p className="text-3xl font-semibold tracking-tight">{percent(ai.acceptanceRate)}</p>
                <p className="mb-4 text-muted">accepted without changes, of all reviewed suggestions</p>
                <dl className="grid grid-cols-2 gap-y-2 sm:grid-cols-3 [&_dd]:font-medium [&_dt]:text-muted">
                  <div><dt>Accepted</dt><dd>{ai.accepted}</dd></div><div><dt>Edited</dt><dd>{ai.edited}</dd></div><div><dt>Rejected</dt><dd>{ai.rejected}</dd></div>
                  <div><dt>Generated</dt><dd>{ai.generated}</dd></div><div><dt>By fallback</dt><dd>{ai.fallback}</dd></div>
                  <div><dt>Average time</dt><dd>{ai.avgLatencyMs === null ? '–' : `${(ai.avgLatencyMs / 1000).toFixed(1)} s`}</dd></div>
                </dl>
              </Card>
              <Card title="Recurring incidents" flush>
                {data.recurring.length === 0 ? <Empty icon={Repeat} title="No recurring incidents in this period" /> : (
                  <Table head={['Typical ticket', 'Category', 'Similar tickets']}>
                    {data.recurring.map((r) => (
                      <tr key={r.ticketId}><td className="w-full"><Link to={`/tickets/${r.ticketId}`} className="font-medium hover:underline">{r.title}</Link></td><td className="text-muted">{label(r.category)}</td><td className="tabular-nums">{r.occurrences}</td></tr>
                    ))}
                  </Table>
                )}
              </Card>
            </div>
          </div>
        )}
      </QueryView>
    </>
  )
}
