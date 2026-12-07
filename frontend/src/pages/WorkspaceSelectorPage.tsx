import { useMutation, useQuery } from '@tanstack/react-query'
import { ArrowRight, Building2, Loader2, LogOut } from 'lucide-react'
import { useEffect } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { toast } from 'sonner'
import { api } from '@/lib/api'
import { useAuthStore, WorkspaceMembership } from '@/store/auth'

type SelectWorkspaceResponse = {
  token: string
  userId: string
  selectedWorkspaceId: string
  selectedWorkspaceName: string
  role: string
}

export default function WorkspaceSelectorPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const memberships = useAuthStore((state) => state.memberships)
  const setMemberships = useAuthStore((state) => state.setMemberships)
  const setWorkspaceSelection = useAuthStore((state) => state.setWorkspaceSelection)
  const logout = useAuthStore((state) => state.logout)
  const redirect = getRedirect(location)

  const workspaceQuery = useQuery({
    queryKey: ['workspaces'],
    queryFn: async () => (await api.get<WorkspaceMembership[]>('/v1/workspaces')).data,
    initialData: memberships,
    retry: false
  })

  useEffect(() => {
    if (workspaceQuery.data?.length) {
      setMemberships(workspaceQuery.data)
    }
  }, [setMemberships, workspaceQuery.data])

  const selectWorkspace = useMutation({
    mutationFn: async (workspaceId: string) => (await api.post<SelectWorkspaceResponse>(`/v1/workspaces/${workspaceId}/select`)).data,
    onSuccess: (data) => {
      setWorkspaceSelection({
        token: data.token,
        email: useAuthStore.getState().userEmail ?? '',
        role: data.role,
        selectedWorkspaceId: data.selectedWorkspaceId,
        selectedWorkspaceName: data.selectedWorkspaceName
      })
      toast.success('Workspace selected')
      navigate(redirect)
    },
    onError: () => toast.error('Could not switch workspace')
  })

  const workspaces = workspaceQuery.data ?? memberships

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4 py-10 text-slate-950 dark:bg-zinc-950 dark:text-white">
      <div className="w-full max-w-xl rounded-2xl border border-slate-200 bg-white p-8 shadow-2xl shadow-slate-200/60 dark:border-white/10 dark:bg-zinc-900 dark:shadow-black/30">
        <div className="flex items-start justify-between gap-4">
          <div>
            <h1 className="text-2xl font-semibold">Choose workspace</h1>
            <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">Select where you want to work.</p>
          </div>
          <button onClick={logout} className="inline-flex h-10 w-10 items-center justify-center rounded-full border border-slate-200 text-slate-500 dark:border-white/10" aria-label="Log out">
            <LogOut size={18} />
          </button>
        </div>

        <div className="mt-8 space-y-3">
          {workspaceQuery.isLoading ? (
            <div className="flex items-center gap-2 text-sm text-slate-500">
              <Loader2 className="animate-spin" size={16} />
              Loading workspaces
            </div>
          ) : workspaces.length ? (
            workspaces.map((workspace) => (
              <button
                key={workspace.workspaceId}
                disabled={selectWorkspace.isPending}
                onClick={() => selectWorkspace.mutate(workspace.workspaceId)}
                className="flex w-full items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-slate-50 p-4 text-left transition hover:border-primary-300 hover:bg-white disabled:opacity-60 dark:border-white/10 dark:bg-white/5 dark:hover:bg-white/10"
              >
                <span className="flex min-w-0 items-center gap-3">
                  <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-primary-500 text-white">
                    <Building2 size={19} />
                  </span>
                  <span className="min-w-0">
                    <span className="block truncate text-sm font-semibold">{workspace.workspaceName}</span>
                    <span className="mt-1 block text-xs uppercase text-slate-500">{workspace.role}</span>
                  </span>
                </span>
                <ArrowRight size={18} className="shrink-0 text-slate-400" />
              </button>
            ))
          ) : (
            <p className="rounded-2xl border border-slate-200 bg-slate-50 p-4 text-sm text-slate-500 dark:border-white/10 dark:bg-white/5">
              This account does not belong to a workspace yet.
            </p>
          )}
        </div>
      </div>
    </div>
  )
}

function getRedirect(location: ReturnType<typeof useLocation>) {
  const redirect = new URLSearchParams(location.search).get('redirect') ?? '/dashboard'
  return redirect.startsWith('/') ? redirect : '/dashboard'
}
