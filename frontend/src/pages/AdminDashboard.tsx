import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Bar, BarChart, CartesianGrid, Cell, Line, LineChart, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { Activity, CreditCard, Database, DollarSign, LifeBuoy, Server, Users, Zap } from 'lucide-react'
import { ErrorState, PageHeader, SkeletonPanel, StatCard } from '@/components/common'
import { api } from '@/lib/api'

interface DashboardData {
  ticketStatusMetrics: Array<{ status: string; count: number; last24h: number; avgHoursOpen: number }>
  aiUsageMetrics: Array<{ day: string; jobType: string; requestCount: number; avgTokens: number; totalCostCents: number; failureCount: number }>
  sentimentDistribution: Array<{ sentiment: string; count: number; percentage: number }>
  agentLeaderboard: Array<{ agentId: string; agentEmail: string; ticketsHandled: number; avgFirstResponseMinutes: number; resolvedCount: number; resolutionRate: number }>
}

const colors = ['#6366F1', '#10B981', '#F59E0B', '#EF4444', '#8B5CF6']

export default function AdminDashboard() {
  const [days, setDays] = useState(30)
  const { data, isLoading, isError, refetch } = useQuery<DashboardData>({
    queryKey: ['admin-dashboard', days],
    queryFn: async () => (await api.get(`/admin/dashboard?days=${days}`)).data
  })

  if (isLoading) return <div className="space-y-4"><PageHeader title="Dashboard Overview" description="Loading workspace intelligence." /><SkeletonPanel rows={8} /></div>
  if (isError) return <ErrorState onRetry={() => refetch()} />

  const totalTickets = data?.ticketStatusMetrics.reduce((sum, item) => sum + item.count, 0) ?? 0
  const apiCalls = data?.aiUsageMetrics.reduce((sum, item) => sum + item.requestCount, 0) ?? 0
  const cost = ((data?.aiUsageMetrics.reduce((sum, item) => sum + item.totalCostCents, 0) ?? 0) / 100).toLocaleString()

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Command center"
        title="Dashboard Overview"
        description="Revenue, usage, support, billing, and operational health across the workspace."
        actions={
          <select value={days} onChange={(event) => setDays(Number(event.target.value))} className="rounded-2xl border border-slate-200 bg-white px-4 py-2 text-sm dark:border-white/10 dark:bg-zinc-900">
            <option value={7}>Last 7 days</option>
            <option value={30}>Last 30 days</option>
            <option value={90}>Last 90 days</option>
          </select>
        }
      />
      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        <StatCard icon={DollarSign} label="Revenue" value="$128.4k" trend="+18.2%" />
        <StatCard icon={Users} label="Users" value="14,892" trend="+9.7%" tone="emerald" />
        <StatCard icon={LifeBuoy} label="Tickets" value={String(totalTickets)} trend={`${data?.ticketStatusMetrics[0]?.last24h ?? 0} today`} tone="amber" />
        <StatCard icon={Zap} label="API Calls" value={apiCalls.toLocaleString()} trend="Live" />
        <StatCard icon={Database} label="Storage" value="8.4 TB" trend="+3.1%" />
        <StatCard icon={CreditCard} label="MRR" value="$84.2k" trend="+12.4%" tone="emerald" />
        <StatCard icon={Activity} label="Growth" value="31%" trend="+6.2%" tone="emerald" />
        <StatCard icon={Server} label="Active Sessions" value="2,481" trend="99.99%" />
      </div>
      <div className="grid gap-4 xl:grid-cols-2">
        <Panel title="AI Usage & Cost">
          <ResponsiveContainer width="100%" height={290}>
            <LineChart data={data?.aiUsageMetrics}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="day" tick={{ fontSize: 12 }} />
              <YAxis tick={{ fontSize: 12 }} />
              <Tooltip />
              <Line type="monotone" dataKey="requestCount" stroke="#6366F1" strokeWidth={3} dot={false} />
              <Line type="monotone" dataKey="totalCostCents" stroke="#10B981" strokeWidth={3} dot={false} />
            </LineChart>
          </ResponsiveContainer>
        </Panel>
        <Panel title="Tickets by Status">
          <ResponsiveContainer width="100%" height={290}>
            <BarChart data={data?.ticketStatusMetrics}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="status" tick={{ fontSize: 12 }} />
              <YAxis tick={{ fontSize: 12 }} />
              <Tooltip />
              <Bar dataKey="count" fill="#6366F1" radius={[10, 10, 0, 0]} />
              <Bar dataKey="last24h" fill="#10B981" radius={[10, 10, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </Panel>
      </div>
      <div className="grid gap-4 xl:grid-cols-[0.8fr_1.2fr]">
        <Panel title="Sentiment">
          <ResponsiveContainer width="100%" height={260}>
            <PieChart>
              <Pie data={data?.sentimentDistribution} dataKey="count" innerRadius={55} outerRadius={90}>
                {data?.sentimentDistribution.map((entry, index) => <Cell key={entry.sentiment} fill={colors[index % colors.length]} />)}
              </Pie>
              <Tooltip />
            </PieChart>
          </ResponsiveContainer>
        </Panel>
        <Panel title="Agent Leaderboard">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="text-xs uppercase text-slate-400">
                <tr><th className="py-3">Agent</th><th>Tickets</th><th>First response</th><th>Resolved</th><th>Rate</th></tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-white/10">
                {data?.agentLeaderboard.map((agent) => (
                  <tr key={agent.agentId}>
                    <td className="py-3 font-medium">{agent.agentEmail}</td>
                    <td>{agent.ticketsHandled}</td>
                    <td>{agent.avgFirstResponseMinutes.toFixed(1)} min</td>
                    <td>{agent.resolvedCount}</td>
                    <td><span className="rounded-full bg-emerald-500/10 px-2 py-1 text-xs font-medium text-emerald-500">{agent.resolutionRate}%</span></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Panel>
      </div>
      <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
        <h2 className="font-semibold">System health</h2>
        <div className="mt-5 grid gap-3 md:grid-cols-4">
          {['API gateway', 'Billing', 'Notifications', `AI spend $${cost}`].map((item) => (
            <div key={item} className="rounded-2xl bg-slate-50 p-4 dark:bg-white/5"><p className="text-sm font-medium">{item}</p><p className="mt-1 text-xs text-emerald-500">Operational</p></div>
          ))}
        </div>
      </div>
    </div>
  )
}

function Panel({ title, children }: { title: string; children: React.ReactNode }) {
  return <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900"><h2 className="mb-5 font-semibold">{title}</h2>{children}</section>
}
