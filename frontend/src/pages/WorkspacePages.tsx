import {
  Activity, ArrowUpRight, Bell, Building2, CheckCircle2, Copy, CreditCard, Download, Globe2, KeyRound,
  Lock, Palette, RefreshCcw, Search, Settings, ShieldCheck, Smartphone, Trash2, Upload, UserPlus, Users, Webhook, LucideIcon
} from 'lucide-react'
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { EmptyState, ErrorState, PageHeader, SkeletonPanel, StatCard } from '@/components/common'
import { auditLogApi, billingApi, organizationApi, profileApi, workspaceSettingsApi } from '@/lib/api'
import type { InvoiceResponse, PaymentMethodResponse, SubscriptionResponse } from '@/lib/api'

// Stripe Price ID for the plan this "Upgrade plan" button offers. Replace with
// a real Price ID from the Stripe Dashboard (Products -> Pricing) before going
// live; this is intentionally not hardcoded to a paid product id.
const GROWTH_PLAN_PRICE_ID = import.meta.env.VITE_STRIPE_GROWTH_PRICE_ID || ''

const USAGE_LABELS: Record<string, string> = {
  API_CALLS: 'API calls',
  STORAGE_BYTES: 'Storage',
  AI_CREDITS: 'AI credits',
  WORKSPACE_USERS: 'Seats',
  PROJECTS: 'Projects',
  UPLOADS: 'Uploads'
}

function formatUsageValue(type: string, quantity: number): string {
  if (type === 'STORAGE_BYTES') {
    const gb = quantity / (1024 * 1024 * 1024)
    return gb >= 1 ? `${gb.toFixed(1)} GB` : `${(quantity / (1024 * 1024)).toFixed(0)} MB`
  }
  return quantity.toLocaleString()
}

function formatMoney(minorUnits: number, currency: string): string {
  return new Intl.NumberFormat(undefined, { style: 'currency', currency: (currency || 'usd').toUpperCase() }).format(minorUnits / 100)
}

function formatBillingDate(iso: string | null): string {
  if (!iso) return '-'
  return new Date(iso).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' })
}

const STATUS_TONE: Record<SubscriptionResponse['status'], 'emerald' | 'amber' | 'rose'> = {
  TRIAL: 'amber',
  ACTIVE: 'emerald',
  PAST_DUE: 'amber',
  UNPAID: 'rose',
  CANCELED: 'rose',
  EXPIRED: 'rose'
}

/** Trial/past-due/cancelled/grace-period warning banner. Renders nothing for a healthy ACTIVE subscription. */
function SubscriptionStatusBanner({ subscription }: { subscription: SubscriptionResponse }) {
  const base = 'rounded-2xl border p-4 text-sm'
  if (subscription.status === 'TRIAL' && subscription.trialEnd) {
    return (
      <div className={`${base} border-amber-200 bg-amber-50 text-amber-900 dark:border-amber-500/20 dark:bg-amber-500/10 dark:text-amber-100`}>
        Your trial ends on <strong>{formatBillingDate(subscription.trialEnd)}</strong>. Add a payment method to keep this workspace active.
      </div>
    )
  }
  if (subscription.status === 'PAST_DUE') {
    return (
      <div className={`${base} border-amber-200 bg-amber-50 text-amber-900 dark:border-amber-500/20 dark:bg-amber-500/10 dark:text-amber-100`}>
        Your last payment failed.{' '}
        {subscription.gracePeriodEnd
          ? <>This workspace will be downgraded to the Free plan on <strong>{formatBillingDate(subscription.gracePeriodEnd)}</strong> unless payment succeeds.</>
          : 'Please update your payment method to avoid service interruption.'}
      </div>
    )
  }
  if (subscription.status === 'UNPAID') {
    return (
      <div className={`${base} border-rose-200 bg-rose-50 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/10 dark:text-rose-100`}>
        Payment is unpaid and premium features are suspended. Update your payment method to restore access.
      </div>
    )
  }
  if (subscription.status === 'CANCELED' && subscription.cancelAtPeriodEnd && subscription.currentPeriodEnd) {
    return (
      <div className={`${base} border-slate-200 bg-slate-50 text-slate-700 dark:border-white/10 dark:bg-white/5 dark:text-slate-200`}>
        Your subscription is scheduled to end on <strong>{formatBillingDate(subscription.currentPeriodEnd)}</strong>. You can resume any time before then.
      </div>
    )
  }
  if (subscription.status === 'CANCELED' || subscription.status === 'EXPIRED') {
    return (
      <div className={`${base} border-rose-200 bg-rose-50 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/10 dark:text-rose-100`}>
        This subscription has ended. Start a new checkout to reactivate premium features.
      </div>
    )
  }
  if (subscription.status === 'ACTIVE' && subscription.cancelAtPeriodEnd && subscription.currentPeriodEnd) {
    return (
      <div className={`${base} border-slate-200 bg-slate-50 text-slate-700 dark:border-white/10 dark:bg-white/5 dark:text-slate-200`}>
        Your subscription will cancel on <strong>{formatBillingDate(subscription.currentPeriodEnd)}</strong>. You can resume any time before then.
      </div>
    )
  }
  return null
}

function Card({ children, className = '' }: { children: React.ReactNode; className?: string }) {
  return <section className={`rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900 ${className}`}>{children}</section>
}

function Badge({ children, tone = 'indigo' }: { children: React.ReactNode; tone?: 'indigo' | 'emerald' | 'amber' | 'red' | 'slate' }) {
  const tones = {
    indigo: 'bg-indigo-500/10 text-indigo-500',
    emerald: 'bg-emerald-500/10 text-emerald-500',
    amber: 'bg-amber-500/10 text-amber-500',
    red: 'bg-red-500/10 text-red-500',
    slate: 'bg-slate-100 text-slate-600 dark:bg-white/10 dark:text-slate-300'
  }
  return <span className={`rounded-full px-2.5 py-1 text-xs font-medium ${tones[tone]}`}>{children}</span>
}

function SearchBar({ placeholder = 'Search', value, onChange }: { placeholder?: string; value?: string; onChange?: (value: string) => void }) {
  return (
    <div className="flex items-center gap-2 rounded-2xl border border-slate-200 bg-white px-3 py-2 text-sm shadow-sm dark:border-white/10 dark:bg-white/5">
      <Search size={16} className="text-slate-400" />
      <input aria-label={placeholder} value={value} onChange={(event) => onChange?.(event.target.value)} placeholder={placeholder} className="w-full bg-transparent outline-none" />
    </div>
  )
}

