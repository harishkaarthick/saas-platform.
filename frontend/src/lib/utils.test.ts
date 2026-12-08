import { describe, expect, it } from 'vitest'
import { cn } from './utils'

describe('cn', () => {
  it('merges conditional class names', () => {
    const hiddenClass: string | false = false
    expect(cn('px-2', hiddenClass, 'px-4')).toBe('px-4')
  })
})
