import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CheckSquare, Clock, Filter, MessageSquare, Paperclip, Plus, Search, UserRound, X } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link } from 'react-router-dom'
import { z } from 'zod'
import { EmptyState, ErrorState, PageHeader, SkeletonPanel } from '@/components/common'
import { api } from '@/lib/api'
import { toast } from 'sonner'

type Ticket = {
  id: string
  title: string
  description: string
  status: string
  priority: string
  category: string
  department: string
  customerName: string
  customerEmail: string
  organizationName: string
  assignedAgentName: string | null
  commentCount: number
  attachmentCount: number
  unread: boolean
  tags: string
  createdAt: string
  updatedAt: string
  responseDueAt: string | null
  resolutionDueAt: string | null
}
type TicketPage = { content: Ticket[]; number: number; totalPages: number; totalElements: number }

const statuses = ['NEW', 'OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER', 'ON_HOLD', 'RESOLVED', 'CLOSED', 'REOPENED']
const createTicketSchema = z.object({
  title: z.string().min(1).max(500),
  description: z.string().min(1),
  priority: z.enum(['LOW', 'MEDIUM', 'HIGH', 'URGENT']),
  category: z.string().optional(),
  department: z.string().optional(),
  customerName: z.string().optional(),
  customerEmail: z.string().email().optional().or(z.literal('')),
  organizationName: z.string().optional(),
  tags: z.string().optional()
})
type CreateTicketValues = z.infer<typeof createTicketSchema>