export function BillingPage() {
  const queryClient = useQueryClient()
  const organization = useQuery({ queryKey: ['organization'], queryFn: organizationApi.get })
  const [invoicePage, setInvoicePage] = useState(0)
  const [invoiceStatus, setInvoiceStatus] = useState('')
  const [invoiceSortBy, setInvoiceSortBy] = useState('createdAt')
  const [invoiceSortDir, setInvoiceSortDir] = useState<'asc' | 'desc'>('desc')

  const subscription = useQuery({ queryKey: ['billing', 'subscription'], queryFn: billingApi.getSubscription, retry: false })
  const usage = useQuery({ queryKey: ['billing', 'usage'], queryFn: billingApi.getUsage })
  const invoices = useQuery({
    queryKey: ['billing', 'invoices', invoicePage, invoiceStatus, invoiceSortBy, invoiceSortDir],
    queryFn: () => billingApi.listInvoices({
      page: invoicePage,
      size: 10,
      status: invoiceStatus || undefined,
      sortBy: invoiceSortBy,
      sortDir: invoiceSortDir
    })
  })
  const paymentMethods = useQuery({ queryKey: ['billing', 'payment-methods'], queryFn: billingApi.listPaymentMethods })

  const invalidateBilling = () => queryClient.invalidateQueries({ queryKey: ['billing'] })

  const upgradeMutation = useMutation({
    mutationFn: () => {
      if (!GROWTH_PLAN_PRICE_ID) {
        throw new Error('Missing VITE_STRIPE_GROWTH_PRICE_ID - set a real Stripe Price ID to enable checkout.')
      }
      const returnBase = window.location.origin + window.location.pathname
      return billingApi.createCheckoutSession({
        priceId: GROWTH_PLAN_PRICE_ID,
        successUrl: `${returnBase}?checkout=success`,
        cancelUrl: `${returnBase}?checkout=cancelled`
      })
    },
    onSuccess: (data) => { window.location.href = data.url },
    onError: (error: unknown) => {
      toast.error(error instanceof Error ? error.message : 'Could not start checkout. Please try again.')
    }
  })

  const portalMutation = useMutation({
    mutationFn: () => billingApi.createPortalSession({ returnUrl: window.location.href }),
    onSuccess: (data) => { window.location.href = data.url },
    onError: () => toast.error('Could not open the billing portal. Please try again.')
  })

  const cancelMutation = useMutation({
    mutationFn: (immediate: boolean) => billingApi.cancelSubscription(immediate),
    onSuccess: () => { toast.success('Subscription cancellation scheduled.'); invalidateBilling() },
    onError: () => toast.error('Could not cancel the subscription. Please try again.')
  })

  const resumeMutation = useMutation({
    mutationFn: () => billingApi.resumeSubscription(),
    onSuccess: () => { toast.success('Subscription resumed.'); invalidateBilling() },
    onError: () => toast.error('Could not resume the subscription. Please try again.')
  })

  const removePaymentMethodMutation = useMutation({
    mutationFn: (id: string) => billingApi.removePaymentMethod(id),
    onSuccess: () => { toast.success('Payment method removed.'); invalidateBilling() },
    onError: () => toast.error('Could not remove the payment method. Please try again.')
  })

  const noSubscription = subscription.isError
  const sub = subscription.data

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Billing"
        title="Billing"
        description="Manage subscription, invoices, payment methods, usage, and plan upgrades."
        actions={
          <div className="flex flex-wrap gap-2">
            {sub?.cancelAtPeriodEnd && (sub.status === 'ACTIVE' || sub.status === 'CANCELED') && (
              <button onClick={() => resumeMutation.mutate()} disabled={resumeMutation.isPending} className="inline-flex items-center gap-2 rounded-2xl border border-slate-200 px-4 py-2.5 text-sm font-semibold disabled:opacity-60 dark:border-white/10">
                {resumeMutation.isPending ? 'Resuming...' : 'Resume subscription'}
              </button>
            )}
            {sub && !sub.cancelAtPeriodEnd && sub.status !== 'CANCELED' && sub.status !== 'EXPIRED' && (
              <button onClick={() => cancelMutation.mutate(false)} disabled={cancelMutation.isPending} className="inline-flex items-center gap-2 rounded-2xl border border-slate-200 px-4 py-2.5 text-sm font-semibold disabled:opacity-60 dark:border-white/10">
                {cancelMutation.isPending ? 'Cancelling...' : 'Cancel plan'}
              </button>
            )}
            <button onClick={() => upgradeMutation.mutate()} disabled={upgradeMutation.isPending} className="inline-flex items-center gap-2 rounded-2xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-60">
              <ArrowUpRight size={16} /> {upgradeMutation.isPending ? 'Redirecting...' : 'Upgrade plan'}
            </button>
          </div>
        }
      />

      {subscription.isLoading && <SkeletonPanel rows={1} />}
      {sub && <SubscriptionStatusBanner subscription={sub} />}
      {noSubscription && (
        <EmptyState
          title="No active subscription"
          description="This workspace doesn't have a subscription yet. Start a checkout to activate a paid plan."
          action={<button onClick={() => upgradeMutation.mutate()} className="rounded-xl bg-indigo-500 px-4 py-2 text-sm font-semibold text-white">Start checkout</button>}
        />
      )}

      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        <StatCard icon={CreditCard} label="Current plan" value={organization.data?.plan ?? 'FREE'} trend={sub?.billingInterval ?? 'No subscription'} />
        <StatCard
          icon={Activity}
          label="Workspace users"
          value={usage.data ? String(usage.data.WORKSPACE_USERS ?? 0) : '-'}
          trend="Live"
          tone="emerald"
        />
        <StatCard
          icon={Users}
          label="AI credits used"
          value={usage.data ? String(usage.data.AI_CREDITS ?? 0) : '-'}
          trend="This cycle"
          tone="amber"
        />
        <StatCard
          icon={CheckCircle2}
          label="Payment status"
          value={sub?.status ?? 'NO PLAN'}
          trend={sub ? (sub.cancelAtPeriodEnd ? 'Ending' : 'Auto-pay') : 'No subscription'}
          tone={sub ? STATUS_TONE[sub.status] : 'amber'}
        />
      </div>

      <div className="grid gap-4 lg:grid-cols-[1fr_24rem]">
        <Card>
          <div className="mb-5 flex items-center justify-between"><h2 className="font-semibold">Usage</h2><Badge tone="emerald">Live</Badge></div>
          {usage.isLoading && <SkeletonPanel rows={4} />}
          {usage.isError && <ErrorState onRetry={() => usage.refetch()} />}
          {usage.data && (
            <div className="space-y-5">
              {Object.entries(usage.data).map(([type, quantity]) => (
                <div key={type}>
                  <div className="mb-2 flex justify-between text-sm">
                    <span>{USAGE_LABELS[type] ?? type}</span>
                    <span className="text-slate-500">{formatUsageValue(type, quantity)}</span>
                  </div>
                  <div className="h-3 rounded-full bg-slate-100 dark:bg-white/10"><div className="h-full w-full rounded-full bg-indigo-500" /></div>
                </div>
              ))}
              {Object.keys(usage.data).length === 0 && <EmptyState title="No usage yet" description="Usage will appear here once this workspace starts generating activity." />}
            </div>
          )}
        </Card>
        <Card>
          <h2 className="font-semibold">Payment methods</h2>
          {paymentMethods.isLoading && <SkeletonPanel rows={2} />}
          {paymentMethods.isError && <ErrorState onRetry={() => paymentMethods.refetch()} />}
          {paymentMethods.data && paymentMethods.data.length === 0 && (
            <EmptyState title="No payment method on file" description="Add a card through the billing portal to enable auto-pay." />
          )}
          {paymentMethods.data?.map((pm: PaymentMethodResponse) => (
            <div key={pm.id} className="mt-5 rounded-2xl bg-slate-50 p-4 dark:bg-white/5">
              <p className="font-medium">{pm.brand ?? 'Card'} ending {pm.last4 ?? '----'} {pm.isDefault && <Badge tone="emerald">Default</Badge>}</p>
              <p className="text-sm text-slate-500">
                {pm.expMonth && pm.expYear ? `Expires ${String(pm.expMonth).padStart(2, '0')}/${String(pm.expYear).slice(-2)}` : 'Expiry unknown'}
                {pm.expired && <span className="ml-2 text-rose-500">Expired</span>}
              </p>
              {!pm.isDefault && (
                <button onClick={() => removePaymentMethodMutation.mutate(pm.id)} className="mt-2 text-xs font-medium text-rose-500 hover:underline">
                  Remove
                </button>
              )}
            </div>
          ))}
          <button onClick={() => portalMutation.mutate()} disabled={portalMutation.isPending} className="mt-4 w-full rounded-2xl border border-slate-200 px-4 py-2.5 text-sm font-medium disabled:opacity-60 dark:border-white/10">
            {portalMutation.isPending ? 'Opening portal...' : 'Manage payment methods'}
          </button>
        </Card>
      </div>

      <Card>
        <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
          <h2 className="font-semibold">Billing history</h2>
          <div className="flex flex-wrap gap-2">
            <select
              value={invoiceStatus}
              onChange={(event) => { setInvoiceStatus(event.target.value); setInvoicePage(0) }}
              className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-900"
            >
              <option value="">All statuses</option>
              <option value="DRAFT">Draft</option>
              <option value="OPEN">Open</option>
              <option value="PAID">Paid</option>
              <option value="UNCOLLECTIBLE">Uncollectible</option>
              <option value="VOID">Void</option>
            </select>
            <select
              value={`${invoiceSortBy}:${invoiceSortDir}`}
              onChange={(event) => {
                const [nextSortBy, nextSortDir] = event.target.value.split(':') as [string, 'asc' | 'desc']
                setInvoiceSortBy(nextSortBy)
                setInvoiceSortDir(nextSortDir)
                setInvoicePage(0)
              }}
              className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-900"
            >
              <option value="createdAt:desc">Newest first</option>
              <option value="createdAt:asc">Oldest first</option>
              <option value="amountDue:desc">Amount high to low</option>
              <option value="amountDue:asc">Amount low to high</option>
              <option value="status:asc">Status A to Z</option>
            </select>
          </div>
        </div>
        {invoices.isLoading && <SkeletonPanel rows={5} />}
        {invoices.isError && <ErrorState onRetry={() => invoices.refetch()} />}
        {invoices.data && invoices.data.content.length === 0 && <EmptyState title="No invoices yet" description="Invoices will appear here after your first billing cycle." />}
        {invoices.data && invoices.data.content.length > 0 && (
          <>
            <DataTable
              columns={['Invoice', 'Plan', 'Date', 'Amount', 'Tax', 'Payment method', 'Status', 'Links']}
              rows={invoices.data.content.map((invoice: InvoiceResponse) => [
                invoice.invoiceNumber ?? invoice.id.slice(0, 8),
                invoice.plan ?? '-',
                formatBillingDate(invoice.createdAt),
                formatMoney(invoice.amountDue, invoice.currency),
                formatMoney(invoice.tax, invoice.currency),
                invoice.paymentMethod ?? '-',
                <Badge key={`${invoice.id}-status`} tone={invoice.status === 'PAID' ? 'emerald' : invoice.status === 'OPEN' ? 'amber' : 'red'}>{invoice.status}</Badge>,
                <div key={`${invoice.id}-links`} className="flex gap-2">
                  {invoice.invoicePdfUrl && <a className="text-indigo-500 hover:underline" href={invoice.invoicePdfUrl} target="_blank" rel="noreferrer">PDF</a>}
                  {invoice.hostedInvoiceUrl && <a className="text-indigo-500 hover:underline" href={invoice.hostedInvoiceUrl} target="_blank" rel="noreferrer">Stripe</a>}
                  {!invoice.invoicePdfUrl && !invoice.hostedInvoiceUrl && '-'}
                </div>
              ])}
            />
            <div className="mt-4 flex items-center justify-between text-sm text-slate-500">
              <span>Page {invoices.data.number + 1} of {Math.max(invoices.data.totalPages, 1)}</span>
              <div className="flex gap-2">
                <button disabled={invoicePage === 0} onClick={() => setInvoicePage((value) => Math.max(0, value - 1))} className="rounded-xl border border-slate-200 px-3 py-2 disabled:opacity-50 dark:border-white/10">Previous</button>
                <button disabled={invoicePage + 1 >= invoices.data.totalPages} onClick={() => setInvoicePage((value) => value + 1)} className="rounded-xl border border-slate-200 px-3 py-2 disabled:opacity-50 dark:border-white/10">Next</button>
              </div>
            </div>
          </>
        )}
      </Card>
    </div>
  )
}

