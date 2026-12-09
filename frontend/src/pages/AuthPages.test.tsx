// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({ post: vi.fn(), toastSuccess: vi.fn(), toastError: vi.fn() }))
vi.mock('@/lib/api', () => ({ api: { post: mocks.post }, invitationApi: { get: vi.fn(), accept: vi.fn() } }))
vi.mock('sonner', () => ({ toast: { success: mocks.toastSuccess, error: mocks.toastError } }))

import { VerifyEmailPage } from './AuthPages'
import { verificationTokenFromHash } from '@/lib/verification'

describe('verification email flow', () => {
  let host: HTMLDivElement
  let root: Root

  beforeEach(() => {
    window.history.replaceState({}, '', '/')
    mocks.post.mockReset()
    mocks.toastSuccess.mockReset()
    mocks.toastError.mockReset()
    host = document.createElement('div')
    document.body.append(host)
    root = createRoot(host)
  })

  afterEach(async () => {
    await act(async () => root.unmount())
    host.remove()
  })

  async function renderVerification(url: string) {
    window.history.replaceState({}, '', url)
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    await act(async () => {
      root.render(
        <QueryClientProvider client={queryClient}>
          <BrowserRouter>
            <Routes>
              <Route path="/verify-email" element={<VerifyEmailPage />} />
              <Route path="/login" element={<div>Login page</div>} />
            </Routes>
          </BrowserRouter>
        </QueryClientProvider>
      )
    })
  }

  it('extracts a token from the hash and rejects an empty hash', () => {
    expect(verificationTokenFromHash('#token=dummy-verification-token')).toBe('dummy-verification-token')
    expect(verificationTokenFromHash('')).toBe('')
  })

  it('keeps tokenless signup and invitation links from calling the API', async () => {
    await renderVerification('/verify-email?redirect=%2Faccept-invite%3Ftoken%3Ddummy-invitation-token')
    const button = Array.from(host.querySelectorAll('button')).find((item) => item.textContent?.includes('Continue'))
    expect(button?.disabled).toBe(true)
    expect(host.textContent).toContain('This verification link is missing its token.')
    expect(mocks.post).not.toHaveBeenCalled()
  })

  it('preserves redirect query and submits the fragment token to the verification API', async () => {
    await renderVerification('/verify-email?redirect=%2Fdashboard#token=dummy-verification-token')
    mocks.post.mockResolvedValue({ status: 200, data: { emailVerified: true } })
    expect(host.textContent).not.toContain('This verification link is missing its token.')
    expect(window.location.search).toBe('?redirect=%2Fdashboard')
    expect(window.location.hash).toBe('')
    const button = Array.from(host.querySelectorAll('button')).find((item) => item.textContent?.includes('Continue'))
    expect(button).toBeDefined()
    await act(async () => {
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await new Promise((resolve) => setTimeout(resolve, 0))
    })
    expect(mocks.post).toHaveBeenCalledTimes(1)
    expect(mocks.post).toHaveBeenCalledWith('/auth/verify-email', { token: 'dummy-verification-token' })
    expect(mocks.toastSuccess).toHaveBeenCalledWith('Email verified. You can now sign in.')
    expect(window.location.pathname).toBe('/login')
    expect(window.location.search).toBe('?redirect=%2Fdashboard')
  })
})