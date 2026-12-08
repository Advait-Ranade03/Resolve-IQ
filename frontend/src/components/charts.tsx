import { Bar, BarChart, CartesianGrid, LabelList, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { Analytics, Count } from '../api/types'
import { formatDay, label } from '../lib/format'
import { Empty, Table } from './ui'
import { ChartNoAxesColumn } from 'lucide-react'

const axis = { stroke: 'var(--line)', tick: { fill: 'var(--muted)', fontSize: 12 }, tickLine: false }
const tooltip = {
  contentStyle: { background: 'var(--surface)', border: '1px solid var(--line)', borderRadius: 6, color: 'var(--ink)', fontSize: 13 },
  labelStyle: { color: 'var(--muted)' },
  itemStyle: { color: 'var(--ink)' },
}

export function VolumeChart({ data }: { data: Analytics['volume'] }) {
  return (
    <>
      <ResponsiveContainer width="100%" height={260}>
        <LineChart data={data} margin={{ top: 8, right: 12, bottom: 0, left: -20 }}>
          <CartesianGrid vertical={false} stroke="var(--line)" />
          <XAxis dataKey="day" tickFormatter={formatDay} minTickGap={32} {...axis} />
          <YAxis allowDecimals={false} {...axis} axisLine={false} />
          <Tooltip {...tooltip} labelFormatter={(day) => formatDay(String(day))} cursor={{ stroke: 'var(--muted)' }} />
          <Legend iconType="plainline" formatter={(text) => <span style={{ color: 'var(--ink)' }}>{text}</span>} />
          {([['created', 'Created', 1], ['resolved', 'Resolved', 2]] as const).map(([key, name, series]) => (
            <Line key={key} dataKey={key} name={name} type="linear" stroke={`var(--series-${series})`} strokeWidth={2} strokeLinecap="round" dot={false}
              activeDot={{ r: 5, stroke: 'var(--surface)', strokeWidth: 2 }} isAnimationActive={false} />
          ))}
        </LineChart>
      </ResponsiveContainer>
      <details className="mt-3">
        <summary className="cursor-pointer text-muted">Show as table</summary>
        <div className="mt-2 max-h-64 overflow-y-auto">
          <Table head={['Day', 'Created', 'Resolved']}>
            {data.map((d) => <tr key={d.day} className="tabular-nums"><td>{formatDay(d.day)}</td><td>{d.created}</td><td>{d.resolved}</td></tr>)}
          </Table>
        </div>
      </details>
    </>
  )
}

/** One series, one colour: length carries the value, and every bar is labelled with it. */
export function CountBars({ data, order, raw }: { data: Count[]; order?: readonly string[]; raw?: boolean }) {
  const sorted = order ? order.map((key) => data.find((d) => d.key === key) ?? { key, count: 0 }) : data
  if (data.length === 0) return <Empty icon={ChartNoAxesColumn} title="No tickets in this period" />
  const rows = sorted.map((d) => ({ name: raw ? d.key : label(d.key), count: d.count }))
  return (
    <ResponsiveContainer width="100%" height={rows.length * 34 + 8}>
      <BarChart data={rows} layout="vertical" margin={{ top: 0, right: 32, bottom: 0, left: 0 }}>
        <XAxis type="number" hide domain={[0, 'dataMax']} />
        <YAxis type="category" dataKey="name" width={120} {...axis} axisLine={false} tick={{ fill: 'var(--ink)', fontSize: 13 }} />
        <Tooltip {...tooltip} cursor={{ fill: 'var(--raised)' }} />
        <Bar dataKey="count" name="Tickets" fill="var(--series-1)" barSize={16} radius={[0, 4, 4, 0]} isAnimationActive={false}>
          <LabelList dataKey="count" position="right" style={{ fill: 'var(--ink)', fontSize: 13 }} />
        </Bar>
      </BarChart>
    </ResponsiveContainer>
  )
}
