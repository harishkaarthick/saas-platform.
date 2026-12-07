import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bar, BarChart, CartesianGrid, Cell, Line, LineChart, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { Check, Columns, Download, Lock, MailPlus, MoreHorizontal, RefreshCcw, Search, Shield, Trash2, UserPlus, Users, X } from 'lucide-react'
import { EmptyState, ErrorState, PageHeader, SkeletonPanel, StatCard } from '@/components/common'
import { AdminUser, UserRole, UserStatus, adminUserApi } from '@/lib/api'

const roles: UserRole[] = ['SUPER_ADMIN', 'SECURITY_ADMIN', 'OWNER', 'ADMIN', 'AGENT', 'USER']
const statuses: UserStatus[] = ['ACTIVE', 'INACTIVE', 'SUSPENDED', 'LOCKED', 'PENDING_INVITATION', 'DELETED']
const colors = ['rgb(var(--sky))', '#059669', '#D97706', '#DC2626', 'rgb(var(--primary))', '#0891B2']

export default function UserManagementPage() {
  const queryClient = useQueryClient()
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [role, setRole] = useState('')
  const [status, setStatus] = useState('')
  const [emailVerified, setEmailVerified] = useState('')
  const [mfaEnabled, setMfaEnabled] = useState('')
  const [organization, setOrganization] = useState('')
  const [sort, setSort] = useState('createdAt,desc')
  const [selected, setSelected] = useState<string[]>([])
  const [activeUser, setActiveUser] = useState<AdminUser | null>(null)
  const [visibleColumns, setVisibleColumns] = useState(['name', 'email', 'role', 'status', 'workspace', 'lastLoginAt', 'createdAt', 'emailVerified', 'mfaEnabled'])

  const params = useMemo(
    () => ({
      page,
      size: 10,
      sort,
      search: search || undefined,
      role: role || undefined,
      status: status || undefined,
      emailVerified: emailVerified ? emailVerified === 'true' : undefined,
      mfaEnabled: mfaEnabled ? mfaEnabled === 'true' : undefined,
      organization: organization || undefined
    }),
    [emailVerified, mfaEnabled, organization, page, role, search, sort, status]
  )

  const users = useQuery({ queryKey: ['admin-users', params], queryFn: () => adminUserApi.list(params) })
  const dashboard = useQuery({ queryKey: ['admin-users-dashboard'], queryFn: adminUserApi.dashboard })
  const permissions = useQuery({ queryKey: ['admin-user-permissions'], queryFn: adminUserApi.permissions })

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['admin-users'] })
    queryClient.invalidateQueries({ queryKey: ['admin-users-dashboard'] })
  }

  const statusMutation = useMutation({ mutationFn: ({ id, next }: { id: string; next: UserStatus }) => adminUserApi.status(id, next), onSuccess: refresh })
  const roleMutation = useMutation({ mutationFn: ({ id, next }: { id: string; next: UserRole }) => adminUserApi.role(id, next), onSuccess: refresh })
  const deleteMutation = useMutation({ mutationFn: (id: string) => adminUserApi.remove(id), onSuccess: refresh })
  const bulkMutation = useMutation({ mutationFn: (payload: { action: string; userIds: string[]; role?: UserRole }) => adminUserApi.bulk(payload), onSuccess: () => { setSelected([]); refresh() } })

  const rows = users.data?.content ?? []
  const totalPages = users.data?.totalPages ?? 1

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Identity"
        title="User Management"
        description="Enterprise workspace identity, access, account lifecycle, sessions, and audit context."
        actions={
          <>
            <button onClick={() => adminUserApi.export({ ...params, format: 'csv' })} className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm font-medium dark:border-white/10 dark:bg-zinc-900">
              <Download size={15} /> CSV
            </button>
            <button className="inline-flex items-center gap-2 rounded-xl bg-slate-950 px-3 py-2 text-sm font-medium text-white dark:bg-white dark:text-slate-950">
              <UserPlus size={15} /> Create User
            </button>
          </>
        }
      />

      {dashboard.isLoading ? <SkeletonPanel rows={4} /> : dashboard.isError ? <ErrorState onRetry={() => dashboard.refetch()} /> : (
        <>
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-5">
            <StatCard icon={Users} label="Total Users" value={String(dashboard.data?.totalUsers ?? 0)} trend="All accounts" />
            <StatCard icon={Check} label="Active Users" value={String(dashboard.data?.activeUsers ?? 0)} trend="Enabled" tone="emerald" />
            <StatCard icon={Lock} label="Suspended Users" value={String(dashboard.data?.suspendedUsers ?? 0)} trend="Restricted" tone="rose" />
            <StatCard icon={MailPlus} label="Pending Invitations" value={String(dashboard.data?.pendingInvitations ?? 0)} trend="Awaiting" tone="amber" />
            <StatCard icon={Shield} label="Security Admins" value={String(dashboard.data?.securityAdmins ?? 0)} trend="Privileged" />
          </div>
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-5">
            <MiniKpi label="Administrators" value={dashboard.data?.administrators} />
            <MiniKpi label="Agents" value={dashboard.data?.agents} />
            <MiniKpi label="Owners" value={dashboard.data?.owners} />
            <MiniKpi label="Added This Month" value={dashboard.data?.usersAddedThisMonth} />
            <MiniKpi label="Recently Active" value={dashboard.data?.recentlyActiveUsers} />
          </div>
          <div className="grid gap-4 xl:grid-cols-3">
            <ChartPanel title="User Growth" className="xl:col-span-2">
              <ResponsiveContainer width="100%" height={250}><LineChart data={dashboard.data?.userGrowth}><CartesianGrid strokeDasharray="3 3" opacity={0.12} /><XAxis dataKey="label" tick={{ fontSize: 11 }} /><YAxis tick={{ fontSize: 11 }} /><Tooltip /><Line dataKey="value" stroke="rgb(var(--sky))" strokeWidth={3} dot={false} /></LineChart></ResponsiveContainer>
            </ChartPanel>
            <ChartPanel title="Users by Role">
              <ResponsiveContainer width="100%" height={250}><PieChart><Pie data={dashboard.data?.usersByRole} dataKey="value" innerRadius={55} outerRadius={88}>{dashboard.data?.usersByRole.map((entry, i) => <Cell key={entry.label} fill={colors[i % colors.length]} />)}</Pie><Tooltip /></PieChart></ResponsiveContainer>
            </ChartPanel>
            <ChartPanel title="Active vs Inactive">
              <ResponsiveContainer width="100%" height={220}><BarChart data={dashboard.data?.activeVsInactive}><XAxis dataKey="label" tick={{ fontSize: 11 }} /><YAxis tick={{ fontSize: 11 }} /><Tooltip /><Bar dataKey="value" fill="#059669" radius={[6, 6, 0, 0]} /></BarChart></ResponsiveContainer>
            </ChartPanel>
            <ChartPanel title="Login Activity">
              <ResponsiveContainer width="100%" height={220}><LineChart data={dashboard.data?.loginActivity}><XAxis dataKey="label" tick={{ fontSize: 11 }} /><YAxis tick={{ fontSize: 11 }} /><Tooltip /><Line dataKey="value" stroke="#D97706" strokeWidth={3} dot={false} /></LineChart></ResponsiveContainer>
            </ChartPanel>
            <ChartPanel title="Monthly Registrations">
              <ResponsiveContainer width="100%" height={220}><BarChart data={dashboard.data?.monthlyRegistrations}><XAxis dataKey="label" tick={{ fontSize: 11 }} /><YAxis tick={{ fontSize: 11 }} /><Tooltip /><Bar dataKey="value" fill="rgb(var(--primary))" radius={[6, 6, 0, 0]} /></BarChart></ResponsiveContainer>
            </ChartPanel>
          </div>
        </>
      )}

      <section className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm dark:border-white/10 dark:bg-zinc-900">
        <FilterPanel
          search={search}
          setSearch={(value) => { setSearch(value); setPage(0) }}
          role={role}
          setRole={setRole}
          status={status}
          setStatus={setStatus}
          emailVerified={emailVerified}
          setEmailVerified={setEmailVerified}
          mfaEnabled={mfaEnabled}
          setMfaEnabled={setMfaEnabled}
          organization={organization}
          setOrganization={setOrganization}
          reset={() => { setSearch(''); setRole(''); setStatus(''); setEmailVerified(''); setMfaEnabled(''); setOrganization(''); setPage(0) }}
        />
        {selected.length > 0 && <BulkToolbar count={selected.length} onAction={(action, nextRole) => bulkMutation.mutate({ action, userIds: selected, role: nextRole })} />}
        {users.isLoading ? <SkeletonPanel rows={8} /> : users.isError ? <ErrorState onRetry={() => users.refetch()} /> : rows.length === 0 ? <EmptyState title="No users found" description="Adjust search or filters to find matching accounts." /> : (
          <UserTable
            users={rows}
            selected={selected}
            setSelected={setSelected}
            visibleColumns={visibleColumns}
            setVisibleColumns={setVisibleColumns}
            sort={sort}
            setSort={setSort}
            onOpen={setActiveUser}
            onStatus={(id, next) => statusMutation.mutate({ id, next })}
            onRole={(id, next) => roleMutation.mutate({ id, next })}
            onDelete={(id) => deleteMutation.mutate(id)}
          />
        )}
        <div className="mt-4 flex items-center justify-between text-sm text-slate-500">
          <span>{users.data?.totalElements?.toLocaleString() ?? 0} users</span>
          <div className="flex gap-2">
            <button disabled={page === 0} onClick={() => setPage((p) => Math.max(0, p - 1))} className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40 dark:border-white/10">Prev</button>
            <span className="px-2 py-1">Page {page + 1} of {Math.max(1, totalPages)}</span>
            <button disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)} className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40 dark:border-white/10">Next</button>
          </div>
        </div>
      </section>

      {activeUser && <UserDrawer user={activeUser} onClose={() => setActiveUser(null)} permissions={permissions.data ?? []} />}
    </div>
  )
}