export function AuditLogsPage() {
  const [page, setPage] = useState(0)
  const [action, setAction] = useState('')
  const [entityType, setEntityType] = useState('')
  const { data, isLoading } = useQuery({ queryKey: ['audit-logs', page, action, entityType], queryFn: () => auditLogApi.list({ page, size: 10, action: action || undefined, entityType: entityType || undefined }) })
  const rows = data?.content ?? []
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Security" title="Audit Logs" description="Search activity by actor, action, timestamp, IP address, and entity." actions={<button className="inline-flex items-center gap-2 rounded-2xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white"><Download size={16} /> Export</button>} />
      <div className="grid gap-4 md:grid-cols-3"><SearchBar placeholder="Search actions" value={action} onChange={setAction} /><input aria-label="Entity type" placeholder="Entity type" value={entityType} onChange={(event) => setEntityType(event.target.value)} className="rounded-2xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-900" /><select className="rounded-2xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-900"><option>Newest first</option></select></div>
      <div className="grid gap-4 lg:grid-cols-[20rem_1fr]">
        <Card><h2 className="font-semibold">Timeline</h2><div className="mt-5 space-y-5">{rows.map((row) => <TimelineItem key={row.id} title={row.action} meta={`${row.userId ?? 'System'} - ${formatDate(row.createdAt)}`} />)}</div></Card>
        <Card>{isLoading ? <SkeletonPanel /> : <DataTable columns={['Actor', 'Action', 'Timestamp', 'IP Address', 'Entity']} rows={rows.map((row) => [row.userId ?? 'System', row.action, formatDate(row.createdAt), row.ipAddress ?? '-', <Badge key={row.id}>{row.entityType ?? 'General'}</Badge>])} />}<div className="mt-4 flex justify-end gap-2"><button disabled={page === 0} onClick={() => setPage((value) => Math.max(0, value - 1))} className="rounded-xl border border-slate-200 px-3 py-2 text-sm disabled:opacity-50 dark:border-white/10">Previous</button><button disabled={!data || page + 1 >= data.totalPages} onClick={() => setPage((value) => value + 1)} className="rounded-xl border border-slate-200 px-3 py-2 text-sm disabled:opacity-50 dark:border-white/10">Next</button></div></Card>
      </div>
    </div>
  )
}