export default function TicketList() {
  const [isCreateOpen, setIsCreateOpen] = useState(false)
  const [q, setQ] = useState('')
  const [status, setStatus] = useState('')
  const [priority, setPriority] = useState('')
  const [category, setCategory] = useState('')
  const [department, setDepartment] = useState('')
  const [assignee, setAssignee] = useState('')
  const [page, setPage] = useState(0)
  const [hasAttachment, setHasAttachment] = useState('')
  const [overdue, setOverdue] = useState('')
  const [selected, setSelected] = useState<string[]>([])
  const [draggingId, setDraggingId] = useState<string | null>(null)
  const queryClient = useQueryClient()
  const params = new URLSearchParams({ size: '20', page: String(page), sort: 'updatedAt,desc' })
  if (q) params.set('q', q)
  if (status) params.set('status', status)
  if (priority) params.set('priority', priority)
  if (category) params.set('category', category)
  if (department) params.set('department', department)
  if (assignee) params.set('assignedTo', assignee)
  if (hasAttachment) params.set('hasAttachment', hasAttachment)
  if (overdue) params.set('overdue', overdue)
  const ticketsQuery = useQuery<TicketPage>({
    queryKey: ['tickets', q, status, priority, category, department, assignee, hasAttachment, overdue, page],
    queryFn: async () => (await api.get(`/tickets?${params.toString()}`)).data
  })
  const agents = useQuery<Array<{ id: string; name: string }>>({ queryKey: ['ticket-agents'], queryFn: async () => (await api.get('/tickets/agents')).data })
  const moveTicket = useMutation({
    mutationFn: ({ id, nextStatus }: { id: string; nextStatus: string }) => api.patch(`/tickets/${id}/status`, { status: nextStatus }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['tickets'] })
  })
  const bulk = useMutation({
    mutationFn: (payload: { action: string; status?: string; priority?: string }) => api.post('/tickets/bulk', { ticketIds: selected, ...payload }),
    onSuccess: () => {
      setSelected([])
      queryClient.invalidateQueries({ queryKey: ['tickets'] })
    }
  })
  const data = ticketsQuery.data
  const isLoading = ticketsQuery.isLoading
  const tickets = useMemo(() => data?.content ?? [], [data?.content])
  const grouped = useMemo(() => Object.fromEntries(statuses.map((group) => [group, tickets.filter((ticket) => ticket.status === group)])), [tickets])

  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Support workspace" title="Tickets" description="A production queue for triage, assignment, SLA response, and customer resolution." actions={<button onClick={() => setIsCreateOpen(true)} className="inline-flex items-center gap-2 rounded-2xl bg-primary-500 px-4 py-2.5 text-sm font-semibold text-white shadow-lg shadow-primary-500/20"><Plus size={16} /> New ticket</button>} />
      <div className="grid gap-3 rounded-2xl border border-slate-200 bg-white p-3 shadow-sm dark:border-white/10 dark:bg-zinc-900 lg:grid-cols-[1fr_13rem_13rem_13rem]">
        <div className="flex items-center gap-2 rounded-xl bg-slate-50 px-3 py-2 dark:bg-white/5"><Search size={17} className="text-slate-400" /><input value={q} onChange={(event) => { setQ(event.target.value); setPage(0) }} placeholder="Search ID, title, customer, tags" className="w-full bg-transparent text-sm outline-none" /></div>
        <div className="flex items-center gap-2 rounded-xl bg-slate-50 px-3 py-2 dark:bg-white/5"><Filter size={17} className="text-slate-400" /><select value={status} onChange={(event) => { setStatus(event.target.value); setPage(0) }} className="w-full bg-transparent text-sm outline-none"><option value="">All statuses</option>{statuses.map((value) => <option key={value} value={value}>{label(value)}</option>)}</select></div>
        <select value={priority} onChange={(event) => { setPriority(event.target.value); setPage(0) }} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5"><option value="">All priorities</option><option value="URGENT">Urgent</option><option value="HIGH">High</option><option value="MEDIUM">Medium</option><option value="LOW">Low</option></select>
        <select value={overdue} onChange={(event) => { setOverdue(event.target.value); setPage(0) }} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5"><option value="">SLA state</option><option value="true">Overdue</option><option value="false">On track</option></select>
        <input value={category} onChange={(event) => { setCategory(event.target.value); setPage(0) }} placeholder="Category" className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5" />
        <input value={department} onChange={(event) => { setDepartment(event.target.value); setPage(0) }} placeholder="Department" className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5" />
        <select value={assignee} onChange={(event) => { setAssignee(event.target.value); setPage(0) }} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5"><option value="">All assignees</option>{(agents.data ?? []).map((agent) => <option key={agent.id} value={agent.id}>{agent.name}</option>)}</select>
        <select value={hasAttachment} onChange={(event) => { setHasAttachment(event.target.value); setPage(0) }} className="rounded-xl bg-slate-50 px-3 py-2 text-sm outline-none dark:bg-white/5"><option value="">Attachments</option><option value="true">Has attachment</option><option value="false">No attachment</option></select>
      </div>
      {selected.length > 0 && (
        <div className="flex flex-wrap items-center gap-2 rounded-2xl border border-primary-200 bg-primary-50 p-3 text-sm dark:border-primary-500/20 dark:bg-primary-500/10">
          <span className="mr-2 font-medium">{selected.length} selected</span>
          <button onClick={() => bulk.mutate({ action: 'status', status: 'CLOSED' })} className="rounded-xl bg-slate-950 px-3 py-2 text-white dark:bg-white dark:text-slate-950">Close</button>
          <button onClick={() => bulk.mutate({ action: 'priority', priority: 'HIGH' })} className="rounded-xl border border-slate-200 px-3 py-2 dark:border-white/10">Priority high</button>
          <button onClick={() => bulk.mutate({ action: 'delete' })} className="rounded-xl border border-red-200 px-3 py-2 text-red-600 dark:border-red-500/20">Delete</button>
          <button onClick={() => setSelected([])} className="rounded-xl px-3 py-2 text-slate-500">Clear</button>
        </div>
      )}

      {ticketsQuery.isError ? <ErrorState onRetry={() => ticketsQuery.refetch()} /> : isLoading ? <SkeletonPanel rows={6} /> : tickets.length ? (
        <div className="grid gap-4 overflow-x-auto pb-2 xl:grid-cols-6">
          {statuses.map((group) => (
            <section
              key={group}
              onDragOver={(event) => event.preventDefault()}
              onDrop={() => {
                if (draggingId) moveTicket.mutate({ id: draggingId, nextStatus: group })
                setDraggingId(null)
              }}
              className="min-h-[32rem] min-w-72 rounded-2xl border border-slate-200 bg-white/80 p-3 shadow-sm dark:border-white/10 dark:bg-zinc-900/80"
            >
              <div className="mb-3 flex items-center justify-between">
                <h2 className="text-sm font-semibold">{label(group)}</h2>
                <span className="rounded-full bg-slate-100 px-2 py-1 text-xs text-slate-500 dark:bg-white/10">{grouped[group].length}</span>
              </div>
              <div className="space-y-3">
                {grouped[group].map((ticket) => <TicketCard key={ticket.id} ticket={ticket} selected={selected.includes(ticket.id)} onToggle={() => setSelected((value) => value.includes(ticket.id) ? value.filter((id) => id !== ticket.id) : [...value, ticket.id])} onDragStart={() => setDraggingId(ticket.id)} />)}
              </div>
            </section>
          ))}
        </div>
      ) : <EmptyState title="No tickets match this view" description="Create a ticket or adjust filters to see customer conversations." action={<button onClick={() => setIsCreateOpen(true)} className="rounded-2xl bg-primary-500 px-4 py-2 text-sm font-semibold text-white">Create ticket</button>} />}
      {!isLoading && !ticketsQuery.isError && data && data.totalPages > 1 && <div className="flex items-center justify-between text-sm text-slate-500"><span>Page {data.number + 1} of {data.totalPages} · {data.totalElements} tickets</span><div className="flex gap-2"><button disabled={page === 0} onClick={() => setPage((value) => Math.max(0, value - 1))} className="rounded-lg border px-3 py-2 disabled:opacity-40">Previous</button><button disabled={page + 1 >= data.totalPages} onClick={() => setPage((value) => value + 1)} className="rounded-lg border px-3 py-2 disabled:opacity-40">Next</button></div></div>}
      {isCreateOpen && <NewTicketModal onClose={() => setIsCreateOpen(false)} />}
    </div>
  )
}

