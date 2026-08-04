import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bot, Check, Clock, Code2, Download, GitMerge, Loader2, Lock, Pause, Paperclip, Pencil, RotateCcw, Send, Tag, Trash2, UserPlus, Zap } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { z } from 'zod'
import { ErrorState, PageHeader, SkeletonPanel } from '@/components/common'
import { api } from '@/lib/api'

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
  tags: string
  createdAt: string
  updatedAt: string
  resolvedAt: string | null
  responseDueAt: string | null
  resolutionDueAt: string | null
}
type Message = { id: string; senderType: string; content: string; internal: boolean; createdAt: string }
type Activity = { id: string; action: string; description: string; actorName: string; createdAt: string }
type Agent = { id: string; name: string; email: string; activeTickets: number }
type Attachment = { id: string; fileName: string; fileType: string; fileSize: number; createdAt: string; downloadUrl: string }

const replySchema = z.object({ content: z.string().min(1, 'Message cannot be empty') })
const statuses = ['NEW', 'OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER', 'RESOLVED', 'CLOSED', 'ON_HOLD', 'REOPENED']

export default function TicketDetail() {
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [mode, setMode] = useState<'reply' | 'note'>('reply')
  const [draft, setDraft] = useState('Thanks for the details. I reviewed the conversation and will follow up with the next step shortly.')
  const [actionError, setActionError] = useState('')
  const { register, handleSubmit, reset, setValue } = useForm<z.infer<typeof replySchema>>({ resolver: zodResolver(replySchema) })
  const ticket = useQuery<Ticket>({ queryKey: ['ticket', id], queryFn: async () => (await api.get(`/tickets/${id}`)).data })
  const messages = useQuery<Message[]>({ queryKey: ['ticket-messages', id], queryFn: async () => (await api.get(`/tickets/${id}/messages`)).data })
  const activities = useQuery<Activity[]>({ queryKey: ['ticket-activities', id], queryFn: async () => (await api.get(`/tickets/${id}/activities`)).data })
  const agents = useQuery<Agent[]>({ queryKey: ['ticket-agents'], queryFn: async () => (await api.get('/tickets/agents')).data })
  const attachments = useQuery<Attachment[]>({ queryKey: ['ticket-attachments', id], queryFn: async () => (await api.get(`/tickets/${id}/attachments`)).data })
  const sendMessage = useMutation({
    mutationFn: async (content: string) => api.post(`/tickets/${id}/${mode === 'note' ? 'internal-note' : 'reply'}`, { content }),
    onSuccess: () => {
      setActionError('')
      reset()
      queryClient.invalidateQueries({ queryKey: ['ticket-messages', id] })
      queryClient.invalidateQueries({ queryKey: ['ticket-activities', id] })
      queryClient.invalidateQueries({ queryKey: ['ticket', id] })
    },
    onError: (error) => setActionError(errorMessage(error))
  })
  const updateStatus = useMutation({
    mutationFn: (status: string) => api.patch(`/tickets/${id}/status`, { status }),
    onSuccess: () => {
      setActionError('')
      queryClient.invalidateQueries({ queryKey: ['ticket', id] })
      queryClient.invalidateQueries({ queryKey: ['ticket-activities', id] })
    },
    onError: (error) => setActionError(errorMessage(error))
  })
  const runAction = useMutation({
    mutationFn: (action: string) => api.post(`/tickets/${id}/actions/${action}`),
    onSuccess: () => {
      setActionError('')
      queryClient.invalidateQueries({ queryKey: ['ticket', id] })
      queryClient.invalidateQueries({ queryKey: ['ticket-activities', id] })
    },
    onError: (error) => setActionError(errorMessage(error))
  })
  const assign = useMutation({
    mutationFn: (agentId: string) => api.patch(`/tickets/${id}/assign`, { agentId }),
    onSuccess: () => {
      setActionError('')
      queryClient.invalidateQueries({ queryKey: ['ticket', id] })
      queryClient.invalidateQueries({ queryKey: ['ticket-activities', id] })
    },
    onError: (error) => setActionError(errorMessage(error))
  })
  const uploadAttachment = useMutation({
    mutationFn: async (file: File) => {
      const body = new FormData()
      body.append('file', file)
      return api.post(`/tickets/${id}/attachments`, body, { headers: { 'Content-Type': 'multipart/form-data' } })
    },
    onSuccess: () => {
      setActionError('')
      queryClient.invalidateQueries({ queryKey: ['ticket-attachments', id] })
      queryClient.invalidateQueries({ queryKey: ['ticket-activities', id] })
      queryClient.invalidateQueries({ queryKey: ['ticket', id] })
    },
    onError: (error) => setActionError(errorMessage(error))
  })
  const mergeTicket = useMutation({
    mutationFn: (targetTicketId: string) => api.post(`/tickets/${id}/merge`, { targetTicketId }),
    onSuccess: (response) => {
      setActionError('')
      queryClient.invalidateQueries({ queryKey: ['tickets'] })
      navigate(`/tickets/${response.data.id}`)
    },
    onError: (error) => setActionError(errorMessage(error))
  })
  const deleteTicket = useMutation({
    mutationFn: () => api.delete(`/tickets/${id}`),
    onSuccess: () => {
      setActionError('')
      queryClient.invalidateQueries({ queryKey: ['tickets'] })
      navigate('/tickets')
    },
    onError: (error) => setActionError(errorMessage(error))
  })
  const downloadAttachment = async (attachment: Attachment) => {
    const response = await api.get(`/tickets/${id}/attachments/${attachment.id}/download`, { responseType: 'blob' })
    const url = URL.createObjectURL(response.data)
    const link = document.createElement('a')
    link.href = url
    link.download = attachment.fileName
    link.click()
    URL.revokeObjectURL(url)
  }

  if (ticket.isLoading) return <SkeletonPanel rows={8} />
  if (ticket.isError || !ticket.data) return <ErrorState onRetry={() => ticket.refetch()} />
  const item = ticket.data
  const busy = sendMessage.isPending || updateStatus.isPending || runAction.isPending || assign.isPending || uploadAttachment.isPending || mergeTicket.isPending || deleteTicket.isPending
  const promptMergeTarget = () => {
    const targetTicketId = window.prompt('Target ticket ID to merge into')
    if (targetTicketId?.trim()) mergeTicket.mutate(targetTicketId.trim())
  }

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow={`Ticket #${item.id.slice(0, 8)}`}
        title={item.title}
        description="Timeline, customer conversation, assignment, SLA, and AI-assisted support actions."
        actions={<Link to="/tickets" className="rounded-2xl border border-slate-200 bg-white px-4 py-2 text-sm font-medium dark:border-white/10 dark:bg-zinc-900">Back to board</Link>}
      />

      <div className="flex flex-wrap gap-2">
        <Action icon={Send} label="Reply" active={mode === 'reply'} onClick={() => setMode('reply')} />
        <Action icon={Lock} label="Internal note" active={mode === 'note'} onClick={() => setMode('note')} />
        <Action icon={Zap} label="Start working" disabled={busy} onClick={() => runAction.mutate('start-working')} />
        <Action icon={Pause} label="Put on hold" disabled={busy} onClick={() => runAction.mutate('put-on-hold')} />
        <Action icon={Send} label="Request customer reply" disabled={busy} onClick={() => runAction.mutate('request-customer-reply')} />
        <Action icon={Check} label="Resolve" disabled={busy} onClick={() => runAction.mutate('resolve')} />
        <Action icon={RotateCcw} label="Reopen" disabled={busy} onClick={() => runAction.mutate('reopen')} />
        <Action icon={GitMerge} label="Merge" disabled={busy} onClick={promptMergeTarget} />
        <label className="inline-flex cursor-pointer items-center gap-2 rounded-2xl border border-slate-200 bg-white px-3 py-2 text-sm font-medium dark:border-white/10 dark:bg-zinc-900">
          {uploadAttachment.isPending ? <Loader2 className="animate-spin" size={16} /> : <Paperclip size={16} />} Upload
          <input type="file" className="hidden" accept="image/*,.pdf,.zip,.log,text/plain" onChange={(event) => { const file = event.target.files?.[0]; if (file) uploadAttachment.mutate(file); event.currentTarget.value = '' }} />
        </label>
        <Action icon={Trash2} label="Delete" tone="red" disabled={busy} onClick={() => { if (window.confirm('Delete this ticket?')) deleteTicket.mutate() }} />
      </div>
      {actionError && <p className="rounded-2xl border border-red-200 bg-red-50 px-4 py-3 text-sm font-medium text-red-600 dark:border-red-500/20 dark:bg-red-500/10">{actionError}</p>}

      <div className="grid gap-6 xl:grid-cols-[20rem_1fr_24rem]">
        <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-white/10 dark:bg-zinc-900">
          <h2 className="font-semibold">Timeline</h2>
          <div className="mt-5 space-y-5">
            {(activities.data ?? []).map((activity) => (
              <div key={activity.id} className="flex gap-3">
                <Avatar name={activity.actorName} />
                <div className="min-w-0">
                  <p className="text-sm font-medium">{activity.action.replace(/_/g, ' ')}</p>
                  <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">{activity.description}</p>
                  <p className="mt-1 text-xs text-slate-400">{formatDate(activity.createdAt)}</p>
                </div>
              </div>
            ))}
            {!activities.data?.length && <p className="text-sm text-slate-500">No activity recorded yet.</p>}
          </div>
        </section>

        <section className="space-y-4">
          <article className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-white/10 dark:bg-zinc-900">
            <p className="text-sm font-medium text-slate-500">Original request</p>
            <p className="mt-3 leading-7 text-slate-700 dark:text-slate-300">{item.description}</p>
          </article>
          {(messages.data ?? []).map((message) => <MessageBubble key={message.id} message={message} />)}
          <form className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm dark:border-white/10 dark:bg-zinc-900" onSubmit={handleSubmit((values) => sendMessage.mutate(values.content))}>
            <div className="mb-3 flex gap-2">
              <button type="button" onClick={() => setMode('reply')} className={`rounded-xl px-3 py-2 text-sm font-medium ${mode === 'reply' ? 'bg-indigo-500 text-white' : 'bg-slate-100 dark:bg-white/10'}`}>Reply</button>
              <button type="button" onClick={() => setMode('note')} className={`rounded-xl px-3 py-2 text-sm font-medium ${mode === 'note' ? 'bg-amber-500 text-white' : 'bg-slate-100 dark:bg-white/10'}`}>Internal note</button>
            </div>
            <textarea placeholder={mode === 'note' ? 'Add an internal note for agents...' : 'Write a customer reply with markdown support...'} {...register('content')} className="min-h-36 w-full resize-none rounded-2xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm outline-none focus:border-indigo-500 dark:border-white/10 dark:bg-white/5" />
            <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
              <div className="flex gap-2 text-slate-500"><Paperclip size={18} /><Code2 size={18} /><Bot size={18} /></div>
              <button disabled={sendMessage.isPending} className="inline-flex items-center gap-2 rounded-2xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-60">{sendMessage.isPending ? <Loader2 className="animate-spin" size={16} /> : <Send size={16} />} Send {mode === 'note' ? 'note' : 'reply'}</button>
            </div>
          </form>
        </section>

        <aside className="space-y-4">
          <Panel title="Ticket information">
            <Info label="Status" value={<select value={item.status} onChange={(event) => updateStatus.mutate(event.target.value)} className="rounded-xl bg-transparent text-right outline-none">{statuses.map((value) => <option key={value} value={value}>{value.replace(/_/g, ' ')}</option>)}</select>} />
            <Info label="Priority" value={<PriorityBadge value={item.priority} />} />
            <Info label="Category" value={item.category} />
            <Info label="Department" value={item.department} />
            <Info label="Assigned" value={item.assignedAgentName ?? 'Unassigned'} />
            <Info label="Customer" value={item.customerName || '-'} />
            <Info label="Email" value={item.customerEmail || '-'} />
            <Info label="Organization" value={item.organizationName || '-'} />
            <Info label="Created" value={formatDate(item.createdAt)} />
            <Info label="Updated" value={formatDate(item.updatedAt)} />
            <Info label="Resolved" value={item.resolvedAt ? formatDate(item.resolvedAt) : '-'} />
          </Panel>

          <Panel title="SLA">
            <Sla label="Response due" value={item.responseDueAt} />
            <Sla label="Resolution due" value={item.resolutionDueAt} />
          </Panel>

          <Panel title="Assign agent">
            <div className="space-y-2">
              {(agents.data ?? []).map((agent) => (
                <button key={agent.id} onClick={() => assign.mutate(agent.id)} className="flex w-full items-center justify-between rounded-2xl border border-slate-200 p-3 text-left text-sm hover:bg-slate-50 dark:border-white/10 dark:hover:bg-white/5">
                  <span className="flex items-center gap-2"><UserPlus size={15} />{agent.name}</span>
                  <span className="text-xs text-slate-500">{agent.activeTickets} active</span>
                </button>
              ))}
            </div>
          </Panel>

          <Panel title="AI copilot">
            <textarea value={draft} onChange={(event) => setDraft(event.target.value)} className="min-h-32 w-full rounded-2xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm outline-none dark:border-white/10 dark:bg-white/5" />
            <div className="mt-3 flex gap-2">
              <button aria-label="Accept draft" onClick={() => sendMessage.mutate(draft)} className="rounded-xl bg-emerald-500 p-2 text-white"><Check size={16} /></button>
              <button aria-label="Edit draft" onClick={() => setValue('content', draft)} className="rounded-xl border border-slate-200 p-2 dark:border-white/10"><Pencil size={16} /></button>
              <button aria-label="Discard draft" onClick={() => setDraft('')} className="rounded-xl border border-slate-200 p-2 text-red-500 dark:border-white/10"><Trash2 size={16} /></button>
            </div>
          </Panel>

          <Panel title="Tags and attachments">
            <div className="flex flex-wrap gap-2">{(item.tags || '').split(',').filter(Boolean).map((tag) => <span key={tag} className="rounded-full bg-slate-100 px-2.5 py-1 text-xs dark:bg-white/10"><Tag size={12} className="mr-1 inline" />{tag.trim()}</span>)}</div>
            <div
              onDragOver={(event) => event.preventDefault()}
              onDrop={(event) => {
                event.preventDefault()
                const file = event.dataTransfer.files?.[0]
                if (file) uploadAttachment.mutate(file)
              }}
              className="mt-4 rounded-2xl border border-dashed border-slate-300 p-4 text-center text-sm text-slate-500 dark:border-white/15"
            >
              Drop image, PDF, ZIP, or log files here
            </div>
            <div className="mt-3 space-y-2">
              {(attachments.data ?? []).map((attachment) => (
                <button key={attachment.id} onClick={() => downloadAttachment(attachment)} className="flex w-full items-center justify-between rounded-xl bg-slate-50 p-3 text-left text-sm dark:bg-white/5">
                  <span className="min-w-0 truncate">{attachment.fileName}</span>
                  <span className="flex items-center gap-2 text-xs text-slate-500"><Download size={14} />{formatBytes(attachment.fileSize)}</span>
                </button>
              ))}
            </div>
          </Panel>
        </aside>
      </div>
    </div>
  )
}