function InviteMemberModal({ open, onClose }: { open: boolean; onClose: () => void }) {
  const queryClient = useQueryClient()
  const [email, setEmail] = useState('')
  const [role, setRole] = useState('USER')
  const mutation = useMutation({
    mutationFn: () => organizationApi.invite({ email, role }),
    onSuccess: (invite) => {
      const url = invite.invitationUrl ? inviteLink(invite.invitationUrl) : null
      toast.success(`Invitation sent to ${email}`, url ? {
        description: 'If the email is delayed, copy and share the invite link directly.',
        action: { label: 'Copy link', onClick: () => copy(url) }
      } : undefined)
      queryClient.invalidateQueries({ queryKey: ['organization-invites'] })
      queryClient.invalidateQueries({ queryKey: ['organization-members'] })
      setEmail('')
      setRole('USER')
      onClose()
    },
    onError: (error: any) => {
      toast.error(error?.response?.data?.error ?? 'Could not send invitation. Please try again.')
    }
  })

  if (!open) return null

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4">
      <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl dark:bg-zinc-900">
        <h2 className="mb-1 text-lg font-semibold">Invite member</h2>
        <p className="mb-5 text-sm text-slate-500 dark:text-slate-400">Send an invitation to join this workspace.</p>
        <form
          onSubmit={(event) => {
            event.preventDefault()
            if (!email.trim()) return
            mutation.mutate()
          }}
          className="space-y-4"
        >
          <div>
            <label className="mb-1.5 block text-sm font-medium">Email address</label>
            <input
              type="email"
              required
              autoFocus
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              placeholder="teammate@company.com"
              className="w-full rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-800"
            />
          </div>
          <div>
            <label className="mb-1.5 block text-sm font-medium">Role</label>
            <select
              value={role}
              onChange={(event) => setRole(event.target.value)}
              className="w-full rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-800"
            >
              <option value="USER">User</option>
              <option value="AGENT">Agent</option>
              <option value="ADMIN">Admin</option>
            </select>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={onClose} className="rounded-xl border border-slate-200 px-4 py-2 text-sm dark:border-white/10">Cancel</button>
            <button type="submit" disabled={mutation.isPending} className="rounded-xl bg-indigo-500 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">
              {mutation.isPending ? 'Sending...' : 'Send invite'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

export function WorkspacePage() {
  const [inviteOpen, setInviteOpen] = useState(false)
  const queryClient = useQueryClient()
  const organization = useQuery({ queryKey: ['organization'], queryFn: organizationApi.get })
  const members = useQuery({ queryKey: ['organization-members'], queryFn: organizationApi.members })
  const settings = useQuery({ queryKey: ['workspace-settings'], queryFn: workspaceSettingsApi.get })
  const invites = useQuery({ queryKey: ['organization-invites'], queryFn: organizationApi.invites })
  const revokeInvite = useMutation({
    mutationFn: (id: string) => organizationApi.revokeInvite(id),
    onSuccess: () => {
      toast.success('Invitation revoked')
      queryClient.invalidateQueries({ queryKey: ['organization-invites'] })
      queryClient.invalidateQueries({ queryKey: ['organization-members'] })
    },
    onError: () => toast.error('Could not revoke invitation')
  })
  const resendInvite = useMutation({
    mutationFn: (id: string) => organizationApi.resendInvite(id),
    onSuccess: (invite) => {
      const url = invite.invitationUrl ? inviteLink(invite.invitationUrl) : null
      toast.success('Invitation resent', url ? {
        description: 'If the email is delayed, copy and share the invite link directly.',
        action: { label: 'Copy link', onClick: () => copy(url) }
      } : undefined)
      queryClient.invalidateQueries({ queryKey: ['organization-invites'] })
      queryClient.invalidateQueries({ queryKey: ['organization-members'] })
    },
    onError: (error: any) => toast.error(error?.response?.data?.error ?? 'Could not resend invitation')
  })
  const memberRows = members.data ?? []
  const inviteRows = invites.data ?? []
  const pendingInvites = inviteRows.filter((invite) => invite.status === 'PENDING')
  const invitationHistory = inviteRows.filter((invite) => invite.status !== 'PENDING')
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Workspace" title="Workspace" description="Workspace details, members, roles, invitations, projects, and operating statistics." actions={<button onClick={() => setInviteOpen(true)} className="inline-flex items-center gap-2 rounded-2xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white"><UserPlus size={16} /> Invite member</button>} />
      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4"><StatCard icon={Building2} label="Workspace" value={organization.data?.name ?? 'Workspace'} trend={organization.data?.plan ?? 'Plan'} /><StatCard icon={Users} label="Members" value={String(memberRows.length)} trend="Active" tone="emerald" /><StatCard icon={Globe2} label="Timezone" value={settings.data?.timezone ?? 'UTC'} trend={settings.data?.theme ?? 'system'} /><StatCard icon={Activity} label="Routing" value={settings.data?.defaultTicketRouting ?? 'round_robin'} trend="Default" tone="emerald" /></div>
      <div className="grid gap-4 lg:grid-cols-[1fr_24rem]">
        <Card><h2 className="mb-5 font-semibold">Members and roles</h2>{members.isLoading ? <SkeletonPanel /> : <DataTable columns={['Name', 'Email', 'Role', 'Status']} rows={memberRows.map((member) => [fullName(member.firstName, member.lastName), member.email, member.role, <Badge key={member.id} tone="emerald">Active</Badge>])} />}</Card>
        <Card>
          <div className="flex items-center justify-between gap-3">
            <h2 className="font-semibold">Pending invitations</h2>
            <Badge tone="slate">{pendingInvites.length} pending</Badge>
          </div>
          {invites.isLoading ? <SkeletonPanel /> : pendingInvites.length === 0 ? (
            <EmptyState title="No pending invitations" description="Invite teammates when they need access." />
          ) : (
            <div className="mt-4 space-y-3">
              {pendingInvites.map((invite) => <InvitationRow key={invite.id} invite={invite} onCopy={() => invite.invitationUrl && copy(inviteLink(invite.invitationUrl))} onResend={() => resendInvite.mutate(invite.id)} onRevoke={() => revokeInvite.mutate(invite.id)} busy={resendInvite.isPending || revokeInvite.isPending} />)}
            </div>
          )}
        </Card>
      </div>
      <Card>
        <div className="flex items-center justify-between gap-3">
          <h2 className="font-semibold">Invitation history</h2>
          <Badge tone="slate">{invitationHistory.length} records</Badge>
        </div>
        {invites.isLoading ? <SkeletonPanel /> : invitationHistory.length === 0 ? (
          <EmptyState title="No invitation history" description="Accepted, revoked, declined, and expired invitations will appear here." />
        ) : (
          <div className="mt-4 grid gap-3 lg:grid-cols-2">
            {invitationHistory.map((invite) => <InvitationRow key={invite.id} invite={invite} busy={false} />)}
          </div>
        )}
      </Card>
      <InviteMemberModal open={inviteOpen} onClose={() => setInviteOpen(false)} />
    </div>
  )
}

function InvitationRow({ invite, onCopy, onResend, onRevoke, busy }: { invite: { id: string; email: string; role: string; status: string; expiresAt: string | null; invitationUrl: string | null }; onCopy?: () => void; onResend?: () => void; onRevoke?: () => void; busy: boolean }) {
  const isPending = invite.status === 'PENDING'
  const canCopy = isPending && Boolean(invite.invitationUrl)
  return (
    <div className="rounded-xl border border-slate-200 p-3 text-sm dark:border-white/10">
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="font-medium">{invite.email}</p>
          <p className="text-xs text-slate-500 dark:text-slate-400">{invite.role} - expires {invite.expiresAt ? formatDate(invite.expiresAt) : 'not set'}</p>
        </div>
        <StatusBadge status={invite.status} />
      </div>
      <div className="mt-3 flex flex-wrap gap-2">
        <button
          onClick={onCopy}
          disabled={!canCopy}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs text-slate-600 disabled:cursor-not-allowed disabled:opacity-45 dark:border-white/10 dark:text-slate-300"
        >
          <Copy size={13} /> Copy link
        </button>
        <button
          onClick={onResend}
          disabled={!isPending || busy}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs text-slate-600 disabled:cursor-not-allowed disabled:opacity-45 dark:border-white/10 dark:text-slate-300"
        >
          <RefreshCcw size={13} /> Resend
        </button>
        <button
          onClick={onRevoke}
          disabled={!isPending || busy}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs text-red-600 disabled:cursor-not-allowed disabled:opacity-45 dark:border-white/10 dark:text-red-300"
        >
          <Trash2 size={13} /> Revoke
        </button>
      </div>
    </div>
  )
}

function StatusBadge({ status }: { status: string }) {
  const value = status.toUpperCase()
  const tone = value === 'ACCEPTED' ? 'emerald' : value === 'EXPIRED' ? 'amber' : value === 'REVOKED' ? 'red' : 'indigo'
  return <Badge tone={tone}>{value}</Badge>
}

function Toggle({ label, description, checked, onChange }: { label: string; description?: string; checked: boolean; onChange: (value: boolean) => void }) {
  return (
    <div className="flex items-center justify-between gap-4 rounded-2xl border border-slate-200 p-4 dark:border-white/10">
      <div>
        <p className="text-sm font-medium">{label}</p>
        {description && <p className="mt-0.5 text-sm text-slate-500">{description}</p>}
      </div>
      <button
        role="switch"
        aria-checked={checked}
        onClick={() => onChange(!checked)}
        className={`relative h-6 w-11 shrink-0 rounded-full transition-colors ${checked ? 'bg-indigo-500' : 'bg-slate-200 dark:bg-white/10'}`}
      >
        <span className={`absolute top-0.5 h-5 w-5 rounded-full bg-white shadow transition-transform ${checked ? 'translate-x-5' : 'translate-x-0.5'}`} />
      </button>
    </div>
  )
}

function ComingSoonPanel({ title, description }: { title: string; description: string }) {
  return (
    <div className="rounded-2xl border border-dashed border-slate-300 bg-slate-50 p-6 text-center dark:border-white/15 dark:bg-white/5">
      <h3 className="font-semibold">{title}</h3>
      <p className="mx-auto mt-2 max-w-md text-sm text-slate-500">{description}</p>
    </div>
  )
}

function DeactivateWorkspaceDialog({ workspaceName, onClose }: { workspaceName: string; onClose: () => void }) {
  const [confirmText, setConfirmText] = useState('')
  const queryClient = useQueryClient()
  const deactivateMutation = useMutation({
    mutationFn: () => organizationApi.deactivate(confirmText),
    onSuccess: () => {
      toast.success('Workspace deactivated')
      queryClient.invalidateQueries({ queryKey: ['organization'] })
      onClose()
    },
    onError: () => toast.error('Name did not match - workspace was not deactivated')
  })
  const matches = confirmText === workspaceName

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4">
      <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl dark:bg-zinc-900">
        <h3 className="font-semibold text-red-600 dark:text-red-300">Deactivate workspace</h3>
        <p className="mt-2 text-sm text-slate-500">
          This will deactivate <strong>{workspaceName}</strong> for every member. Type the workspace name to confirm.
        </p>
        <input
          autoFocus
          value={confirmText}
          onChange={(event) => setConfirmText(event.target.value)}
          placeholder={workspaceName}
          className="mt-4 h-11 w-full rounded-2xl border border-slate-200 bg-slate-50 px-3 text-sm dark:border-white/10 dark:bg-white/5"
        />
        <div className="mt-5 flex justify-end gap-2">
          <button onClick={onClose} className="rounded-2xl border border-slate-200 px-4 py-2.5 text-sm font-medium dark:border-white/10">Cancel</button>
          <button
            disabled={!matches || deactivateMutation.isPending}
            onClick={() => deactivateMutation.mutate()}
            className="rounded-2xl bg-red-600 px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-50"
          >
            {deactivateMutation.isPending ? 'Deactivating...' : 'Deactivate workspace'}
          </button>
        </div>
      </div>
    </div>
  )
}