function FilterPanel(props: {
  search: string; setSearch: (v: string) => void; role: string; setRole: (v: string) => void; status: string; setStatus: (v: string) => void
  emailVerified: string; setEmailVerified: (v: string) => void; mfaEnabled: string; setMfaEnabled: (v: string) => void
  organization: string; setOrganization: (v: string) => void; reset: () => void
}) {
  return (
    <div className="mb-4 grid gap-2 lg:grid-cols-[minmax(220px,1.5fr)_repeat(5,minmax(140px,1fr))_auto]">
      <div className="relative"><Search size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" /><input value={props.search} onChange={(e) => props.setSearch(e.target.value)} placeholder="Search name, email, username, phone, organization, workspace" className="w-full rounded-xl border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm dark:border-white/10 dark:bg-zinc-950" /></div>
      <Select value={props.role} onChange={props.setRole} options={roles} placeholder="All roles" />
      <Select value={props.status} onChange={props.setStatus} options={statuses} placeholder="All statuses" />
      <Select value={props.emailVerified} onChange={props.setEmailVerified} options={['true', 'false']} placeholder="Email verified" />
      <Select value={props.mfaEnabled} onChange={props.setMfaEnabled} options={['true', 'false']} placeholder="MFA enabled" />
      <input value={props.organization} onChange={(e) => props.setOrganization(e.target.value)} placeholder="Organization" className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-950" />
      <button onClick={props.reset} className="inline-flex items-center justify-center gap-2 rounded-xl border border-slate-200 px-3 py-2 text-sm dark:border-white/10"><RefreshCcw size={14} /> Reset</button>
    </div>
  )
}

