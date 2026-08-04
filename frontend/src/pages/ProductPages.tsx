import { Activity, Bell, CreditCard, Database, FileClock, Globe2, KeyRound, Lock, Plug, Server, Settings, Shield, Users } from 'lucide-react'
import { PageHeader, StatCard } from '@/components/common'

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