export function SettingsPage() {
  const queryClient = useQueryClient()
  const [activeTab, setActiveTab] = useState('General')
  const [dangerDialogOpen, setDangerDialogOpen] = useState(false)
  const organization = useQuery({ queryKey: ['organization'], queryFn: organizationApi.get })
  const settings = useQuery({ queryKey: ['workspace-settings'], queryFn: workspaceSettingsApi.get })
  const updateSettings = useMutation({ mutationFn: workspaceSettingsApi.update, onSuccess: () => { queryClient.invalidateQueries({ queryKey: ['workspace-settings'] }); toast.success('Workspace settings saved') } })
  const tabs = [['General', Settings], ['Appearance', Palette], ['Notifications', Bell], ['Security', ShieldCheck], ['API', KeyRound], ['Integrations', Webhook], ['Danger Zone', Trash2]] as const

  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Workspace" title="Settings" description="Configure workspace defaults, appearance, notifications, security, API access, integrations, and critical actions." />
      <div className="grid gap-4 lg:grid-cols-[18rem_1fr]">
        <Card className="p-3">
          {tabs.map(([label, Icon]) => (
            <button
              key={label}
              onClick={() => setActiveTab(label)}
              className={`mb-1 flex w-full items-center gap-3 rounded-2xl px-3 py-2.5 text-sm font-medium ${activeTab === label ? 'bg-indigo-500 text-white' : 'text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/10'}`}
            >
              <Icon size={17} />{label}
            </button>
          ))}
        </Card>

        {activeTab === 'General' && (
          <Card>
            <h2 className="font-semibold">General settings</h2>
            {settings.isLoading ? <SkeletonPanel /> : (
              <div className="mt-5 grid gap-4 md:grid-cols-2">
                <ReadOnlyInput label="Workspace name" value={organization.data?.name ?? ''} />
                <EditableInput label="Default timezone" value={settings.data?.timezone ?? ''} onBlur={(timezone) => updateSettings.mutate({ timezone })} />
                <EditableInput label="Support sender" value={settings.data?.supportSender ?? ''} onBlur={(supportSender) => updateSettings.mutate({ supportSender })} />
                <EditableInput label="Data retention" value={String(settings.data?.dataRetentionDays ?? 365)} onBlur={(value) => updateSettings.mutate({ dataRetentionDays: Number(value) })} />
              </div>
            )}
          </Card>
        )}

        {activeTab === 'Appearance' && (
          <Card>
            <h2 className="font-semibold">Appearance</h2>
            {settings.isLoading ? <SkeletonPanel /> : (
              <div className="mt-5 space-y-5">
                <label className="block">
                  <span className="text-sm text-slate-500">Theme</span>
                  <select
                    value={settings.data?.theme ?? 'system'}
                    onChange={(event) => updateSettings.mutate({ theme: event.target.value })}
                    className="mt-2 h-11 w-full rounded-2xl border border-slate-200 bg-slate-50 px-3 text-sm dark:border-white/10 dark:bg-white/5"
                  >
                    <option value="system">System</option>
                    <option value="light">Light</option>
                    <option value="dark">Dark</option>
                  </select>
                </label>
                <label className="block">
                  <span className="text-sm text-slate-500">Brand color</span>
                  <div className="mt-2 flex items-center gap-3">
                    <input
                      type="color"
                      value={settings.data?.brandColor ?? '#6366f1'}
                      onChange={(event) => updateSettings.mutate({ brandColor: event.target.value })}
                      className="h-11 w-14 cursor-pointer rounded-xl border border-slate-200 bg-transparent dark:border-white/10"
                    />
                    <span className="text-sm text-slate-500">{settings.data?.brandColor ?? '#6366f1'}</span>
                  </div>
                </label>
              </div>
            )}
          </Card>
        )}

        {activeTab === 'Notifications' && (
          <Card>
            <h2 className="font-semibold">Notifications</h2>
            {settings.isLoading ? <SkeletonPanel /> : (
              <div className="mt-5 space-y-3">
                <Toggle
                  label="Email notifications"
                  description="Send an email when a ticket is assigned or updated."
                  checked={settings.data?.notificationEmailEnabled ?? true}
                  onChange={(value) => updateSettings.mutate({ notificationEmailEnabled: value })}
                />
                <Toggle
                  label="Daily digest"
                  description="Send a daily summary of open tickets and AI drafts."
                  checked={settings.data?.notificationDigestEnabled ?? true}
                  onChange={(value) => updateSettings.mutate({ notificationDigestEnabled: value })}
                />
              </div>
            )}
          </Card>
        )}

        {activeTab === 'Security' && (
          <Card>
            <h2 className="font-semibold">Security</h2>
            <div className="mt-5">
              <ComingSoonPanel title="Security controls are not built yet" description="SSO, session limits, and IP allowlisting will live here once implemented on the backend." />
            </div>
          </Card>
        )}

        {activeTab === 'API' && (
          <Card>
            <h2 className="font-semibold">API</h2>
            <div className="mt-5">
              <ComingSoonPanel title="Manage keys from the API Keys page" description="Full key creation, scopes, and revocation already live under Platform -> API Keys." />
            </div>
          </Card>
        )}

        {activeTab === 'Integrations' && (
          <Card>
            <h2 className="font-semibold">Integrations</h2>
            <div className="mt-5">
              <ComingSoonPanel title="Manage connections from the Integrations page" description="Slack, email, webhooks, and CRM connections live under Platform -> Integrations." />
            </div>
          </Card>
        )}

        {activeTab === 'Danger Zone' && (
          <Card>
            <h2 className="font-semibold">Danger Zone</h2>
            <div className="mt-5 rounded-2xl border border-red-200 bg-red-50 p-4 dark:border-red-500/20 dark:bg-red-500/10">
              <h3 className="font-semibold text-red-600 dark:text-red-300">Deactivate workspace</h3>
              <p className="mt-1 text-sm text-red-600/80 dark:text-red-200/80">
                Requires owner confirmation. Members will lose access until the workspace is reactivated by support.
                {organization.data?.status === 'DEACTIVATED' && <span className="mt-2 block font-semibold">This workspace is currently deactivated.</span>}
              </p>
              <button
                onClick={() => setDangerDialogOpen(true)}
                disabled={organization.data?.status === 'DEACTIVATED'}
                className="mt-4 rounded-2xl bg-red-600 px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-50"
              >
                Deactivate workspace
              </button>
            </div>
          </Card>
        )}
      </div>

      {dangerDialogOpen && organization.data && (
        <DeactivateWorkspaceDialog workspaceName={organization.data.name} onClose={() => setDangerDialogOpen(false)} />
      )}
    </div>
  )
}

