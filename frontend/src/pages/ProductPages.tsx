import { Activity, Bell, CreditCard, Database, FileClock, Globe2, KeyRound, Lock, Plug, Server, Settings, Shield, Users, Plus, Trash2, Send, Pencil } from 'lucide-react'
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { auditLogApi, webhookApi, WebhookEndpoint, WebhookEventType } from '@/lib/api'
import { EmptyState, ErrorState, PageHeader, SkeletonPanel, StatCard } from '@/components/common'

const iconMap = { analytics: Activity, users: Users, billing: CreditCard, settings: Settings, integrations: Plug, audit: FileClock, docs: KeyRound, org: Globe2, profile: Shield, notifications: Bell, database: Database, server: Server, lock: Lock }

export function ProductPage({
  title,
  description,
  type = 'analytics'
}: {
  title: string
  description: string
  type?: keyof typeof iconMap
}) {
  if (type === 'integrations') return <IntegrationsPage title={title} description={description} />
  const Icon = iconMap[type]
  const rows = ['Workspace updated', 'New API key rotated', 'Invoice paid', 'Webhook delivered']

  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Platform" title={title} description={description} />
      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        <StatCard icon={Icon} label="Health score" value="98%" trend="+4.2%" />
        <StatCard icon={Users} label="Active seats" value="128" trend="+12" tone="emerald" />
        <StatCard icon={Activity} label="Events processed" value="2.4M" trend="Live" tone="amber" />
        <StatCard icon={Shield} label="Security checks" value="All clear" trend="0 risks" tone="emerald" />
      </div>
      <div className="grid gap-4 lg:grid-cols-[1fr_22rem]">
        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
          <div className="mb-5 flex items-center justify-between">
            <div>
              <h2 className="font-semibold text-slate-950 dark:text-white">Operational workflow</h2>
              <p className="text-sm text-slate-500 dark:text-slate-400">A production-ready surface for this SaaS module.</p>
            </div>
            <button className="rounded-xl bg-indigo-500 px-4 py-2 text-sm font-semibold text-white">New action</button>
          </div>
          <div className="grid gap-3 md:grid-cols-2">
            {['General', 'Branding', 'Email', 'Webhooks', 'Team access', 'Danger zone'].map((item) => (
              <div key={item} className="rounded-2xl border border-slate-200 bg-slate-50 p-4 dark:border-white/10 dark:bg-white/5">
                <p className="font-medium">{item}</p>
                <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">Configure policies, permissions, and automation defaults.</p>
              </div>
            ))}
          </div>
        </section>
        <aside className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
          <h2 className="font-semibold">Recent activity</h2>
          <div className="mt-5 space-y-4">
            {rows.map((row) => (
              <div key={row} className="flex gap-3">
                <div className="mt-1 h-2 w-2 rounded-full bg-emerald-500" />
                <div>
                  <p className="text-sm font-medium">{row}</p>
                  <p className="text-xs text-slate-500">A few moments ago</p>
                </div>
              </div>
            ))}
          </div>
        </aside>
      </div>
    </div>
  )
}