function MessageBubble({ message }: { message: Message }) {
  const tone = message.internal ? 'border-amber-200 bg-amber-50 dark:border-amber-500/20 dark:bg-amber-500/10' : message.senderType === 'CUSTOMER' ? 'border-slate-200 bg-white dark:border-white/10 dark:bg-zinc-900' : 'border-indigo-200 bg-indigo-50 dark:border-indigo-500/20 dark:bg-indigo-500/10'
  return (
    <article className={`rounded-2xl border p-5 shadow-sm ${tone}`}>
      <div className="mb-3 flex items-center justify-between gap-3">
        <div><p className="font-medium">{message.internal ? 'Internal note' : message.senderType}</p><p className="text-xs text-slate-500">{formatDate(message.createdAt)}</p></div>
        {message.internal && <span className="rounded-full bg-amber-500/10 px-2 py-1 text-xs font-medium text-amber-600">Agents only</span>}
      </div>
      <p className="whitespace-pre-wrap leading-7 text-slate-700 dark:text-slate-300">{message.content}</p>
    </article>
  )
}

function Panel({ title, children }: { title: string; children: React.ReactNode }) {
  return <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-white/10 dark:bg-zinc-900"><h2 className="mb-4 font-semibold">{title}</h2>{children}</div>
}

function Info({ label, value }: { label: string; value: React.ReactNode }) {
  return <div className="flex items-center justify-between gap-4 border-b border-slate-100 py-2.5 text-sm last:border-0 dark:border-white/10"><span className="text-slate-500">{label}</span><span className="max-w-48 truncate text-right font-medium">{value}</span></div>
}