export function OrganizationPage() {
  const queryClient = useQueryClient()
  const organization = useQuery({ queryKey: ['organization'], queryFn: organizationApi.get })
  const members = useQuery({ queryKey: ['organization-members'], queryFn: organizationApi.members })
  const updateOrganization = useMutation({ mutationFn: organizationApi.update, onSuccess: () => { queryClient.invalidateQueries({ queryKey: ['organization'] }); toast.success('Organization saved') } })
  const memberRows = members.data ?? []
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Organization" title="Organization" description="Profile, logo, team members, departments, permissions, and invites." actions={<button className="inline-flex items-center gap-2 rounded-2xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white"><UserPlus size={16} /> Invite users</button>} />
      <div className="grid gap-4 lg:grid-cols-[22rem_1fr]"><Card><div className="flex h-24 w-24 items-center justify-center rounded-2xl bg-gradient-to-br from-indigo-500 to-emerald-400 text-2xl font-semibold text-white">{initials(organization.data?.name)}</div><button className="mt-4 inline-flex items-center gap-2 rounded-xl border border-slate-200 px-3 py-2 text-sm dark:border-white/10"><Upload size={15} /> Upload logo</button><h2 className="mt-6 font-semibold">{organization.data?.name ?? 'Organization'}</h2><p className="text-sm text-slate-500">{organization.data?.plan || 'FREE'} plan</p><EditableInput label="Billing email" value={organization.data?.billingEmail ?? ''} onBlur={(billingEmail) => updateOrganization.mutate({ billingEmail })} /></Card><Card><h2 className="mb-5 font-semibold">Team permissions</h2>{members.isLoading ? <SkeletonPanel /> : <DataTable columns={['Member', 'Email', 'Role', 'Permission']} rows={memberRows.map((member) => [fullName(member.firstName, member.lastName), member.email, member.role, <Badge key={member.id}>{member.role === 'OWNER' ? 'Full access' : 'Scoped access'}</Badge>])} />}</Card></div>
      <Card><h2 className="mb-5 font-semibold">Departments</h2><div className="grid gap-3 md:grid-cols-3">{['Support', 'Platform', 'Revenue'].map((department) => <div key={department} className="rounded-2xl bg-slate-50 p-4 dark:bg-white/5"><p className="font-medium">{department}</p><p className="text-sm text-slate-500">Policies and members configured</p></div>)}</div></Card>
    </div>
  )
}

