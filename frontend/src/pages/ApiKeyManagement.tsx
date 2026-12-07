import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Copy, Eye, Key, Plus, Trash2, X } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import { EmptyState, PageHeader, SkeletonPanel } from '@/components/common'
import { api } from '@/lib/api'

interface ApiKey {
  id: string
  name: string
  keyPrefix: string
  scopes: string[]
  createdAt: string
  lastUsedAt: string | null
  expiresAt: string | null
}

interface GeneratedKey {
  id: string
  rawKey: string
  name: string
  scopes: string[]
  expiresAt: string | null
}

export default function ApiKeyManagement() {
  const [showNewKey, setShowNewKey] = useState(false)
  const [generatedKey, setGeneratedKey] = useState<GeneratedKey | null>(null)
  const [newKeyName, setNewKeyName] = useState('')
  const [visibleKeys, setVisibleKeys] = useState<string[]>([])
  const queryClient = useQueryClient()

  const { data: keys, isLoading } = useQuery<ApiKey[]>({ queryKey: ['api-keys'], queryFn: async () => (await api.get('/admin/api-keys')).data })
  const createKey = useMutation({
    mutationFn: async (name: string) => (await api.post('/admin/api-keys', { name, scopes: ['tickets:write', 'tickets:read'] })).data,
    onSuccess: (data) => {
      setGeneratedKey(data)
      setShowNewKey(false)
      setNewKeyName('')
      queryClient.invalidateQueries({ queryKey: ['api-keys'] })
    }
  })
  const revokeKey = useMutation({
    mutationFn: async (id: string) => api.delete(`/admin/api-keys/${id}`),
    onSuccess: () => {
      toast.success('API key revoked')
      queryClient.invalidateQueries({ queryKey: ['api-keys'] })
    }
  })

  const copyToClipboard = (text: string) => {
    navigator.clipboard.writeText(text)
    toast.success('Copied to clipboard')
  }

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Developer platform"
        title="API Keys"
        description="Create, reveal, copy, expire, and revoke keys for tenant-safe public API access."
        actions={<button onClick={() => setShowNewKey(true)} className="inline-flex items-center gap-2 rounded-2xl bg-primary-500 px-4 py-2.5 text-sm font-semibold text-white shadow-lg shadow-primary-500/20"><Plus size={16} /> Create key</button>}
      />
      {isLoading ? <SkeletonPanel /> : keys?.length ? (
        <div className="grid gap-4 lg:grid-cols-2">
          {keys.map((key) => {
            const visible = visibleKeys.includes(key.id)
            return (
              <div key={key.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-white/10 dark:bg-zinc-900">
                <div className="flex items-start justify-between gap-4">
                  <div className="flex gap-3">
                    <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-primary-500/10 text-primary-500"><Key size={20} /></div>
                    <div>
                      <h2 className="font-semibold">{key.name}</h2>
                      <p className="mt-1 font-mono text-sm text-slate-500">{key.keyPrefix}{visible ? '•••• visible preview' : '••••••••••••••••'}</p>
                    </div>
                  </div>
                  <div className="flex gap-1">
                    <button aria-label="Toggle key visibility" onClick={() => setVisibleKeys((items) => visible ? items.filter((id) => id !== key.id) : [...items, key.id])} className="rounded-xl p-2 text-slate-500 hover:bg-slate-100 dark:hover:bg-white/10"><Eye size={17} /></button>
                    <button aria-label="Revoke key" onClick={() => revokeKey.mutate(key.id)} className="rounded-xl p-2 text-red-500 hover:bg-red-50 dark:hover:bg-red-500/10"><Trash2 size={17} /></button>
                  </div>
                </div>
                <div className="mt-5 flex flex-wrap gap-2">
                  {key.scopes.map((scope) => <span key={scope} className="rounded-full bg-primary-500/10 px-2.5 py-1 text-xs font-medium text-primary-500">{scope}</span>)}
                </div>
                <div className="mt-5 grid gap-3 text-sm text-slate-500 sm:grid-cols-3 dark:text-slate-400">
                  <span>Created {new Date(key.createdAt).toLocaleDateString()}</span>
                  <span>Last used {key.lastUsedAt ? new Date(key.lastUsedAt).toLocaleDateString() : 'Never'}</span>
                  <span>Expires {key.expiresAt ? new Date(key.expiresAt).toLocaleDateString() : 'Never'}</span>
                </div>
              </div>
            )
          })}
        </div>
      ) : <EmptyState title="No API keys yet" description="Create a scoped key to connect production integrations." action={<button onClick={() => setShowNewKey(true)} className="rounded-2xl bg-primary-500 px-4 py-2 text-sm font-semibold text-white">Create first key</button>} />}

      <div className="rounded-2xl border border-slate-200 bg-slate-950 p-5 text-sm text-emerald-300 shadow-sm dark:border-white/10">
        <pre className="overflow-x-auto">{`curl -X POST https://api.yoursaas.com/api/v1/tickets \\
  -H "X-API-Key: sk_live_xxxxxxxxxxxxxxxx" \\
  -H "Content-Type: application/json" \\
  -d '{"title":"Billing Issue","priority":"HIGH"}'`}</pre>
      </div>

      {showNewKey && <Modal title="Create API Key" onClose={() => setShowNewKey(false)}>
        <input value={newKeyName} onChange={(event) => setNewKeyName(event.target.value)} placeholder="Production Webhook" className="h-12 w-full rounded-2xl border border-slate-200 bg-slate-50 px-4 text-sm outline-none focus:border-primary-500 dark:border-white/10 dark:bg-white/5" />
        <div className="mt-5 flex justify-end gap-2">
          <button onClick={() => setShowNewKey(false)} className="rounded-xl border border-slate-200 px-4 py-2 text-sm dark:border-white/10">Cancel</button>
          <button disabled={!newKeyName || createKey.isPending} onClick={() => createKey.mutate(newKeyName)} className="rounded-xl bg-primary-500 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">{createKey.isPending ? 'Creating...' : 'Create'}</button>
        </div>
      </Modal>}

      {generatedKey && <Modal title="Copy this key now" onClose={() => setGeneratedKey(null)}>
        <p className="text-sm text-amber-600 dark:text-amber-300">It will never be shown again.</p>
        <div className="mt-4 break-all rounded-2xl bg-slate-950 p-4 font-mono text-sm text-emerald-300">{generatedKey.rawKey}</div>
        <button onClick={() => copyToClipboard(generatedKey.rawKey)} className="mt-4 flex w-full items-center justify-center gap-2 rounded-2xl bg-slate-100 px-4 py-3 text-sm font-semibold dark:bg-white/10"><Copy size={16} /> Copy key</button>
      </Modal>}
    </div>
  )
}

function Modal({ title, children, onClose }: { title: string; children: React.ReactNode; onClose: () => void }) {
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-sm">
      <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-2xl dark:border-white/10 dark:bg-zinc-900">
        <div className="mb-5 flex items-center justify-between">
          <h2 className="text-lg font-semibold">{title}</h2>
          <button aria-label="Close" onClick={onClose} className="rounded-xl p-2 text-slate-500 hover:bg-slate-100 dark:hover:bg-white/10"><X size={18} /></button>
        </div>
        {children}
      </div>
    </div>
  )
}
