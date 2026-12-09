import { zodResolver } from '@hookform/resolvers/zod'
import { motion } from 'framer-motion'
import { useQuery } from '@tanstack/react-query'
import { isAxiosError } from 'axios'
import { ArrowRight, Building2, Eye, EyeOff, Loader2, Lock, LucideIcon, Mail, ShieldCheck, User, UserPlus } from 'lucide-react'
import React, { useEffect, useState } from 'react'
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

const forgotPasswordSchema = z.object({
  email: z.string().email('Enter a valid email')
})

const resetPasswordSchema = z.object({
  password: z.string().min(8, 'Use at least 8 characters'),
  confirmPassword: z.string().min(8, 'Confirm your new password')
}).refine((values) => values.password === values.confirmPassword, {
  path: ['confirmPassword'],
  message: 'Passwords do not match'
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
        <Icon className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500 dark:text-[#A9BDD0]" size={18} />
        <input
          ref={ref}
          {...props}
          className={`auth-field h-12 w-full rounded-2xl border pl-10 pr-10 text-sm outline-none transition ${
            error ? '!border-red-400' : ''
          }`}
        />
        {right && <div className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-600 dark:text-[#A9BDD0]">{right}</div>}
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
    <div className="mb-6 flex items-center gap-3 rounded-2xl border border-primary-200 bg-primary-50 p-3 text-sm text-primary-700 dark:border-primary-400/20 dark:bg-primary-500/10 dark:text-primary-200">
      <UserPlus size={18} className="shrink-0" />
      <span>
        Joining <span className="font-semibold">{invite.data.workspaceName}</span> as {invite.data.role}
      </span>
    </div>
  )
}

function AuthShell({ mode, children }: { mode: 'login' | 'signup' | 'simple'; children: React.ReactNode }) {
  return (
    <div className="auth-shell relative isolate grid min-h-screen overflow-hidden text-white transition-colors duration-300 lg:grid-cols-[1.05fr_0.95fr]">
      <div className="auth-orbit auth-orbit-one" aria-hidden="true" />
      <div className="auth-orbit auth-orbit-two" aria-hidden="true" />
      <div className="relative z-10 hidden p-10 lg:flex lg:flex-col lg:justify-between">
        <div className="relative flex items-center gap-3">
          <img src="/assets/nexora-logo.png" alt="Nexora" className="h-12 w-12 rounded-2xl object-contain" />
          <span className="text-xl font-semibold tracking-tight text-white">Nexora</span>
        </div>
        <div className="relative">
          <motion.div initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }} className="max-w-xl">
            <p className="mb-4 inline-flex rounded-full border border-mint/40 bg-white/10 px-3 py-1 text-sm text-white backdrop-blur">
              Secure workspace access
            </p>
            <h1 className="text-5xl font-semibold tracking-tight">{mode === 'signup' ? <>Launch a workspace that feels <span className="text-mint">ready for scale.</span></> : <>Welcome back to your <span className="text-mint">operating system.</span></>}</h1>
            <p className="mt-5 text-lg leading-8 text-white/85">
              Tickets, API keys, billing, analytics, and automation in one calm control plane.
            </p>
          </motion.div>
          <div className="mt-10 grid max-w-xl gap-3">
            {['JWT-secured authentication', 'Workspace-scoped operations', 'AI-assisted customer workflows'].map((item) => (
              <div key={item} className="flex items-center gap-3 rounded-2xl border border-white/20 bg-white/10 p-4 text-white shadow-sm backdrop-blur">
                <ShieldCheck className="text-mint" size={19} />
                <span className="text-sm font-medium text-white">{item}</span>
              </div>
            ))}
          </div>
        </div>
        <p className="relative text-sm text-white/70">© {new Date().getFullYear()} Nexora</p>
      </div>
      <div className="relative z-10 flex items-center justify-center px-4 py-10 sm:px-6 lg:px-10">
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
      <div className="w-full max-w-md rounded-2xl border border-white/70 bg-white p-8 text-deep-navy shadow-2xl shadow-deep-navy/25 dark:border-white/70 dark:bg-white dark:shadow-black/30">
        <h1 className="text-2xl font-semibold text-deep-navy">Sign in</h1>
        <p className="mt-2 text-sm text-slate-500">Use your account credentials to continue.</p>
        <InviteContextBanner redirect={redirect} />
        <form className="mt-8 space-y-4" onSubmit={handleSubmit(onSubmit)}>
          <Field icon={Mail} placeholder="Email" type="email" error={errors.email?.message} {...register('email')} />
          <Field icon={Lock} placeholder="Password" type={showPassword ? 'text' : 'password'} error={errors.password?.message} {...register('password')} right={<button type="button" aria-label="Toggle password" onClick={() => setShowPassword((value) => !value)}>{showPassword ? <EyeOff size={18} /> : <Eye size={18} />}</button>} />
          <div className="flex justify-end">
            <Link to="/forgot-password" className="text-sm font-medium text-primary-500">Forgot password?</Link>
          </div>
          <button disabled={isSubmitting} className="brand-gradient-label flex w-full items-center justify-center gap-2 rounded-2xl bg-brand-gradient px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-primary-500/25 transition hover:brightness-105 disabled:opacity-60">
            {isSubmitting ? <Loader2 className="animate-spin" size={18} /> : <>Sign in <ArrowRight size={18} /></>}
          </button>
        </form>
        <p className="mt-6 text-center text-sm text-slate-500">New here? <Link to={`/signup${redirect === '/dashboard' ? '' : `?redirect=${encodeURIComponent(redirect)}`}`} className="font-medium text-primary-500">Create an account</Link></p>
      </div>
    </AuthShell>
  )
}

export function SignupPage() {
  const [showPassword, setShowPassword] = useState(false)
  const [verificationEmail, setVerificationEmail] = useState('')
  const [isResending, setIsResending] = useState(false)
  const location = useLocation()
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.infer<typeof signupSchema>>({ resolver: zodResolver(signupSchema) })
  const redirect = getAuthRedirect(location)

  async function onSubmit(values: z.infer<typeof signupSchema>) {
    try {
      const response = await api.post('/auth/register-workspace', { ...values, redirect })
      setVerificationEmail(response.data.email)
      toast.success('Check your email to verify your account')
    } catch {
      toast.error('Signup failed', { description: 'Please review the details and try again.' })
    }
  }

  async function resendVerification() {
    if (!verificationEmail) return
    setIsResending(true)
    try {
      await api.post('/auth/resend-verification', { email: verificationEmail })
      toast.success('If eligible, a fresh verification link will be sent shortly')
    } catch {
      toast.error('Could not request another link', { description: 'Please try again in a few minutes.' })
    } finally {
      setIsResending(false)
    }
  }

  return (
    <AuthShell mode="signup">
      <div className="w-full max-w-lg rounded-2xl border border-white/70 bg-white p-8 text-deep-navy shadow-2xl shadow-deep-navy/25 dark:border-white/70 dark:bg-white dark:shadow-black/30">
        {verificationEmail ? (
          <div role="status" className="mt-6 rounded-2xl border border-primary-200 bg-primary-50 p-5 text-sm text-primary-900">
            <h1 className="text-2xl font-semibold">Verify your email</h1>
            <p className="mt-3">We sent a verification link to <strong>{verificationEmail}</strong>. Open it to activate your account, then sign in.</p>
            <p className="mt-2 text-primary-700">The link expires after 24 hours. Check your spam folder if it does not arrive.</p>
            <button type="button" disabled={isResending} onClick={resendVerification} className="mt-4 font-semibold text-primary-700 underline decoration-primary-300 underline-offset-4 disabled:opacity-60">
              {isResending ? 'Requesting…' : 'Resend verification email'}
            </button>
            <Link to={`/login${redirect === '/dashboard' ? '' : `?redirect=${encodeURIComponent(redirect)}`}`} className="mt-5 inline-flex font-semibold text-primary-600">Continue to sign in <ArrowRight size={17} className="ml-2" /></Link>
          </div>
        ) : <>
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
          <button disabled={isSubmitting} className="flex w-full items-center justify-center gap-2 rounded-2xl bg-primary-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-primary-500/25 disabled:opacity-60">
            {isSubmitting ? <Loader2 className="animate-spin" size={18} /> : <>Create workspace <ArrowRight size={18} /></>}
          </button>
        </form>
        <p className="mt-6 text-center text-sm text-slate-500">Already have an account? <Link to={`/login${redirect === '/dashboard' ? '' : `?redirect=${encodeURIComponent(redirect)}`}`} className="font-medium text-primary-500">Sign in</Link></p>
        </>}
      </div>
    </AuthShell>
  )
}

function getAuthRedirect(location: ReturnType<typeof useLocation>) {
  const queryRedirect = new URLSearchParams(location.search).get('redirect')
  const stateRedirect = (location.state as { from?: { pathname?: string; search?: string } } | null)?.from
  const redirect = queryRedirect || (stateRedirect ? `${stateRedirect.pathname ?? ''}${stateRedirect.search ?? ''}` : '')
  return safeRedirect(redirect) || '/dashboard'
}

function defaultLandingForRole(role?: string | null) {
  return role === 'OWNER' || role === 'ADMIN' ? '/dashboard' : '/tickets'
}

export function ForgotPasswordPage() {
  const [submitted, setSubmitted] = useState(false)
  const { register, handleSubmit, formState: { errors, isSubmitting } } =
    useForm<z.infer<typeof forgotPasswordSchema>>({ resolver: zodResolver(forgotPasswordSchema) })

  async function onSubmit(values: z.infer<typeof forgotPasswordSchema>) {
    try {
      await api.post('/auth/forgot-password', values)
      setSubmitted(true)
    } catch {
      toast.error('Could not send reset instructions', {
        description: 'Please try again in a moment.'
      })
    }
  }

  return (
    <AuthShell mode="simple">
      <div className="w-full max-w-md rounded-2xl border border-white/70 bg-white p-8 text-deep-navy shadow-2xl shadow-deep-navy/25 dark:border-white/70 dark:bg-white dark:shadow-black/30">
        <h1 className="text-2xl font-semibold">Forgot password</h1>
        {submitted ? (
          <>
            <p className="mt-2 text-sm text-slate-500">If an account exists for that email, reset instructions will be sent.</p>
            <Link to="/login" className="mt-8 flex w-full items-center justify-center rounded-2xl bg-primary-500 px-4 py-3 text-sm font-semibold text-white">Back to login</Link>
          </>
        ) : (
          <>
            <p className="mt-2 text-sm text-slate-500">Enter your email and we will send reset instructions if the account exists.</p>
            <form className="mt-8 space-y-4" onSubmit={handleSubmit(onSubmit)}>
              <Field icon={Mail} placeholder="Email address" type="email" autoComplete="email" error={errors.email?.message} {...register('email')} />
              <button disabled={isSubmitting} className="flex w-full items-center justify-center gap-2 rounded-2xl bg-primary-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-primary-500/25 disabled:opacity-60">
                {isSubmitting ? <Loader2 className="animate-spin" size={18} /> : <>Send instructions <ArrowRight size={18} /></>}
              </button>
            </form>
          </>
        )}
        <Link to="/login" className="mt-6 block text-center text-sm font-medium text-primary-500">Back to login</Link>
      </div>
    </AuthShell>
  )
}

export function ResetPasswordPage() {
  const [token] = useState(readPasswordResetToken)
  const navigate = useNavigate()
  useEffect(() => {
    const currentUrl = new URL(window.location.href)
    if (currentUrl.hash) {
      window.history.replaceState(window.history.state, '', `${currentUrl.pathname}${currentUrl.search}`)
    }
  }, [])
  const { register, handleSubmit, formState: { errors, isSubmitting } } =
    useForm<z.infer<typeof resetPasswordSchema>>({ resolver: zodResolver(resetPasswordSchema) })

  async function onSubmit(values: z.infer<typeof resetPasswordSchema>) {
    try {
      await api.post('/auth/reset-password', { token, password: values.password })
      toast.success('Password updated', { description: 'Sign in with your new password.' })
      navigate('/login', { replace: true })
    } catch (error: unknown) {
      const message = isAxiosError<{ message?: string; error?: string }>(error)
        ? error.response?.data?.message ?? error.response?.data?.error
        : undefined
      toast.error('Could not reset password', {
        description: message ?? 'This link may have expired. Request a new password reset link.'
      })
    }
  }

  return (
    <AuthShell mode="simple">
      <div className="w-full max-w-md rounded-2xl border border-white/70 bg-white p-8 text-deep-navy shadow-2xl shadow-deep-navy/25 dark:border-white/70 dark:bg-white dark:shadow-black/30">
        <h1 className="text-2xl font-semibold">Reset password</h1>
        <p className="mt-2 text-sm text-slate-500">Choose a new password for your account.</p>
        {!token ? (
          <p className="mt-8 rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">
            This reset link is incomplete. Request another reset link to continue.
          </p>
        ) : (
          <form className="mt-8 space-y-4" onSubmit={handleSubmit(onSubmit)}>
            <Field icon={Lock} placeholder="New password" type="password" autoComplete="new-password" error={errors.password?.message} {...register('password')} />
            <Field icon={Lock} placeholder="Confirm new password" type="password" autoComplete="new-password" error={errors.confirmPassword?.message} {...register('confirmPassword')} />
            <button disabled={isSubmitting} className="flex w-full items-center justify-center gap-2 rounded-2xl bg-primary-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-primary-500/25 disabled:opacity-60">
              {isSubmitting ? <Loader2 className="animate-spin" size={18} /> : <>Update password <ArrowRight size={18} /></>}
            </button>
          </form>
        )}
        <Link to="/login" className="mt-6 block text-center text-sm font-medium text-primary-500">Back to login</Link>
      </div>
    </AuthShell>
  )
}

function readPasswordResetToken() {
  const currentUrl = new URL(window.location.href)
  return new URLSearchParams(currentUrl.hash.replace(/^#/, '')).get('token')
    ?? currentUrl.searchParams.get('token')
    ?? ''
}

export function VerifyEmailPage() {
  const [params] = useSearchParams()
  const location = useLocation()
  const navigate = useNavigate()
  const [isSubmitting, setIsSubmitting] = useState(false)
  const signupToken = verificationTokenFromHash(location.hash)
  const email = params.get('email') ?? ''
  const redirect = safeRedirect(params.get('redirect'))
  const invitationToken = tokenFromRedirect(redirect)
  const isInvitation = Boolean(email && invitationToken)
  const token = isInvitation ? invitationToken : signupToken

  useEffect(() => {
    if (signupToken) window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search)
  }, [signupToken])

  async function continueAfterVerification() {
    if (!token || (isInvitation && !email)) {
      toast.error('Verification link is incomplete.')
      return
    }

    setIsSubmitting(true)
    try {
      await api.post('/auth/verify-email', { token })
      if (!isInvitation) {
        toast.success('Email verified. You can now sign in.')
        navigate(`/login${redirect ? `?redirect=${encodeURIComponent(redirect)}` : ''}`, { replace: true })
        return
      }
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
      <div className="w-full max-w-md rounded-2xl border border-white/70 bg-white p-8 text-deep-navy shadow-2xl shadow-deep-navy/25 dark:border-white/70 dark:bg-white dark:shadow-black/30">
        <h1 className="text-2xl font-semibold">Verify email</h1>
        <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">{isInvitation ? 'Confirm your email address to finish joining the workspace.' : 'Confirm your email address to activate your account.'}</p>
        {isInvitation && <InviteContextBanner redirect={redirect} />}
        <div className="mt-8 space-y-4">
          {email && <Field icon={Mail} value={email} readOnly placeholder="Email address" type="email" />}
          <button
            type="button"
            disabled={isSubmitting || !token || (isInvitation && !email)}
            onClick={continueAfterVerification}
            className="flex w-full items-center justify-center gap-2 rounded-2xl bg-primary-500 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-primary-500/25 disabled:opacity-60"
          >
            {isSubmitting ? (
              <>
                <Loader2 className="animate-spin" size={18} /> Finishing setup…
              </>
            ) : (
              <>Continue <ArrowRight size={18} /></>
            )}
          </button>
          {!token && (
            <p className="text-sm text-red-500">This verification link is missing its token. Request a fresh email link.</p>
          )}
        </div>
        <Link to="/login" className="mt-6 block text-center text-sm font-medium text-primary-500">Back to login</Link>
      </div>
    </AuthShell>
  )
}

export function verificationTokenFromHash(hash: string) {
  return new URLSearchParams(hash.replace(/^#/, '')).get('token') ?? ''
}

function safeRedirect(value: string | null) {
  if (!value || !value.startsWith('/')) return ''
  try {
    const url = new URL(value, window.location.origin)
    return url.origin === window.location.origin ? `${url.pathname}${url.search}${url.hash}` : ''
  } catch {
    return ''
  }
}

function tokenFromRedirect(redirect: string) {
  if (!redirect) return ''
  try {
    return new URLSearchParams(redirect.split('?')[1] ?? '').get('token') ?? ''
  } catch {
    return ''
  }
}