export function ApiDocsPage() {
  const request = `curl -X POST https://api.yoursaas.com/api/v1/tickets \\
  -H "X-API-Key: sk_live_xxxxxxxxxxxxxxxx" \\
  -H "Content-Type: application/json" \\
  -d '{"title":"Billing issue","priority":"HIGH"}'`
  const response = `{\n  "id": "ticket_01J4",\n  "status": "OPEN",\n  "priority": "HIGH",\n  "createdAt": "2026-07-24T09:42:00Z"\n}`
  return <div className="space-y-6"><PageHeader eyebrow="Developers" title="API Documentation" description="Quick start, authentication, endpoints, examples, responses, and copy-ready snippets." actions={<button onClick={() => copy(request)} className="inline-flex items-center gap-2 rounded-2xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white"><Copy size={16} /> Copy quick start</button>} /><div className="grid gap-4 lg:grid-cols-[18rem_1fr]"><Card className="p-3">{['Quick Start', 'Authentication', 'Endpoints', 'Requests', 'Responses'].map((item) => <a key={item} href={`#${item.toLowerCase().replace(' ', '-')}`} className="block rounded-2xl px-3 py-2.5 text-sm font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/10">{item}</a>)}</Card><div className="space-y-4"><DocSection id="quick-start" title="Quick Start" body="Create a scoped API key, pass it as X-API-Key, and send JSON payloads to public endpoints." code={request} /><DocSection id="authentication" title="Authentication" body="API keys are tenant-scoped and can be revoked from the API Keys page." code={'X-API-Key: sk_live_xxxxxxxxxxxxxxxx'} /><DocSection id="endpoints" title="Endpoints" body="Tickets can be created through the public ticket API while admin operations remain JWT protected." code={'POST /api/v1/tickets\nGET /api/v1/tickets/{id}'} /><DocSection id="responses" title="Response Examples" body="Responses use predictable JSON objects with resource IDs, status fields, and timestamps." code={response} /></div></div></div>
}