function IntegrationsPage({ title, description }: { title: string; description: string }) {
  const client = useQueryClient()
  const endpoints = useQuery({ queryKey: ['webhooks'], queryFn: webhookApi.list })
  const deliveries = useQuery({ queryKey: ['webhook-deliveries'], queryFn: webhookApi.deliveries })
  const audit = useQuery({ queryKey: ['integration-audit'], queryFn: () => auditLogApi.list({ page: 0, size: 8, sort: 'createdAt,desc' }) })
  const [formOpen, setFormOpen] = useState(false)
  const [editing, setEditing] = useState<WebhookEndpoint | null>(null)
  const [name, setName] = useState('')
  const [url, setUrl] = useState('')
  const [events, setEvents] = useState<WebhookEventType[]>(['ticket.created', 'ticket.updated'])
  const [newSecret, setNewSecret] = useState('')
  const invalidate = () => { void client.invalidateQueries({ queryKey: ['webhooks'] }); void client.invalidateQueries({ queryKey: ['webhook-deliveries'] }) }
  const save = useMutation({
    mutationFn: async () => {
      if (editing) { await webhookApi.update(editing.id, { name, url, eventTypes: events, enabled: true }); return { secret: '' } }
      return webhookApi.create({ name, url, eventTypes: events, enabled: true })
    },
    onSuccess: (result) => { setNewSecret(result.secret); toast.success(editing ? 'Webhook updated' : 'Webhook created'); setFormOpen(false); invalidate() },
    onError: () => toast.error('Could not save webhook endpoint')
  })
  const remove = useMutation({ mutationFn: webhookApi.remove, onSuccess: () => { toast.success('Webhook deleted'); invalidate() }, onError: () => toast.error('Could not delete webhook') })
  const sendTest = useMutation({ mutationFn: webhookApi.test, onSuccess: () => { toast.success('Test event queued'); invalidate() }, onError: () => toast.error('Could not send test event') })
  const openForm = (endpoint?: WebhookEndpoint) => { setEditing(endpoint ?? null); setName(endpoint?.name ?? ''); setUrl(endpoint?.url ?? ''); setEvents(endpoint?.eventTypes ?? ['ticket.created', 'ticket.updated']); setFormOpen(true) }

  return <div className="space-y-6">
    <PageHeader eyebrow="Platform" title={title} description={description} actions={<button onClick={() => openForm()} className="inline-flex items-center gap-2 rounded-xl bg-indigo-500 px-4 py-2 text-sm font-semibold text-white"><Plus size={16} /> Add webhook</button>} />
    {newSecret && <div className="rounded-2xl border border-amber-300 bg-amber-50 p-4 text-sm text-amber-950">Copy this signing secret now. It will not be shown again.<code className="ml-2 break-all">{newSecret}</code><button className="ml-3 underline" onClick={() => setNewSecret('')}>Dismiss</button></div>}
    <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-white/10 dark:bg-zinc-900"><h2 className="mb-4 font-semibold">Outbound webhooks</h2>
      {endpoints.isLoading && <SkeletonPanel rows={2} />}{endpoints.isError && <ErrorState onRetry={() => endpoints.refetch()} />}
      {endpoints.data && endpoints.data.length === 0 && <EmptyState title="No data yet" description="Create a webhook endpoint to receive ticket and invoice events." action={<button onClick={() => openForm()} className="rounded-xl bg-indigo-500 px-4 py-2 text-sm font-semibold text-white">Create first webhook</button>} />}
      {!!endpoints.data?.length && <div className="space-y-3">{endpoints.data.map((endpoint) => <div key={endpoint.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 p-4 dark:border-white/10"><div className="min-w-0"><p className="font-medium">{endpoint.name}</p><p className="truncate text-sm text-slate-500">{endpoint.url}</p><p className="mt-1 text-xs text-slate-400">{endpoint.eventTypes.join(', ')}</p></div><div className="flex gap-2"><button onClick={() => sendTest.mutate(endpoint.id)} className="rounded-lg border px-3 py-2 text-xs dark:border-white/10"><Send size={14} className="inline" /> Test</button><button onClick={() => openForm(endpoint)} className="rounded-lg border px-3 py-2 text-xs dark:border-white/10"><Pencil size={14} /></button><button onClick={() => remove.mutate(endpoint.id)} className="rounded-lg border px-3 py-2 text-xs text-red-600 dark:border-white/10"><Trash2 size={14} /></button></div></div>)}</div>}
    </section>
    <section className="overflow-x-auto rounded-2xl border border-slate-200 bg-white p-5 dark:border-white/10 dark:bg-zinc-900"><h2 className="mb-4 font-semibold">Delivery log</h2>{deliveries.isLoading && <SkeletonPanel rows={2} />}{deliveries.isError && <ErrorState onRetry={() => deliveries.refetch()} />}{deliveries.data && deliveries.data.length === 0 && <p className="py-5 text-sm text-slate-500">No data yet. Send a test event or wait for a ticket or invoice event.</p>}{!!deliveries.data?.length && <table className="w-full min-w-[650px] text-left text-sm"><thead><tr className="text-xs uppercase text-slate-400"><th className="py-2">Event</th><th>Status</th><th>HTTP</th><th>Response</th><th>Attempts</th><th>Time</th></tr></thead><tbody>{deliveries.data.map((row) => <tr key={row.id} className="border-t border-slate-100 dark:border-white/10"><td className="py-3">{row.eventType}</td><td>{row.status}</td><td>{row.statusCode ?? '—'}</td><td>{row.responseTimeMs == null ? '—' : `${row.responseTimeMs} ms`}</td><td>{row.attemptCount}</td><td>{new Date(row.createdAt).toLocaleString()}</td></tr>)}</tbody></table>}</section>
    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">{['Slack', 'Email', 'CRM', 'Other connectors'].map((label) => <div key={label} aria-disabled="true" className="rounded-2xl border border-dashed border-slate-300 p-4 opacity-60 dark:border-white/15"><p className="font-medium">{label}</p><p className="mt-1 text-xs font-semibold uppercase text-slate-500">Coming soon · disabled</p></div>)}</div>
    <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-white/10 dark:bg-zinc-900"><h2 className="mb-4 font-semibold">Recent workspace activity</h2>{audit.isLoading && <SkeletonPanel rows={2} />}{audit.isError && <ErrorState onRetry={() => audit.refetch()} />}{audit.data?.content.length === 0 && <p className="text-sm text-slate-500">No data yet. Workspace audit events will appear here.</p>}{audit.data?.content.map((entry) => <div key={entry.id} className="border-t border-slate-100 py-3 first:border-0 dark:border-white/10"><p className="text-sm font-medium">{entry.action}</p><p className="text-xs text-slate-500">{entry.actorEmail ?? 'System'} · {new Date(entry.createdAt).toLocaleString()}</p></div>)}</section>
    {formOpen && <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4"><form onSubmit={(event) => { event.preventDefault(); save.mutate() }} className="w-full max-w-lg space-y-4 rounded-2xl bg-white p-6 dark:bg-zinc-900"><h2 className="text-lg font-semibold">{editing ? 'Edit webhook' : 'New webhook'}</h2><label className="block text-sm">Name<input required value={name} onChange={(event) => setName(event.target.value)} className="mt-1 w-full rounded-lg border p-2 text-slate-900" /></label><label className="block text-sm">Endpoint URL<input required type="url" value={url} onChange={(event) => setUrl(event.target.value)} className="mt-1 w-full rounded-lg border p-2 text-slate-900" /></label><fieldset className="space-y-2 text-sm"><legend>Events</legend>{(['ticket.created', 'ticket.updated', 'invoice.paid'] as WebhookEventType[]).map((value) => <label key={value} className="mr-4 inline-flex items-center gap-2"><input type="checkbox" checked={events.includes(value)} onChange={(event) => setEvents((current) => event.target.checked ? [...current, value] : current.filter((item) => item !== value))} />{value}</label>)}</fieldset><div className="flex justify-end gap-2"><button type="button" onClick={() => setFormOpen(false)} className="rounded-lg border px-3 py-2">Cancel</button><button disabled={save.isPending || !events.length} className="rounded-lg bg-indigo-500 px-4 py-2 text-white">Save endpoint</button></div></form></div>}
  </div>
}

export function ErrorPage({ code = '404' }: { code?: '404' | '500' }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-[#F8FAFC] px-4 text-center dark:bg-[#09090B]">
      <div className="max-w-md">
        <p className="text-sm font-semibold text-indigo-500">{code}</p>
        <h1 className="mt-3 text-4xl font-semibold text-slate-950 dark:text-white">{code === '404' ? 'Page not found' : 'Server error'}</h1>
        <p className="mt-4 text-slate-500 dark:text-slate-400">{code === '404' ? 'This page is not part of the workspace.' : 'The app ran into an unexpected state.'}</p>
        <a href="/" className="mt-8 inline-flex rounded-2xl bg-indigo-500 px-5 py-3 text-sm font-semibold text-white">Return home</a>
      </div>
    </div>
  )
}