function Action({ icon: Icon, label, active, tone, disabled, onClick }: { icon: any; label: string; active?: boolean; tone?: 'red'; disabled?: boolean; onClick?: () => void }) {
  return <button type="button" disabled={disabled} onClick={onClick} className={`inline-flex items-center gap-2 rounded-2xl border px-3 py-2 text-sm font-medium disabled:cursor-not-allowed disabled:opacity-50 ${active ? 'border-indigo-500 bg-indigo-500 text-white' : tone === 'red' ? 'border-red-200 text-red-600 dark:border-red-500/20' : 'border-slate-200 bg-white dark:border-white/10 dark:bg-zinc-900'}`}><Icon size={16} />{label}</button>
}

function PriorityBadge({ value }: { value: string }) {
  const tone = value === 'URGENT' ? 'bg-red-500/10 text-red-500' : value === 'HIGH' ? 'bg-amber-500/10 text-amber-500' : 'bg-indigo-500/10 text-indigo-500'
  return <span className={`rounded-full px-2 py-1 text-xs font-medium ${tone}`}>{value}</span>
}

function Sla({ label, value }: { label: string; value: string | null }) {
  const due = value ? new Date(value).getTime() - Date.now() : 0
  const tone = due < 0 ? 'text-red-500' : due < 6 * 36e5 ? 'text-amber-500' : 'text-emerald-500'
  return <div className="mb-3 flex items-center justify-between rounded-2xl bg-slate-50 p-3 text-sm dark:bg-white/5"><span className="flex items-center gap-2 text-slate-500"><Clock size={16} />{label}</span><span className={`font-semibold ${tone}`}>{value ? countdown(due) : '-'}</span></div>
}

function Avatar({ name }: { name: string }) {
  const initials = name.split(' ').map((part) => part[0]).join('').slice(0, 2).toUpperCase()
  return <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-slate-950 text-xs font-semibold text-white dark:bg-white dark:text-slate-950">{initials}</span>
}

function formatDate(value: string) {
  return new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))
}

function countdown(ms: number) {
  const abs = Math.abs(ms)
  const hours = Math.round(abs / 36e5)
  const text = hours < 24 ? `${hours}h` : `${Math.round(hours / 24)}d`
  return ms < 0 ? `${text} overdue` : text
}

function formatBytes(value: number) {
  if (value < 1024) return `${value} B`
  if (value < 1024 * 1024) return `${Math.round(value / 1024)} KB`
  return `${(value / 1024 / 1024).toFixed(1)} MB`
}

function errorMessage(error: unknown) {
  if (typeof error === 'object' && error && 'response' in error) {
    const response = (error as { response?: { data?: { error?: string } } }).response
    return response?.data?.error || 'Action failed'
  }
  return 'Action failed'
}