export function ProfilePage() {
  const queryClient = useQueryClient()
  const profile = useQuery({ queryKey: ['profile'], queryFn: profileApi.get })
  const updateProfile = useMutation({ mutationFn: profileApi.update, onSuccess: () => { queryClient.invalidateQueries({ queryKey: ['profile'] }); toast.success('Profile saved') } })
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Account" title="Profile" description="Personal information, password, 2FA, sessions, connected accounts, and preferences." actions={<button onClick={() => profile.data && updateProfile.mutate({ firstName: profile.data.firstName ?? '', lastName: profile.data.lastName ?? '', email: profile.data.email })} className="rounded-2xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white">Save changes</button>} />
      <div className="grid gap-4 lg:grid-cols-[22rem_1fr]"><Card><div className="flex h-24 w-24 items-center justify-center rounded-2xl bg-slate-950 text-2xl font-semibold text-white dark:bg-white dark:text-slate-950">{initials(fullName(profile.data?.firstName, profile.data?.lastName))}</div><button className="mt-4 inline-flex items-center gap-2 rounded-xl border border-slate-200 px-3 py-2 text-sm dark:border-white/10"><Upload size={15} /> Upload avatar</button><h2 className="mt-6 font-semibold">{fullName(profile.data?.firstName, profile.data?.lastName)}</h2><p className="text-sm text-slate-500">{profile.data?.email}</p></Card><Card><h2 className="font-semibold">Personal information</h2>{profile.isLoading ? <SkeletonPanel /> : <div className="mt-5 grid gap-4 md:grid-cols-2"><EditableInput label="First name" value={profile.data?.firstName ?? ''} onBlur={(firstName) => updateProfile.mutate({ firstName })} /><EditableInput label="Last name" value={profile.data?.lastName ?? ''} onBlur={(lastName) => updateProfile.mutate({ lastName })} /><EditableInput label="Email" value={profile.data?.email ?? ''} onBlur={(email) => updateProfile.mutate({ email })} /><ReadOnlyInput label="Role" value={profile.data?.role ?? ''} /></div>}</Card></div>
      <div className="grid gap-4 lg:grid-cols-3"><SecurityCard icon={Lock} title="Password" text="Current password required for changes" /><SecurityCard icon={Smartphone} title="Two-factor authentication" text="Managed by your security policy" /><SecurityCard icon={Globe2} title="Connected accounts" text="Linked providers appear here" /></div>
      <Card><h2 className="mb-5 font-semibold">Active sessions</h2><DataTable columns={['Device', 'Location', 'Last active', 'Status']} rows={[['Current browser', 'Current location', 'Now', <Badge key="current" tone="emerald">Current</Badge>]]} /></Card>
    </div>
  )
}

function EditableInput({ label, value, onBlur }: { label: string; value: string; onBlur: (value: string) => void }) {
  const [draft, setDraft] = useState(value)
  return <label className="block"><span className="text-sm text-slate-500">{label}</span><input className="mt-2 h-11 w-full rounded-2xl border border-slate-200 bg-slate-50 px-3 text-sm dark:border-white/10 dark:bg-white/5" value={draft} onChange={(event) => setDraft(event.target.value)} onBlur={() => onBlur(draft)} /></label>
}

function ReadOnlyInput({ label, value }: { label: string; value: string }) {
  return <label className="block"><span className="text-sm text-slate-500">{label}</span><input readOnly className="mt-2 h-11 w-full rounded-2xl border border-slate-200 bg-slate-50 px-3 text-sm dark:border-white/10 dark:bg-white/5" value={value} /></label>
}

function SecurityCard({ icon: Icon, title, text }: { icon: LucideIcon; title: string; text: string }) {
  return <Card><Icon className="mb-4 text-indigo-500" size={22} /><h2 className="font-semibold">{title}</h2><p className="mt-2 text-sm text-slate-500">{text}</p></Card>
}

function TimelineItem({ title, meta }: { title: string; meta: string }) {
  return <div className="flex gap-3"><div className="mt-1 h-2.5 w-2.5 rounded-full bg-indigo-500 ring-4 ring-indigo-500/10" /><div><p className="text-sm font-medium">{title}</p><p className="text-xs text-slate-500">{meta}</p></div></div>
}

function DataTable({ columns, rows }: { columns: string[]; rows: React.ReactNode[][] }) {
  if (!rows.length) return <SkeletonPanel />
  return <div className="overflow-x-auto"><table className="w-full text-left text-sm"><thead className="text-xs uppercase tracking-wide text-slate-400"><tr>{columns.map((column) => <th key={column} className="whitespace-nowrap px-3 py-3 first:pl-0">{column}</th>)}</tr></thead><tbody className="divide-y divide-slate-100 dark:divide-white/10">{rows.map((row, rowIndex) => <tr key={rowIndex}>{row.map((cell, cellIndex) => <td key={`${rowIndex}-${cellIndex}`} className="whitespace-nowrap px-3 py-4 first:pl-0">{cell}</td>)}</tr>)}</tbody></table></div>
}

function DocSection({ id, title, body, code }: { id: string; title: string; body: string; code: string }) {
  return <Card><div className="flex items-start justify-between gap-4"><div><h2 id={id} className="font-semibold">{title}</h2><p className="mt-2 text-sm leading-6 text-slate-500 dark:text-slate-400">{body}</p></div><button aria-label={`Copy ${title}`} onClick={() => copy(code)} className="rounded-xl border border-slate-200 p-2 text-slate-500 dark:border-white/10"><Copy size={16} /></button></div><pre className="mt-5 overflow-x-auto rounded-2xl bg-slate-950 p-4 text-sm text-emerald-300">{code}</pre></Card>
}

function fullName(firstName?: string | null, lastName?: string | null) {
  return [firstName, lastName].filter(Boolean).join(' ') || 'User'
}

function initials(value?: string) {
  return (value || 'Workspace').split(' ').map((part) => part[0]).join('').slice(0, 2).toUpperCase()
}

function formatDate(value: string) {
  return new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))
}

function copy(value: string) {
  navigator.clipboard.writeText(value)
  toast.success('Copied')
}

function inviteLink(path: string) {
  return path.startsWith('http') ? path : `${window.location.origin}${path}`
}
