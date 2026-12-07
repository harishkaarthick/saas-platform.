import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { isAxiosError } from 'axios'
import { CheckCircle2, Eye, EyeOff, Loader2, Mail, ShieldCheck, UserPlus, XCircle } from 'lucide-react'
import { FormEvent, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { toast } from 'sonner'
import { invitationApi } from '@/lib/api'
import { useAuthStore } from '@/store/auth'

export default function AcceptInvitePage() {
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [showConfirmPassword, setShowConfirmPassword] = useState(false)
  const [confirmingDecline, setConfirmingDecline] = useState(false)
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const authToken = useAuthStore((state) => state.token)
  const userEmail = useAuthStore((state) => state.userEmail)
  const setSessionFromAuthResponse = useAuthStore((state) => state.setSessionFromAuthResponse)
  const logout = useAuthStore((state) => state.logout)
  const redirect = `/accept-invite?token=${encodeURIComponent(token)}`

  const invite = useQuery({
    queryKey: ['invitation', token],
    queryFn: () => invitationApi.get(token),
    enabled: Boolean(token),
    retry: false
  })

  const accept = useMutation({
    mutationFn: (payload?: { password?: string }) => invitationApi.accept(token, payload),
    onSuccess: (data) => {
      if (!authToken) {
        logout()
        toast.success('Account created. Verify your email to finish joining.')
        navigate(`/verify-email?email=${encodeURIComponent(invitedEmail ?? '')}&redirect=${encodeURIComponent(redirect)}`)
        return
      }

      if (data.token && data.email) {
        setSessionFromAuthResponse({
          token: data.token,
          email: data.email,
          role: data.role,
          selectedWorkspaceId: data.workspaceId,
          selectedWorkspaceName: data.workspaceName
        })
      }
      queryClient.invalidateQueries({ queryKey: ['organization'] })
      queryClient.invalidateQueries({ queryKey: ['organization-members'] })
      queryClient.invalidateQueries({ queryKey: ['organization-invites'] })
      toast.success('Invitation accepted successfully.')
      navigate('/workspace')
    },
    onError: (error: unknown) => {
      const message = isAxiosError<{ error?: string }>(error) ? error.response?.data?.error ?? 'Could not accept this invitation.' : 'Could not accept this invitation.'
      toast.error(message)
      if (isAxiosError(error) && error.response?.status === 409 && String(message).toLowerCase().includes('already exists')) {
        navigate(`/login?redirect=${encodeURIComponent(redirect)}`)
      }
    }
  })

  const decline = useMutation({
    mutationFn: () => invitationApi.decline(token),
    onSuccess: () => {
      toast.success('Invitation declined.')
      navigate('/login')
    },
    onError: (error: unknown) => {
      toast.error(isAxiosError<{ error?: string }>(error) ? error.response?.data?.error ?? 'Could not decline this invitation.' : 'Could not decline this invitation.')
    }
  })

  const status = isAxiosError(invite.error) ? invite.error.response?.status : undefined
  const errorMessage = isAxiosError<{ error?: string }>(invite.error) ? invite.error.response?.data?.error : undefined
  const invitedEmail = invite.data?.email
  const signedInAsWrongEmail = Boolean(authToken && userEmail && invitedEmail && userEmail.toLowerCase() !== invitedEmail.toLowerCase())

  function submitNewAccount(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (password.length < 8) {
      toast.error('Use at least 8 characters for your password.')
      return
    }
    if (password !== confirmPassword) {
      toast.error('Passwords do not match.')
      return
    }
    accept.mutate({ password })
  }

  if (!token) {
    return <InviteState title="Invitation link is incomplete" description="The invite token is missing from this link." tone="error" />
  }

  return (
    <div className="min-h-screen bg-slate-50 px-4 py-10 text-slate-950 dark:bg-zinc-950 dark:text-white sm:px-6">
      <div className="mx-auto flex min-h-[calc(100vh-5rem)] max-w-5xl items-center justify-center">
        <div className="grid w-full overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl shadow-slate-200/70 dark:border-white/10 dark:bg-zinc-900 dark:shadow-black/30 lg:grid-cols-[0.9fr_1.1fr]">
          <div className="bg-slate-950 p-8 text-white">
            <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-primary-500">
              <UserPlus size={22} />
            </div>
            <h1 className="mt-8 text-3xl font-semibold">You've been invited</h1>
            <p className="mt-4 text-sm leading-6 text-slate-300">
              Join the workspace with the role assigned by the administrator. Invitation links are single-use and expire after 7 days.
            </p>
            <div className="mt-8 rounded-2xl border border-white/10 bg-white/5 p-4">
              <div className="flex items-center gap-3 text-sm text-slate-300">
                <ShieldCheck size={18} className="text-emerald-300" />
                Email must match the invited address
              </div>
            </div>
          </div>

          <div className="p-8">
            {invite.isLoading ? (
              <div className="space-y-4">
                <div className="h-5 w-32 animate-pulse rounded bg-slate-200 dark:bg-white/10" />
                <div className="h-10 w-64 animate-pulse rounded bg-slate-200 dark:bg-white/10" />
                <div className="grid gap-3 sm:grid-cols-2">
                  <div className="h-24 animate-pulse rounded-2xl bg-slate-100 dark:bg-white/10" />
                  <div className="h-24 animate-pulse rounded-2xl bg-slate-100 dark:bg-white/10" />
                </div>
              </div>
            ) : invite.isError ? (
              <InviteState title={titleForError(status, errorMessage)} description={descriptionForError(status, errorMessage)} tone="error" />
            ) : invite.data ? (
              <div>
                <p className="text-sm font-medium text-primary-500">Workspace invitation</p>
                <h2 className="mt-2 text-2xl font-semibold">{invite.data.workspaceName}</h2>
                <div className="mt-6 grid gap-3 sm:grid-cols-2">
                  <Info label="Workspace" value={invite.data.workspaceName} />
                  <Info label="Role" value={invite.data.role} />
                  <Info label="Email" value={invite.data.email} />
                  <Info label="Expires" value={formatDate(invite.data.expiresAt)} />
                </div>

                {signedInAsWrongEmail && (
                  <div className="mt-6 rounded-2xl border border-red-200 bg-red-50 p-4 text-sm text-red-700 dark:border-red-500/20 dark:bg-red-500/10 dark:text-red-200">
                    <p>This invite is for {invite.data.email}, but you are signed in as {userEmail}. Sign in with the invited email to accept it.</p>
                    <button
                      type="button"
                      onClick={logout}
                      className="mt-3 rounded-xl border border-red-200 px-3 py-2 text-xs font-semibold text-red-700 transition hover:bg-red-100 dark:border-red-400/30 dark:text-red-100 dark:hover:bg-red-500/10"
                    >
                      Sign out and continue
                    </button>
                  </div>
                )}

                <div className="mt-8 flex flex-col gap-3 sm:flex-row">
                  {authToken ? (
                    <button
                      disabled={accept.isPending || signedInAsWrongEmail}
                      onClick={() => accept.mutate(undefined)}
                      className="inline-flex items-center justify-center gap-2 rounded-2xl bg-primary-500 px-5 py-3 text-sm font-semibold text-white disabled:opacity-50"
                    >
                      {accept.isPending ? <Loader2 className="animate-spin" size={18} /> : <CheckCircle2 size={18} />}
                      Accept invitation
                    </button>
                  ) : (
                    <div className="w-full">
                      {invite.data.accountExists ? (
                        <div className="rounded-2xl border border-slate-200 bg-slate-50 p-4 dark:border-white/10 dark:bg-white/5">
                          <p className="text-sm font-medium">An account already exists for {invite.data.email}</p>
                          <p className="mt-2 text-sm leading-6 text-slate-500 dark:text-slate-400">
                            Sign in with that email first, then this invite will continue automatically.
                          </p>
                          <Link to={`/login?redirect=${encodeURIComponent(redirect)}`} className="mt-4 inline-flex items-center justify-center gap-2 rounded-2xl bg-primary-500 px-5 py-3 text-sm font-semibold text-white">
                            Sign in to accept
                          </Link>
                        </div>
                      ) : (
                        <>
                          <Link to={`/login?redirect=${encodeURIComponent(redirect)}`} className="inline-flex items-center justify-center gap-2 rounded-2xl bg-primary-500 px-5 py-3 text-sm font-semibold text-white">
                            Sign in to accept
                          </Link>
                          <form onSubmit={submitNewAccount} className="mt-5 rounded-2xl border border-slate-200 bg-slate-50 p-4 dark:border-white/10 dark:bg-white/5">
                            <label className="text-sm font-medium" htmlFor="invite-password">Create an account for {invite.data.email}</label>
                            <div className="relative mt-3">
                              <input
                                id="invite-password"
                                type={showPassword ? 'text' : 'password'}
                                value={password}
                                onChange={(event) => setPassword(event.target.value)}
                                placeholder="Choose a password"
                                className="h-11 w-full rounded-2xl border border-slate-200 bg-white px-4 pr-10 text-sm outline-none transition focus:border-primary-500 focus:ring-4 focus:ring-primary-500/10 dark:border-white/10 dark:bg-zinc-950"
                              />
                              <button
                                type="button"
                                aria-label={showPassword ? 'Hide password' : 'Show password'}
                                onClick={() => setShowPassword((value) => !value)}
                                className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400"
                              >
                                {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                              </button>
                            </div>
                            <div className="relative mt-3">
                              <input
                                id="invite-confirm-password"
                                type={showConfirmPassword ? 'text' : 'password'}
                                value={confirmPassword}
                                onChange={(event) => setConfirmPassword(event.target.value)}
                                placeholder="Confirm password"
                                className="h-11 w-full rounded-2xl border border-slate-200 bg-white px-4 pr-10 text-sm outline-none transition focus:border-primary-500 focus:ring-4 focus:ring-primary-500/10 dark:border-white/10 dark:bg-zinc-950"
                              />
                              <button
                                type="button"
                                aria-label={showConfirmPassword ? 'Hide password' : 'Show password'}
                                onClick={() => setShowConfirmPassword((value) => !value)}
                                className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400"
                              >
                                {showConfirmPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                              </button>
                            </div>
                            {confirmPassword.length > 0 && password !== confirmPassword && (
                              <p className="mt-2 text-xs text-red-500">Passwords do not match.</p>
                            )}
                            <button
                              disabled={accept.isPending}
                              className="mt-3 inline-flex items-center justify-center gap-2 rounded-2xl border border-slate-200 px-5 py-3 text-sm font-semibold dark:border-white/10"
                            >
                              {accept.isPending ? <Loader2 className="animate-spin" size={18} /> : <UserPlus size={18} />}
                              Create account and join
                            </button>
                          </form>
                        </>
                      )}
                    </div>
                  )}
                  {confirmingDecline ? (
                    <div className="inline-flex items-center gap-2">
                      <button
                        type="button"
                        disabled={decline.isPending}
                        onClick={() => decline.mutate()}
                        className="inline-flex items-center justify-center gap-2 rounded-2xl border border-red-300 px-5 py-3 text-sm font-semibold text-red-600 dark:border-red-400/30 dark:text-red-300 disabled:opacity-50"
                      >
                        {decline.isPending ? <Loader2 className="animate-spin" size={18} /> : null}
                        Really decline?
                      </button>
                      <button
                        type="button"
                        disabled={decline.isPending}
                        onClick={() => setConfirmingDecline(false)}
                        className="inline-flex items-center justify-center rounded-2xl border border-slate-200 px-5 py-3 text-sm font-semibold dark:border-white/10"
                      >
                        Cancel
                      </button>
                    </div>
                  ) : (
                    <button
                      type="button"
                      onClick={() => setConfirmingDecline(true)}
                      className="inline-flex items-center justify-center rounded-2xl border border-slate-200 px-5 py-3 text-sm font-semibold dark:border-white/10"
                    >
                      Decline
                    </button>
                  )}
                </div>
              </div>
            ) : null}
          </div>
        </div>
      </div>
    </div>
  )
}

function Info({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-2xl border border-slate-200 bg-slate-50 p-4 dark:border-white/10 dark:bg-white/5">
      <p className="text-xs font-medium uppercase text-slate-400">{label}</p>
      <p className="mt-2 break-words text-sm font-semibold">{value}</p>
    </div>
  )
}

function InviteState({ title, description, tone }: { title: string; description: string; tone: 'error' | 'success' }) {
  const Icon = tone === 'success' ? CheckCircle2 : XCircle
  return (
    <div className="py-8 text-center">
      <div className={`mx-auto flex h-14 w-14 items-center justify-center rounded-2xl ${tone === 'success' ? 'bg-emerald-500/10 text-emerald-500' : 'bg-red-500/10 text-red-500'}`}>
        <Icon size={26} />
      </div>
      <h2 className="mt-5 text-xl font-semibold">{title}</h2>
      <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-slate-500 dark:text-slate-400">{description}</p>
      <Link to="/login" className="mt-6 inline-flex items-center gap-2 rounded-2xl border border-slate-200 px-4 py-2.5 text-sm font-semibold dark:border-white/10">
        <Mail size={16} />
        Go to login
      </Link>
    </div>
  )
}

function titleForError(status?: number, message?: string) {
  if (status === 404) return 'Invitation not found'
  if (status === 409 && message?.toLowerCase().includes('declined')) return 'Invitation declined'
  if (status === 409) return 'Invitation already accepted'
  if (status === 410 && message?.toLowerCase().includes('revoked')) return 'Invitation revoked'
  if (status === 410) return 'Invitation expired'
  return 'Invitation unavailable'
}

function descriptionForError(status?: number, message?: string) {
  if (status === 404) return 'This invite link does not match an active invitation.'
  if (status === 409 && message?.toLowerCase().includes('declined')) return 'You declined this invitation. Ask the workspace administrator to resend it if you need access.'
  if (status === 409) return 'This invitation has already been used.'
  if (status === 410 && message?.toLowerCase().includes('revoked')) return 'This invitation was revoked by a workspace administrator.'
  if (status === 410) return 'This invitation has expired. Ask the workspace administrator to resend it.'
  return message ?? 'Please ask the workspace administrator for a fresh invitation link.'
}

function formatDate(value: string) {
  return new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))
}