function UserTable({ users, selected, setSelected, visibleColumns, setVisibleColumns, sort, setSort, onOpen, onStatus, onRole, onDelete }: {
  users: AdminUser[]; selected: string[]; setSelected: (ids: string[]) => void; visibleColumns: string[]; setVisibleColumns: (ids: string[]) => void; sort: string; setSort: (sort: string) => void
  onOpen: (user: AdminUser) => void; onStatus: (id: string, status: UserStatus) => void; onRole: (id: string, role: UserRole) => void; onDelete: (id: string) => void
}) {
  const columns = [
    ['name', 'Full Name'], ['email', 'Email'], ['role', 'Role'], ['status', 'Status'], ['workspace', 'Workspace'], ['lastLoginAt', 'Last Login'], ['createdAt', 'Created Date'], ['emailVerified', 'Email Verified'], ['mfaEnabled', 'MFA Enabled']
  ]
  const toggleAll = () => setSelected(selected.length === users.length ? [] : users.map((user) => user.id))
  return (
    <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-white/10">
      <div className="flex items-center justify-between border-b border-slate-200 bg-slate-50 px-4 py-2 dark:border-white/10 dark:bg-white/5">
        <button onClick={() => setSort(sort === 'createdAt,desc' ? 'createdAt,asc' : 'createdAt,desc')} className="text-sm font-medium">Sort created {sort.endsWith('desc') ? 'desc' : 'asc'}</button>
        <div className="group relative">
          <button className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-sm dark:border-white/10 dark:bg-zinc-950"><Columns size={14} /> Columns</button>
          <div className="absolute right-0 z-20 hidden w-52 rounded-xl border border-slate-200 bg-white p-2 shadow-lg group-hover:block dark:border-white/10 dark:bg-zinc-950">
            {columns.map(([key, label]) => <label key={key} className="flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm"><input type="checkbox" checked={visibleColumns.includes(key)} onChange={() => setVisibleColumns(visibleColumns.includes(key) ? visibleColumns.filter((id) => id !== key) : [...visibleColumns, key])} />{label}</label>)}
          </div>
        </div>
      </div>
      <table className="w-full min-w-[1380px] table-fixed text-left text-sm">
        <colgroup>
          <col className="w-10" />
          <col className="w-16" />
          {visibleColumns.includes('name') && <col className="w-44" />}
          {visibleColumns.includes('email') && <col className="w-64" />}
          {visibleColumns.includes('role') && <col className="w-28" />}
          {visibleColumns.includes('status') && <col className="w-32" />}
          {visibleColumns.includes('workspace') && <col className="w-28" />}
          {visibleColumns.includes('lastLoginAt') && <col className="w-36" />}
          {visibleColumns.includes('createdAt') && <col className="w-40" />}
          {visibleColumns.includes('emailVerified') && <col className="w-32" />}
          {visibleColumns.includes('mfaEnabled') && <col className="w-28" />}
          <col className="w-48" />
        </colgroup>
        <thead className="sticky top-0 bg-white text-xs uppercase text-slate-500 dark:bg-zinc-900 dark:text-slate-400">
          <tr><th className="px-3 py-3"><input type="checkbox" checked={selected.length === users.length} onChange={toggleAll} /></th><th className="px-3">Avatar</th>{columns.filter(([key]) => visibleColumns.includes(key)).map(([key, label]) => <th key={key} className="px-3 py-3">{label}</th>)}<th className="px-3">Actions</th></tr>
        </thead>
        <tbody className="divide-y divide-slate-100 dark:divide-white/10">
          {users.map((user) => (
            <tr key={user.id} className="hover:bg-slate-50 dark:hover:bg-white/5">
              <td className="px-3 py-3"><input type="checkbox" checked={selected.includes(user.id)} onChange={() => setSelected(selected.includes(user.id) ? selected.filter((id) => id !== user.id) : [...selected, user.id])} /></td>
              <td className="px-3"><Avatar user={user} /></td>
              {visibleColumns.includes('name') && <td onClick={() => onOpen(user)} className="cursor-pointer px-3 font-medium"><span className="block truncate" title={user.fullName}>{user.fullName}</span></td>}
              {visibleColumns.includes('email') && <td className="px-3 text-slate-500"><span className="block truncate" title={user.email}>{user.email}</span></td>}
              {visibleColumns.includes('role') && <td className="px-3"><RoleBadge role={user.role} /></td>}
              {visibleColumns.includes('status') && <td className="px-3"><StatusBadge status={user.status} /></td>}
              {visibleColumns.includes('workspace') && <td className="px-3"><span className="block truncate" title={user.tenantId}>{user.tenantId}</span></td>}
              {visibleColumns.includes('lastLoginAt') && <td className="px-3 whitespace-nowrap text-slate-600 dark:text-slate-300">{date(user.lastLoginAt)}</td>}
              {visibleColumns.includes('createdAt') && <td className="px-3 whitespace-nowrap text-slate-600 dark:text-slate-300">{date(user.createdAt)}</td>}
              {visibleColumns.includes('emailVerified') && <td className="px-3"><BooleanBadge value={user.emailVerified} /></td>}
              {visibleColumns.includes('mfaEnabled') && <td className="px-3"><BooleanBadge value={user.mfaEnabled} /></td>}
              <td className="px-3"><ActionMenu user={user} onStatus={onStatus} onRole={onRole} onOpen={onOpen} onDelete={onDelete} /></td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function UserDrawer({ user, onClose, permissions }: { user: AdminUser; onClose: () => void; permissions: { role: UserRole; permissions: string[]; description: string }[] }) {
  const activity = useQuery({ queryKey: ['admin-user-activity', user.id], queryFn: () => adminUserApi.activity(user.id) })
  const sessions = useQuery({ queryKey: ['admin-user-sessions', user.id], queryFn: () => adminUserApi.sessions(user.id) })
  return (
    <div className="fixed inset-0 z-50">
      <button aria-label="Close user details" className="absolute inset-0 bg-slate-950/40" onClick={onClose} />
      <aside className="absolute right-0 top-0 h-full w-full max-w-2xl overflow-y-auto bg-white p-6 shadow-2xl dark:bg-zinc-950">
        <div className="flex items-start justify-between"><div className="flex items-center gap-3"><Avatar user={user} /><div><h2 className="text-xl font-semibold">{user.fullName}</h2><p className="text-sm text-slate-500">{user.email}</p></div></div><button onClick={onClose} className="rounded-xl p-2 hover:bg-slate-100 dark:hover:bg-white/10"><X size={18} /></button></div>
        <div className="mt-5 flex flex-wrap gap-2"><RoleBadge role={user.role} /><StatusBadge status={user.status} /><Pill>{user.emailVerified ? 'Email verified' : 'Email unverified'}</Pill><Pill>{user.mfaEnabled ? 'MFA enabled' : 'MFA disabled'}</Pill></div>
        <DrawerSection title="General Information"><Info label="Username" value={user.username} /><Info label="Phone" value={user.phone} /><Info label="Organization" value={user.organization} /><Info label="Workspace" value={user.tenantId} /><Info label="Timezone" value={user.timezone} /><Info label="Language" value={user.language} /><Info label="Theme" value={user.theme} /></DrawerSection>
        <DrawerSection title="Permissions"><p className="text-sm text-slate-500">{permissions.find((item) => item.role === user.role)?.description ?? 'Role summary unavailable'}</p><div className="mt-2 flex flex-wrap gap-2">{permissions.find((item) => item.role === user.role)?.permissions.map((permission) => <Pill key={permission}>{permission}</Pill>)}</div></DrawerSection>
        <DrawerSection title="Security"><Info label="Last login" value={date(user.lastLoginAt)} /><Info label="Locked at" value={date(user.lockedAt)} /><Info label="Suspended at" value={date(user.suspendedAt)} /><Info label="Recovery codes" value="Managed by MFA provider" /><Info label="Connected accounts" value="Available through profile integrations" /></DrawerSection>
        <DrawerSection title="Sessions & Devices">{sessions.isLoading ? <SkeletonPanel rows={3} /> : sessions.data?.length ? sessions.data.map((session) => <div key={session.id} className="mb-2 rounded-xl bg-slate-50 p-3 text-sm dark:bg-white/5">{session.browser} on {session.operatingSystem} · {session.ipAddress} · {date(session.timestamp)}</div>) : <p className="text-sm text-slate-500">No session records found.</p>}</DrawerSection>
        <DrawerSection title="Activity Timeline & Audit Logs">{activity.isLoading ? <SkeletonPanel rows={3} /> : activity.data?.length ? activity.data.map((item) => <div key={`${item.action}-${item.createdAt}`} className="mb-2 rounded-xl bg-slate-50 p-3 text-sm dark:bg-white/5"><span className="font-medium">{item.action}</span><p className="text-slate-500">{item.actorName ?? item.actorEmail ?? 'System'} · {date(item.createdAt)} · {item.ipAddress ?? 'No IP'}</p></div>) : <p className="text-sm text-slate-500">No audit activity found.</p>}</DrawerSection>
        <DrawerSection title="API Keys, Subscription, Workspace Membership"><Info label="API Keys" value="Managed in API Keys" /><Info label="Subscription" value="Workspace billing scope" /><Info label="Workspace Membership" value={user.tenantId} /></DrawerSection>
      </aside>
    </div>
  )
}

function BulkToolbar({ count, onAction }: { count: number; onAction: (action: string, role?: UserRole) => void }) {
  return <div className="mb-4 flex flex-wrap items-center gap-2 rounded-xl bg-slate-950 p-3 text-sm text-white dark:bg-white dark:text-slate-950"><span className="mr-auto font-medium">{count} selected</span><button onClick={() => onAction('ACTIVATE')}>Activate</button><button onClick={() => onAction('SUSPEND')}>Suspend</button><button onClick={() => onAction('RESET_PASSWORD')}>Reset Password</button><button onClick={() => onAction('ASSIGN_ROLE', 'AGENT')}>Assign Agent</button><button onClick={() => onAction('INVITE')}>Invite</button><button onClick={() => onAction('DELETE')} className="text-red-300 dark:text-red-600">Delete</button></div>
}

function ActionMenu({ user, onStatus, onRole, onOpen, onDelete }: { user: AdminUser; onStatus: (id: string, status: UserStatus) => void; onRole: (id: string, role: UserRole) => void; onOpen: (user: AdminUser) => void; onDelete: (id: string) => void }) {
  return <div className="flex items-center gap-1"><button title="Details" onClick={() => onOpen(user)} className="rounded-lg p-1.5 hover:bg-slate-100 dark:hover:bg-white/10"><MoreHorizontal size={15} /></button><button title="Activate" onClick={() => onStatus(user.id, 'ACTIVE')} className="rounded-lg p-1.5 hover:bg-slate-100 dark:hover:bg-white/10"><Check size={15} /></button><button title="Lock" onClick={() => onStatus(user.id, 'LOCKED')} className="rounded-lg p-1.5 hover:bg-slate-100 dark:hover:bg-white/10"><Lock size={15} /></button><button title="Delete" onClick={() => onDelete(user.id)} className="rounded-lg p-1.5 text-red-500 hover:bg-red-50 dark:hover:bg-red-500/10"><Trash2 size={15} /></button><select value={user.role} onChange={(e) => onRole(user.id, e.target.value as UserRole)} className="min-w-24 rounded-lg border border-slate-200 bg-white px-1 text-xs dark:border-white/10 dark:bg-zinc-950">{roles.map((role) => <option key={role}>{role}</option>)}</select></div>
}

function MiniKpi({ label, value = 0 }: { label: string; value?: number }) {
  return <div className="rounded-2xl border border-slate-200 bg-white p-4 dark:border-white/10 dark:bg-zinc-900"><p className="text-xs uppercase tracking-wide text-slate-500">{label}</p><p className="mt-2 text-2xl font-semibold">{value}</p></div>
}

function ChartPanel({ title, children, className = '' }: { title: string; children: React.ReactNode; className?: string }) {
  return <section className={`rounded-2xl border border-slate-200 bg-white p-5 dark:border-white/10 dark:bg-zinc-900 ${className}`}><h2 className="mb-4 font-semibold">{title}</h2>{children}</section>
}

function Select({ value, onChange, options, placeholder }: { value: string; onChange: (v: string) => void; options: string[]; placeholder: string }) {
  return <select value={value} onChange={(e) => onChange(e.target.value)} className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-950"><option value="">{placeholder}</option>{options.map((option) => <option key={option} value={option}>{option}</option>)}</select>
}

function Avatar({ user }: { user: AdminUser }) {
  return user.avatarUrl ? <img src={user.avatarUrl} alt="" className="h-9 w-9 rounded-xl object-cover" /> : <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-slate-900 text-xs font-semibold text-white dark:bg-white dark:text-slate-950">{user.fullName.slice(0, 2).toUpperCase()}</div>
}

function RoleBadge({ role }: { role: UserRole }) { return <span className="rounded-full bg-blue-500/10 px-2 py-1 text-xs font-medium text-blue-600 dark:text-blue-300">{role}</span> }
function StatusBadge({ status }: { status: UserStatus }) {
  const tone = status === 'ACTIVE' ? 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-300' : status === 'SUSPENDED' || status === 'DELETED' ? 'bg-red-500/10 text-red-600 dark:text-red-300' : 'bg-amber-500/10 text-amber-600 dark:text-amber-300'
  return <span className={`rounded-full px-2 py-1 text-xs font-medium ${tone}`}>{status}</span>
}
function BooleanBadge({ value }: { value: boolean }) {
  return <span className={`inline-flex min-w-14 justify-center rounded-full px-2 py-1 text-xs font-medium ${value ? 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-300' : 'bg-slate-100 text-slate-600 dark:bg-white/10 dark:text-slate-300'}`}>{value ? 'Yes' : 'No'}</span>
}
function Pill({ children }: { children: React.ReactNode }) { return <span className="rounded-full bg-slate-100 px-2.5 py-1 text-xs text-slate-600 dark:bg-white/10 dark:text-slate-300">{children}</span> }
function DrawerSection({ title, children }: { title: string; children: React.ReactNode }) { return <section className="mt-6 border-t border-slate-200 pt-5 dark:border-white/10"><h3 className="mb-3 font-semibold">{title}</h3><div className="grid gap-3 sm:grid-cols-2">{children}</div></section> }
function Info({ label, value }: { label: string; value?: string | null }) { return <div><p className="text-xs uppercase tracking-wide text-slate-400">{label}</p><p className="mt-1 text-sm">{value || 'Not set'}</p></div> }
function date(value?: string | null) { return value ? new Date(value).toLocaleString() : 'Never' }