function TicketCard({ ticket, selected, onToggle, onDragStart }: { ticket: Ticket; selected: boolean; onToggle: () => void; onDragStart: () => void }) {
  return (
    <Link draggable onDragStart={onDragStart} to={`/tickets/${ticket.id}`} className={`block rounded-2xl border bg-white p-4 transition hover:-translate-y-0.5 hover:shadow-lg dark:bg-white/5 ${selected ? 'border-primary-400 ring-2 ring-primary-200 dark:ring-primary-500/20' : 'border-slate-200 dark:border-white/10'}`}>
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="font-mono text-[11px] uppercase text-slate-400">#{ticket.id.slice(0, 8)}</p>
          <p className="mt-1 line-clamp-2 font-medium">{ticket.title}</p>
        </div>
        <button type="button" aria-label="Select ticket" onClick={(event) => { event.preventDefault(); onToggle() }} className={`rounded-lg p-1 ${selected ? 'bg-primary-500 text-white' : 'text-slate-400 hover:bg-slate-100 dark:hover:bg-white/10'}`}><CheckSquare size={16} /></button>
      </div>
      <div className="mt-3"><PriorityBadge value={ticket.priority} /></div>
      <div className="mt-3 flex items-center gap-2 text-xs text-slate-500"><UserRound size={14} />{ticket.customerName || ticket.customerEmail || 'Customer'}</div>
      <div className="mt-3 flex items-center justify-between text-xs text-slate-500">
        <span>{ticket.category || 'General'}</span>
        <Avatar name={ticket.assignedAgentName} />
      </div>
      <div className="mt-4 flex items-center justify-between text-xs text-slate-500">
        <span className="flex items-center gap-1"><MessageSquare size={14} />{ticket.commentCount}</span>
        <span className="flex items-center gap-1"><Paperclip size={14} />{ticket.attachmentCount}</span>
        <span className="flex items-center gap-1"><Clock size={14} />{relative(ticket.updatedAt)}</span>
      </div>
      {ticket.unread && <div className="mt-3 rounded-full bg-primary-500/10 px-2 py-1 text-xs font-medium text-primary-500">Unread customer reply</div>}
    </Link>
  )
}

