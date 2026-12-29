import { describe, expect, it } from 'vitest'
import { formatDateTime } from './format'

describe('formatDateTime', () => {
  it('should_returnEmpty_when_timestampInvalid', () => {
    expect(formatDateTime(null)).toBe('')
    expect(formatDateTime(undefined)).toBe('')
    expect(formatDateTime(0)).toBe('')
  })

  it('should_includeSecondsByDefault_when_formatting', () => {
    const ts = Math.floor(new Date(2026, 10, 11, 14, 37, 18).getTime() / 1000)
    expect(formatDateTime(ts)).toBe('2026-11-11 14:37:18')
  })

  it('should_omitSeconds_when_includeSecondsFalse', () => {
    const ts = Math.floor(new Date(2026, 10, 11, 14, 37, 18).getTime() / 1000)
    expect(formatDateTime(ts, false)).toBe('2026-11-11 14:37')
  })
})