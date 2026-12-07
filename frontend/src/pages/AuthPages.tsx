import { zodResolver } from '@hookform/resolvers/zod'
import { motion } from 'framer-motion'
import { useQuery } from '@tanstack/react-query'
import { isAxiosError } from 'axios'
import { ArrowRight, Building2, Eye, EyeOff, Loader2, Lock, LucideIcon, Mail, ShieldCheck, Sparkles, User, UserPlus } from 'lucide-react'
import React, { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { toast } from 'sonner'
import { z } from 'zod'
import { api, invitationApi } from '@/lib/api'
import { useAuthStore } from '@/store/auth'

const loginSchema = z.object({
  email: z.string().email('Enter a valid email'),
  password: z.string().min(1, 'Password is required')
})

const signupSchema = z.object({
  tenantName: z.string().min(1, 'Workspace name is required'),
  email: z.string().email('Enter a valid email'),
  password: z.string().min(8, 'Use at least 8 characters'),
  firstName: z.string().optional(),
  lastName: z.string().optional()
})

type FieldProps = React.InputHTMLAttributes<HTMLInputElement> & {
  icon: LucideIcon
  error?: string
  right?: React.ReactNode
}

const Field = React.forwardRef<HTMLInputElement, FieldProps>(function Field(
  { icon: Icon, error, right, ...props },
  ref
) {
  return (
    <label className="block">
      <div className="relative">
        <Icon className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={18} />
        <input
          ref={ref}
          {...props}
          className={`h-12 w-full rounded-2xl border bg-slate-50 pl-10 pr-10 text-sm outline-none transition focus:border-indigo-500 focus:ring-4 focus:ring-indigo-500/10 dark:bg-white/5 ${
            error ? 'border-red-400' : 'border-slate-200 dark:border-white/10'
          }`}
        />
        {right && <div className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400">{right}</div>}
      </div>
      {error && <p className="mt-1.5 text-xs text-red-500">{error}</p>}
    </label>
  )
})

function InviteContextBanner({ redirect }: { redirect: string }) {
  const token = tokenFromRedirect(redirect)
  const invite = useQuery({
    queryKey: ['invitation-context', token],
    queryFn: () => invitationApi.get(token),
    enabled: Boolean(token),
    retry: false
  })

  if (!token || !invite.data) return null

  return (
    <div className="mb-6 flex items-center gap-3 rounded-2xl border border-indigo-200 bg-indigo-50 p-3 text-sm text-indigo-700 dark:border-indigo-400/20 dark:bg-indigo-500/10 dark:text-indigo-200">
      <UserPlus size={18} className="shrink-0" />
      <span>
        Joining <span className="font-semibold">{invite.data.workspaceName}</span> as {invite.data.role}
      </span>
    </div>
  )
}

function AuthShell({ mode, children }: { mode: 'login' | 'signup' | 'simple'; children: React.ReactNode }) {
  return (
    <div className="grid min-h-screen bg-[#F8FAFC] text-slate-950 transition-colors duration-300 dark:bg-[#09090B] dark:text-white lg:grid-cols-[1.05fr_0.95fr]">
      <div className="relative hidden overflow-hidden p-10 lg:flex lg:flex-col lg:justify-between">
        <div className="absolute inset-0 bg-[radial-gradient(circle_at_25%_20%,rgba(99,102,241,0.35),transparent_28%),radial-gradient(circle_at_70%_70%,rgba(16,185,129,0.2),transparent_28%)]" />
        <div className="relative flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-indigo-500 text-white shadow-lg shadow-indigo-500/30">
            <Sparkles size={20} />
          </div>
          <span className="font-semibold">Apex SaaS</span>
        </div>
        <div className="relative">
          <motion.div initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }} className="max-w-xl">
            <p className="mb-4 inline-flex rounded-full border border-white/60 bg-white/60 px-3 py-1 text-sm text-indigo-600 backdrop-blur dark:border-white/10 dark:bg-white/10 dark:text-indigo-200">
              Secure workspace access
            </p>
            <h1 className="text-5xl font-semibold tracking-tight">{mode === 'signup' ? 'Launch a workspace that feels ready for scale.' : 'Welcome back to your operating system.'}</h1>
            <p className="mt-5 text-lg leading-8 text-slate-600 dark:text-slate-300">
              Tickets, API keys, billing, analytics, and automation in one calm control plane.
            </p>
          </motion.div>
          <div className="mt-10 grid max-w-xl gap-3">
            {['JWT-secured authentication', 'Workspace-scoped operations', 'AI-assisted customer workflows'].map((item) => (
              <div key={item} className="flex items-center gap-3 rounded-2xl border border-white/70 bg-white/70 p-4 shadow-sm backdrop-blur dark:border-white/10 dark:bg-white/10">
                <ShieldCheck className="text-emerald-500" size={19} />
                <span className="text-sm font-medium">{item}</span>
              </div>
            ))}
          </div>
        </div>
        <p className="relative text-sm text-slate-500 dark:text-slate-400">© {new Date().getFullYear()} Apex SaaS</p>
      </div>
      <div className="flex items-center justify-center px-4 py-10 sm:px-6 lg:px-10">
        {children}
      </div>
    </div>
  )
}

