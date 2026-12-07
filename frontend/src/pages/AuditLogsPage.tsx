import { useEffect, useMemo, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Bar, BarChart, CartesianGrid, Line, LineChart, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis, Cell } from 'recharts'
import { AlertTriangle, CheckCircle2, Copy, Download, Eye, FileClock, Search, ShieldAlert, UserRound, X } from 'lucide-react'
import { EmptyState, ErrorState, PageHeader, SkeletonPanel, StatCard } from '@/components/common'
import { AuditLog, auditLogApi } from '@/lib/api'
import { toast } from 'sonner'

const pageSize = 25
const colors = ['rgb(var(--primary))', '#059669', '#d97706', '#dc2626', '#0891b2', 'rgb(var(--sky))']

export default function AuditLogsPage() {
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [debouncedSearch, setDebouncedSearch] = useState('')
  const [filters, setFilters] = useState({
    action: '',
    entityType: '',
    role: '',
    status: '',
    tenant: '',
    httpMethod: '',
    browser: '',
    operatingSystem: '',
    fromDate: '',
    toDate: ''
  })
  const [selected, setSelected] = useState<AuditLog | null>(null)

  useEffect(() => {
    const handle = window.setTimeout(() => {
      setDebouncedSearch(search)
      setPage(0)
    }, 350)
    return () => window.clearTimeout(handle)
  }, [search])

  const params = useMemo(() => clean({
    page,
    size: pageSize,
    sort: 'createdAt,desc',
    search: debouncedSearch,
    ...filters,
    fromDate: filters.fromDate ? new Date(filters.fromDate).toISOString() : undefined,
    toDate: filters.toDate ? new Date(filters.toDate).toISOString() : undefined
  }), [page, debouncedSearch, filters])

  const logs = useQuery({ queryKey: ['audit-logs', params], queryFn: () => auditLogApi.list(params) })
  const timeline = useQuery({ queryKey: ['audit-timeline', params], queryFn: () => auditLogApi.timeline(params) })
  const stats = useQuery({ queryKey: ['audit-statistics'], queryFn: auditLogApi.statistics })

  const exportLogs = async (format: 'csv' | 'excel') => {
    try {
      const blob = await auditLogApi.export({ ...params, format })
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `audit-logs.${format === 'excel' ? 'xlsx' : 'csv'}`
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch {
      toast.error('Could not export audit logs')
    }
  }

  if (logs.isError) return <ErrorState onRetry={() => logs.refetch()} />

  const rows = logs.data?.content ?? []

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Security audit"
        title="Audit Logs"
        description="Workspace-scoped activity, request metadata, actor identity, outcomes, and immutable change history."
        actions={
          <div className="flex gap-2">
            {(['csv', 'excel'] as const).map((format) => (
              <button key={format} onClick={() => exportLogs(format)} className="inline-flex items-center gap-2 rounded-2xl border border-slate-200 bg-white px-3 py-2 text-sm font-semibold uppercase dark:border-white/10 dark:bg-zinc-900">
                <Download size={15} /> {format}
              </button>
            ))}
          </div>
        }
      />

      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-5">
        <StatCard icon={FileClock} label="Today's Events" value={String(stats.data?.todaysActions ?? 0)} trend="UTC day" />
        <StatCard icon={AlertTriangle} label="Failed Requests" value={String(stats.data?.failedActions ?? 0)} trend="30 days" tone="rose" />
        <StatCard icon={UserRound} label="Top Actors" value={String(stats.data?.mostActiveUsers.length ?? 0)} trend="active" tone="emerald" />
        <StatCard icon={CheckCircle2} label="Used Actions" value={String(stats.data?.topActions.length ?? 0)} trend="observed" tone="amber" />
        <StatCard icon={ShieldAlert} label="Security Alerts" value={String(stats.data?.securityAlerts ?? 0)} trend="watch" tone="rose" />
      </div>

      <section className="grid gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-sm dark:border-white/10 dark:bg-zinc-900 xl:grid-cols-[1.4fr_repeat(5,1fr)]">
        <label className="flex items-center gap-2 rounded-xl bg-slate-50 px-3 py-2 dark:bg-white/5">
          <Search size={16} className="text-slate-400" />
          <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search action, entity, actor, IP, email, request ID" className="w-full bg-transparent text-sm outline-none" />
        </label>
        <FilterInput label="Action" value={filters.action} onChange={(action) => setFilters((value) => ({ ...value, action }))} />
        <FilterInput label="Entity" value={filters.entityType} onChange={(entityType) => setFilters((value) => ({ ...value, entityType }))} />
        <FilterSelect label="Role" value={filters.role} options={['SUPER_ADMIN', 'SECURITY_ADMIN', 'OWNER', 'ADMIN', 'AGENT', 'USER']} onChange={(role) => setFilters((value) => ({ ...value, role }))} />
        <FilterSelect label="Status" value={filters.status} options={['SUCCESS', 'FAILED']} onChange={(status) => setFilters((value) => ({ ...value, status }))} />
        <FilterInput label="Tenant" value={filters.tenant} onChange={(tenant) => setFilters((value) => ({ ...value, tenant }))} />
        <FilterSelect label="HTTP method" value={filters.httpMethod} options={['GET', 'POST', 'PUT', 'PATCH', 'DELETE']} onChange={(httpMethod) => setFilters((value) => ({ ...value, httpMethod }))} />
        <FilterSelect label="Browser" value={filters.browser} options={['Chrome', 'Edge', 'Firefox', 'Safari', 'Unknown']} onChange={(browser) => setFilters((value) => ({ ...value, browser }))} />
        <FilterSelect label="OS" value={filters.operatingSystem} options={['Windows', 'macOS', 'Linux', 'Android', 'iOS', 'Unknown']} onChange={(operatingSystem) => setFilters((value) => ({ ...value, operatingSystem }))} />
        <input type="date" value={filters.fromDate} onChange={(event) => setFilters((value) => ({ ...value, fromDate: event.target.value }))} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5" />
        <input type="date" value={filters.toDate} onChange={(event) => setFilters((value) => ({ ...value, toDate: event.target.value }))} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5" />
        <button onClick={() => { setSearch(''); setFilters({ action: '', entityType: '', role: '', status: '', tenant: '', httpMethod: '', browser: '', operatingSystem: '', fromDate: '', toDate: '' }) }} className="rounded-xl border border-slate-200 px-3 py-2 text-sm dark:border-white/10">Clear</button>
      </section>

      <div className="grid gap-4 xl:grid-cols-[20rem_1fr]">
        <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-white/10 dark:bg-zinc-900">
          <h2 className="font-semibold">Timeline</h2>
          <div className="mt-4 space-y-3">
            {timeline.data?.map((bucket) => (
              <button key={`${bucket.key}-${bucket.date}`} onClick={() => setFilters((value) => ({ ...value, fromDate: bucket.date.slice(0, 10), toDate: bucket.date.slice(0, 10) }))} className="w-full rounded-xl border border-slate-100 p-3 text-left hover:bg-slate-50 dark:border-white/10 dark:hover:bg-white/5">
                <div className="flex items-center justify-between"><span className="font-medium">{bucket.key}</span><Badge tone="slate">{bucket.count}</Badge></div>
                <p className="mt-1 text-xs text-slate-500">{formatDate(bucket.date)} - {bucket.mostCommonAction}</p>
              </button>
            ))}
            {!timeline.data?.length && <p className="text-sm text-slate-500">No timeline events for this view.</p>}
          </div>
        </section>

        <section className="space-y-4">
          <div className="grid gap-4 xl:grid-cols-2">
            <ChartPanel title="Daily Activity">
              <ResponsiveContainer width="100%" height={220}>
                <LineChart data={stats.data?.activityGraph ?? []}><CartesianGrid strokeDasharray="3 3" opacity={0.12} /><XAxis dataKey="day" tick={{ fontSize: 11 }} /><YAxis tick={{ fontSize: 11 }} /><Tooltip /><Line dataKey="total" stroke="rgb(var(--primary))" strokeWidth={3} dot={false} /><Line dataKey="failed" stroke="#dc2626" strokeWidth={2} dot={false} /></LineChart>
              </ResponsiveContainer>
            </ChartPanel>
            <ChartPanel title="Actions by Category">
              <ResponsiveContainer width="100%" height={220}>
                <PieChart><Pie data={stats.data?.actionsByCategory ?? []} dataKey="count" nameKey="name" outerRadius={80}>{stats.data?.actionsByCategory.map((entry, index) => <Cell key={entry.name} fill={colors[index % colors.length]} />)}</Pie><Tooltip /></PieChart>
              </ResponsiveContainer>
            </ChartPanel>
            <ChartPanel title="Failed vs Successful">
              <ResponsiveContainer width="100%" height={220}>
                <BarChart data={stats.data?.activityGraph ?? []}><CartesianGrid strokeDasharray="3 3" opacity={0.12} /><XAxis dataKey="day" tick={{ fontSize: 11 }} /><YAxis tick={{ fontSize: 11 }} /><Tooltip /><Bar dataKey="success" fill="#059669" radius={[6, 6, 0, 0]} /><Bar dataKey="failed" fill="#dc2626" radius={[6, 6, 0, 0]} /></BarChart>
              </ResponsiveContainer>
            </ChartPanel>
            <ChartPanel title="Top Users">
              <div className="space-y-3">{(stats.data?.mostActiveUsers ?? []).map((actor) => <div key={actor.actorId ?? actor.actorEmail} className="flex items-center justify-between rounded-xl bg-slate-50 p-3 text-sm dark:bg-white/5"><span>{actor.actorName || actor.actorEmail || 'System'}</span><Badge>{actor.count}</Badge></div>)}</div>
            </ChartPanel>
          </div>

          <section className="rounded-2xl border border-slate-200 bg-white shadow-sm dark:border-white/10 dark:bg-zinc-900">
            {logs.isLoading ? <SkeletonPanel rows={8} /> : rows.length === 0 ? <EmptyState title="No audit events found" description="Try changing filters or date range." /> : (
              <div className="max-h-[42rem] overflow-auto">
                <table className="w-full min-w-[1100px] text-left text-sm">
                  <thead className="sticky top-0 bg-white text-xs uppercase tracking-wide text-slate-400 dark:bg-zinc-900">
                    <tr>{['Timestamp', 'Actor', 'Role', 'Action', 'Category', 'Entity', 'Status', 'IP', 'Browser', 'Execution', 'Request ID', ''].map((column) => <th key={column} className="px-4 py-3">{column}</th>)}</tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-white/10">
                    {rows.map((log) => (
                      <tr key={log.id} onClick={() => setSelected(log)} title={`${log.httpMethod ?? ''} ${log.endpoint ?? ''}`} className="cursor-pointer hover:bg-slate-50 dark:hover:bg-white/5">
                        <td className="px-4 py-3 whitespace-nowrap">{formatDate(log.createdAt)}</td>
                        <td className="px-4 py-3"><div className="font-medium">{log.actorName || 'System'}</div><div className="text-xs text-slate-500">{log.actorEmail}</div></td>
                        <td className="px-4 py-3"><Badge tone="slate">{log.actorRole || '-'}</Badge></td>
                        <td className="px-4 py-3 font-medium">{log.action}</td>
                        <td className="px-4 py-3">{log.category || '-'}</td>
                        <td className="px-4 py-3">{log.entityType || '-'}</td>
                        <td className="px-4 py-3"><StatusBadge value={log.status} /></td>
                        <td className="px-4 py-3">{log.ipAddress || '-'}</td>
                        <td className="px-4 py-3">{log.browser || '-'}</td>
                        <td className="px-4 py-3">{log.executionTime ?? 0} ms</td>
                        <td className="px-4 py-3 font-mono text-xs">{short(log.requestId)}</td>
                        <td className="px-4 py-3"><Eye size={16} /></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            <div className="flex items-center justify-between border-t border-slate-100 p-4 text-sm dark:border-white/10">
              <span className="text-slate-500">{logs.data?.totalElements ?? 0} events</span>
              <div className="flex gap-2">
                <button disabled={page === 0} onClick={() => setPage((value) => Math.max(0, value - 1))} className="rounded-xl border border-slate-200 px-3 py-2 disabled:opacity-50 dark:border-white/10">Previous</button>
                <button disabled={!logs.data || page + 1 >= logs.data.totalPages} onClick={() => setPage((value) => value + 1)} className="rounded-xl border border-slate-200 px-3 py-2 disabled:opacity-50 dark:border-white/10">Next</button>
              </div>
            </div>
          </section>
        </section>
      </div>

      {selected && <AuditDrawer log={selected} onClose={() => setSelected(null)} />}
    </div>
  )
}

function AuditDrawer({ log, onClose }: { log: AuditLog; onClose: () => void }) {
  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-slate-950/40">
      <aside className="h-full w-full max-w-2xl overflow-y-auto bg-white p-6 shadow-2xl dark:bg-zinc-950">
        <div className="flex items-start justify-between gap-4">
          <div><p className="text-xs uppercase tracking-[0.22em] text-primary-500">Audit event</p><h2 className="mt-2 text-xl font-semibold">{log.action}</h2><p className="text-sm text-slate-500">{formatDate(log.createdAt)}</p></div>
          <button onClick={onClose} className="rounded-xl border border-slate-200 p-2 dark:border-white/10"><X size={18} /></button>
        </div>
        <div className="mt-6 grid gap-3 sm:grid-cols-2">
          <Info label="Actor" value={log.actorName || 'System'} />
          <Info label="Email" value={log.actorEmail || '-'} />
          <Info label="Role" value={log.actorRole || '-'} />
          <Info label="Status" value={log.status} />
          <Info label="Endpoint" value={`${log.httpMethod ?? ''} ${log.endpoint ?? ''}`} />
          <Info label="Entity" value={[log.entityType, log.entityId].filter(Boolean).join(' / ') || '-'} />
          <Info label="Browser" value={log.browser || '-'} />
          <Info label="OS" value={log.operatingSystem || '-'} />
          <Info label="IP" value={log.ipAddress || '-'} />
          <Info label="Device" value={log.deviceType || '-'} />
          <Info label="Execution" value={`${log.executionTime ?? 0} ms`} />
          <Info label="Request ID" value={log.requestId || '-'} copy />
        </div>
        {log.failureReason && <div className="mt-4 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700 dark:border-red-500/20 dark:bg-red-500/10 dark:text-red-200">{log.failureReason}</div>}
        <JsonBlock title="Old Value" value={log.oldValue} />
        <JsonBlock title="New Value" value={log.newValue} />
        <JsonBlock title="Metadata" value={log.metadata} />
      </aside>
    </div>
  )
}

function JsonBlock({ title, value }: { title: string; value: string | null }) {
  const text = prettyJson(value)
  return <section className="mt-5"><div className="mb-2 flex items-center justify-between"><h3 className="font-semibold">{title}</h3><button onClick={() => navigator.clipboard.writeText(text)} className="rounded-lg border border-slate-200 p-2 dark:border-white/10"><Copy size={14} /></button></div><pre className="max-h-72 overflow-auto rounded-xl bg-slate-950 p-4 text-xs leading-5 text-emerald-200">{text}</pre></section>
}

function Info({ label, value, copy }: { label: string; value: string; copy?: boolean }) {
  return <div className="rounded-xl bg-slate-50 p-3 text-sm dark:bg-white/5"><p className="text-xs text-slate-500">{label}</p><div className="mt-1 flex items-center justify-between gap-2"><p className="min-w-0 truncate font-medium">{value}</p>{copy && <button onClick={() => navigator.clipboard.writeText(value)}><Copy size={14} /></button>}</div></div>
}

function ChartPanel({ title, children }: { title: string; children: React.ReactNode }) {
  return <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-white/10 dark:bg-zinc-900"><h2 className="mb-4 font-semibold">{title}</h2>{children}</section>
}

function FilterInput({ label, value, onChange }: { label: string; value: string; onChange: (value: string) => void }) {
  return <input value={value} onChange={(event) => onChange(event.target.value)} placeholder={label} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5" />
}

function FilterSelect({ label, value, options, onChange }: { label: string; value: string; options: string[]; onChange: (value: string) => void }) {
  return <select value={value} onChange={(event) => onChange(event.target.value)} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5"><option value="">{label}</option>{options.map((option) => <option key={option} value={option}>{option}</option>)}</select>
}

function Badge({ children, tone = 'primary' }: { children: React.ReactNode; tone?: 'primary' | 'slate' }) {
  return <span className={`rounded-full px-2 py-1 text-xs font-medium ${tone === 'slate' ? 'bg-slate-100 text-slate-600 dark:bg-white/10 dark:text-slate-300' : 'bg-primary-500/10 text-primary-500'}`}>{children}</span>
}

function StatusBadge({ value }: { value: string }) {
  const ok = value !== 'FAILED'
  return <span className={`rounded-full px-2 py-1 text-xs font-semibold ${ok ? 'bg-emerald-500/10 text-emerald-600' : 'bg-red-500/10 text-red-600'}`}>{value}</span>
}

function clean(values: Record<string, string | number | undefined>) {
  return Object.fromEntries(Object.entries(values).filter(([, value]) => value !== undefined && value !== '')) as Record<string, string | number>
}

function formatDate(value: string) {
  return new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))
}

function short(value: string | null) {
  return value ? value.slice(0, 12) : '-'
}

function prettyJson(value: string | null) {
  if (!value) return '{}'
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}