function NewTicketModal({ onClose }: { onClose: () => void }) {
  const queryClient = useQueryClient()
  const { register, handleSubmit, formState: { errors } } = useForm<CreateTicketValues>({ resolver: zodResolver(createTicketSchema), defaultValues: { priority: 'MEDIUM', category: 'General', department: 'Support' } })
  const mutation = useMutation({ mutationFn: async (values: CreateTicketValues) => (await api.post('/tickets', values)).data, onSuccess: () => { queryClient.invalidateQueries({ queryKey: ['tickets'] }); toast.success('Ticket created'); onClose() }, onError: () => toast.error('Could not create ticket') })

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-sm">
      <div className="w-full max-w-2xl rounded-2xl border border-slate-200 bg-white p-6 shadow-2xl dark:border-white/10 dark:bg-zinc-900">
        <div className="mb-5 flex items-center justify-between"><h2 className="text-lg font-semibold">Create support ticket</h2><button aria-label="Close" onClick={onClose} className="rounded-xl p-2 text-slate-500 hover:bg-slate-100 dark:hover:bg-white/10"><X size={18} /></button></div>
        <form className="grid gap-4 md:grid-cols-2" onSubmit={handleSubmit((values) => mutation.mutate(values))}>
          <input placeholder="Issue title" {...register('title')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm outline-none focus:border-primary-500 dark:border-white/10 dark:bg-white/5 md:col-span-2" />
          <textarea placeholder="Customer description" {...register('description')} className="min-h-32 rounded-2xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm outline-none focus:border-primary-500 dark:border-white/10 dark:bg-white/5 md:col-span-2" />
          <input placeholder="Customer name" {...register('customerName')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm dark:border-white/10 dark:bg-white/5" />
          <input placeholder="Customer email" {...register('customerEmail')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm dark:border-white/10 dark:bg-white/5" />
          <input placeholder="Category" {...register('category')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm dark:border-white/10 dark:bg-white/5" />
          <input placeholder="Department" {...register('department')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm dark:border-white/10 dark:bg-white/5" />
          <input placeholder="Organization" {...register('organizationName')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm dark:border-white/10 dark:bg-white/5" />
          <select {...register('priority')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm dark:border-white/10 dark:bg-white/5"><option value="LOW">Low</option><option value="MEDIUM">Medium</option><option value="HIGH">High</option><option value="URGENT">Urgent</option></select>
          <input placeholder="Tags, comma separated" {...register('tags')} className="h-12 rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm dark:border-white/10 dark:bg-white/5 md:col-span-2" />
          <p className="text-sm text-red-500 md:col-span-2">{errors.title?.message || errors.description?.message || errors.customerEmail?.message}</p>
          <button disabled={mutation.isPending} className="rounded-2xl bg-primary-500 px-4 py-3 text-sm font-semibold text-white disabled:opacity-50 md:col-span-2">{mutation.isPending ? 'Creating...' : 'Create ticket'}</button>
        </form>
      </div>
    </div>
  )
}

function PriorityBadge({ value }: { value: string }) {
  const tone = value === 'URGENT' ? 'bg-red-500/10 text-red-500' : value === 'HIGH' ? 'bg-amber-500/10 text-amber-500' : value === 'LOW' ? 'bg-slate-100 text-slate-500 dark:bg-white/10' : 'bg-primary-500/10 text-primary-500'
  return <span className={`rounded-full px-2 py-1 text-xs font-medium ${tone}`}>{value}</span>
}

function Avatar({ name }: { name?: string | null }) {
  const initials = (name || 'Unassigned').split(' ').map((part) => part[0]).join('').slice(0, 2).toUpperCase()
  return <span title={name || 'Unassigned'} className="flex h-7 w-7 items-center justify-center rounded-full bg-slate-950 text-[10px] font-semibold text-white dark:bg-white dark:text-slate-950">{initials}</span>
}

function label(value: string) {
  return value.replace(/_/g, ' ')
}

function relative(value: string) {
  const diff = Date.now() - new Date(value).getTime()
  const hours = Math.max(1, Math.round(diff / 36e5))
  return hours < 24 ? `${hours}h` : `${Math.round(hours / 24)}d`
}