export function LoginPage() {
  const [showPassword, setShowPassword] = useState(false)
  const navigate = useNavigate()
  const location = useLocation()
  const setSessionFromAuthResponse = useAuthStore((state) => state.setSessionFromAuthResponse)
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.infer<typeof loginSchema>>({ resolver: zodResolver(loginSchema) })
  const redirect = getAuthRedirect(location)

  async function onSubmit(values: z.infer<typeof loginSchema>) {
    try {
      const response = await api.post('/auth/login', values)
      const needsWorkspaceSelection = setSessionFromAuthResponse(response.data)
      toast.success('Welcome back')
      const queryRedirect = new URLSearchParams(location.search).get('redirect')
      const landing = queryRedirect ? redirect : defaultLandingForRole(response.data.role)
      navigate(needsWorkspaceSelection ? `/select-workspace?redirect=${encodeURIComponent(landing)}` : landing)
    } catch (error: unknown) {
      const message = isAxiosError<{ error?: string }>(error) ? error.response?.data?.error : undefined
      toast.error('Login failed', { description: message ?? 'Check your email and password.' })
    }
  }

  return (
    <AuthShell mode="login">
      <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-8 shadow-2xl shadow-slate-200/60 dark:border-white/10 dark:bg-zinc-900 dark:shadow-black/30">
        <h1 className="text-2xl font-semibold">Sign in</h1>
        <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">Use your account credentials to continue.</p>
        <InviteContextBanner redirect={redirect} />
        <form className="mt-8 space-y-4" onSubmit={handleSubmit(onSubmit)}>
          <Field icon={Mail} placeholder="Email" type="email" error={errors.email?.message} {...register('email')} />
          <Field icon={Lock} placeholder="Password" type={showPassword ? 'text' : 'password'} error={errors.password?.message} {...register('password')} right={<button type="button" aria-label="Toggle password" onClick={() => setShowPassword((value) => !value)}>{showPassword ? <EyeOff size={18} /> : <Eye size={18} />}</button>} />
          <div className="flex justify-end">
            <Link to="/forgot-password" className="text-sm font-medium text-indigo-500">Forgot password?</Link>
          </div>
          <button disabled={isSubmitting} className="flex w-full items-center justify-center gap-2 rounded-2xl bg-indigo-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-indigo-500/25 disabled:opacity-60">
            {isSubmitting ? <Loader2 className="animate-spin" size={18} /> : <>Sign in <ArrowRight size={18} /></>}
          </button>
        </form>
        <p className="mt-6 text-center text-sm text-slate-500">New here? <Link to={`/signup${redirect === '/dashboard' ? '' : `?redirect=${encodeURIComponent(redirect)}`}`} className="font-medium text-indigo-500">Create an account</Link></p>
      </div>
    </AuthShell>
  )
}

export function SignupPage() {
  const [showPassword, setShowPassword] = useState(false)
  const navigate = useNavigate()
  const location = useLocation()
  const setSessionFromAuthResponse = useAuthStore((state) => state.setSessionFromAuthResponse)
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.infer<typeof signupSchema>>({ resolver: zodResolver(signupSchema) })
  const redirect = getAuthRedirect(location)

  async function onSubmit(values: z.infer<typeof signupSchema>) {
    try {
      const response = await api.post('/auth/register-workspace', values)
      setSessionFromAuthResponse(response.data)
      toast.success('Workspace created')
      navigate(redirect)
    } catch {
      toast.error('Signup failed', { description: 'Please review the details and try again.' })
    }
  }

  return (
    <AuthShell mode="signup">
      <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-8 shadow-2xl shadow-slate-200/60 dark:border-white/10 dark:bg-zinc-900 dark:shadow-black/30">
        <h1 className="text-2xl font-semibold">Create workspace</h1>
        <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">Start with a secure workspace and owner account.</p>
        <form className="mt-8 grid gap-4" onSubmit={handleSubmit(onSubmit)}>
          <Field icon={Building2} placeholder="Workspace name" error={errors.tenantName?.message} {...register('tenantName')} />
          <Field icon={Mail} placeholder="Email" type="email" error={errors.email?.message} {...register('email')} />
          <Field icon={Lock} placeholder="Password" type={showPassword ? 'text' : 'password'} error={errors.password?.message} {...register('password')} right={<button type="button" aria-label="Toggle password" onClick={() => setShowPassword((value) => !value)}>{showPassword ? <EyeOff size={18} /> : <Eye size={18} />}</button>} />
          <div className="grid gap-4 sm:grid-cols-2">
            <Field icon={User} placeholder="First name" {...register('firstName')} />
            <Field icon={User} placeholder="Last name" {...register('lastName')} />
          </div>
          <button disabled={isSubmitting} className="flex w-full items-center justify-center gap-2 rounded-2xl bg-indigo-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-indigo-500/25 disabled:opacity-60">
            {isSubmitting ? <Loader2 className="animate-spin" size={18} /> : <>Create workspace <ArrowRight size={18} /></>}
          </button>
        </form>
        <p className="mt-6 text-center text-sm text-slate-500">Already have an account? <Link to={`/login${redirect === '/dashboard' ? '' : `?redirect=${encodeURIComponent(redirect)}`}`} className="font-medium text-indigo-500">Sign in</Link></p>
      </div>
    </AuthShell>
  )
}

