import { useQuery } from '@tanstack/react-query'
import { Activity, CreditCard, LifeBuoy, Users, Zap } from 'lucide-react'
import { EmptyState, ErrorState, PageHeader, SkeletonPanel, StatCard } from '@/components/common'
import { analyticsApi } from '@/lib/api'

export default function AdminDashboard() {
  const overview = useQuery({ queryKey: ['dashboard-overview'], queryFn: () => analyticsApi.overview({ range: 'LAST_30_DAYS' }) })
  const revenue = useQuery({ queryKey: ['dashboard-revenue'], queryFn: () => analyticsApi.revenue({ range: 'LAST_30_DAYS' }) })
  const users = useQuery({ queryKey: ['dashboard-users'], queryFn: () => analyticsApi.users({ range: 'LAST_30_DAYS' }) })
  const tickets = useQuery({ queryKey: ['dashboard-tickets'], queryFn: () => analyticsApi.tickets({ range: 'LAST_30_DAYS' }) })
  const apiUsage = useQuery({ queryKey: ['dashboard-api-usage'], queryFn: () => analyticsApi.apiUsage({ range: 'LAST_30_DAYS' }) })
  const queries = [overview, revenue, users, tickets, apiUsage]
  const retry = () => queries.forEach((query) => void query.refetch())

  if (queries.some((query) => query.isLoading)) return <div className="space-y-4"><PageHeader title="Dashboard Overview" description="Loading workspace metrics." /><SkeletonPanel rows={8} /></div>
  if (queries.some((query) => query.isError)) return <ErrorState onRetry={retry} />

  const data = [overview.data?.totalUsers, revenue.data?.totalRevenue, users.data?.totalUsers,
    tickets.data?.ticketsCreated, apiUsage.data?.totalRequests]
  const hasData = data.some((value) => value !== undefined && value !== null && value > 0)
  if (!hasData) return <div className="space-y-6"><PageHeader title="Dashboard Overview" description="Metrics for this workspace." /><EmptyState title="No data yet" description="Workspace metrics will appear here after users, tickets, or billing activity is recorded." /></div>

  const currency = new Intl.NumberFormat(undefined, { style: 'currency', currency: 'USD', maximumFractionDigits: 0 })
  return <div className="space-y-6">
    <PageHeader eyebrow="Workspace" title="Dashboard Overview" description="Metrics scoped to the current workspace for the last 30 days." />
    <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
      <StatCard icon={Users} label="Users" value={String(overview.data?.totalUsers ?? 0)} trend="Current workspace" />
      <StatCard icon={CreditCard} label="Revenue" value={currency.format((revenue.data?.totalRevenue ?? 0) / 100)} trend="Last 30 days" tone="emerald" />
      <StatCard icon={CreditCard} label="MRR" value={currency.format((revenue.data?.mrr ?? 0) / 100)} trend="Current workspace" tone="emerald" />
      <StatCard icon={LifeBuoy} label="Tickets created" value={String(tickets.data?.ticketsCreated ?? 0)} trend="Last 30 days" tone="amber" />
      <StatCard icon={Zap} label="API requests" value={(apiUsage.data?.totalRequests ?? 0).toLocaleString()} trend="Last 30 days" />
      <StatCard icon={Activity} label="Active users" value={String(users.data?.activeUsers ?? 0)} trend="Last 30 days" tone="emerald" />
    </div>
  </div>
}