function getAuthRedirect(location: ReturnType<typeof useLocation>) {
  const queryRedirect = new URLSearchParams(location.search).get('redirect')
  const stateRedirect = (location.state as { from?: { pathname?: string; search?: string } } | null)?.from
  const redirect = queryRedirect || (stateRedirect ? `${stateRedirect.pathname ?? ''}${stateRedirect.search ?? ''}` : '')
  return redirect && redirect.startsWith('/') ? redirect : '/dashboard'
}

function defaultLandingForRole(role?: string | null) {
  return role === 'OWNER' || role === 'ADMIN' ? '/dashboard' : '/tickets'
}

export function SimpleAuthPage({ title, description }: { title: string; description: string }) {
  return (
    <AuthShell mode="simple">
      <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-8 shadow-2xl shadow-slate-200/60 dark:border-white/10 dark:bg-zinc-900 dark:shadow-black/30">
        <h1 className="text-2xl font-semibold">{title}</h1>
        <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">{description}</p>
        <div className="mt-8 space-y-4">
          <Field icon={Mail} placeholder="Email address" type="email" />
          <button className="flex w-full items-center justify-center gap-2 rounded-2xl bg-indigo-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-indigo-500/25">
            Continue <ArrowRight size={18} />
          </button>
        </div>
        <Link to="/login" className="mt-6 block text-center text-sm font-medium text-indigo-500">Back to login</Link>
      </div>
    </AuthShell>
  )
}

export function VerifyEmailPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const [isSubmitting, setIsSubmitting] = useState(false)
  const email = params.get('email') ?? ''
  const redirect = safeRedirect(params.get('redirect'))
  const token = tokenFromRedirect(redirect)

  async function continueAfterVerification() {
    if (!email || !token) {
      toast.error('Verification link is incomplete.')
      return
    }

    setIsSubmitting(true)
    try {
      await api.post('/auth/verify-email', { email })
      const response = await invitationApi.accept(token)
      if (!response.token || !response.email) {
        throw new Error('Invitation acceptance did not return a session.')
      }
      useAuthStore.getState().setSessionFromAuthResponse({
        token: response.token,
        email: response.email,
        role: response.role,
        selectedWorkspaceId: response.workspaceId,
        selectedWorkspaceName: response.workspaceName
      })
      toast.success('Email verified. Welcome to the workspace.')
      navigate('/workspace', { replace: true })
    } catch (error: unknown) {
      const message = isAxiosError<{ error?: string }>(error) ? error.response?.data?.error : undefined
      toast.error('Could not continue', {
        description: message ?? 'Please try again or ask the workspace administrator for a fresh invitation.'
      })
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <AuthShell mode="simple">
      <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-8 shadow-2xl shadow-slate-200/60 dark:border-white/10 dark:bg-zinc-900 dark:shadow-black/30">
        <h1 className="text-2xl font-semibold">Verify email</h1>
        <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">Confirm your email address to finish joining the workspace.</p>
        <InviteContextBanner redirect={redirect} />
        <div className="mt-8 space-y-4">
          <Field icon={Mail} value={email} readOnly placeholder="Email address" type="email" />
          <button
            type="button"
            disabled={isSubmitting || !email || !token}
            onClick={continueAfterVerification}
            className="flex w-full items-center justify-center gap-2 rounded-2xl bg-indigo-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-indigo-500/25 disabled:opacity-60"
          >
            {isSubmitting ? (
              <>
                <Loader2 className="animate-spin" size={18} /> Finishing setup…
              </>
            ) : (
              <>Continue <ArrowRight size={18} /></>
            )}
          </button>
          {(!email || !token) && (
            <p className="text-sm text-red-500">This verification link is missing required invitation details.</p>
          )}
        </div>
        <Link to="/login" className="mt-6 block text-center text-sm font-medium text-indigo-500">Back to login</Link>
      </div>
    </AuthShell>
  )
}

function safeRedirect(value: string | null) {
  return value && value.startsWith('/') ? value : ''
}

function tokenFromRedirect(redirect: string) {
  if (!redirect) return ''
  try {
    return new URLSearchParams(redirect.split('?')[1] ?? '').get('token') ?? ''
  } catch {
    return ''
  }
}
